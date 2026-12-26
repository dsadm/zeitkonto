package de.dsadm.zeitkonto.ui.heute

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.StempelErgebnis
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.VergessenDialog
import de.dsadm.zeitkonto.ui.common.ticker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

data class BuchungZeile(
    val id: String,
    val typ: BuchungsTyp,
    val beginn: LocalTime,
    val ende: LocalTime?,
    val dauer: Duration,
    val laeuft: Boolean,
    /** Tage nach dem angezeigten Tag, an dem Beginn bzw. Ende liegen (Nachtschicht: 1 nach Mitternacht). */
    val beginnTag: Int = 0,
    val endeTag: Int = 0,
)

data class HeuteUiState(
    val laden: Boolean = true,
    val datum: LocalDate = LocalDate.MIN,
    val ist: Duration = Duration.ZERO,
    val soll: Duration = Duration.ZERO,
    /** 0..1 (auch > 1 möglich bei Überstunden, für die Anzeige gekappt). */
    val fortschritt: Float = 0f,
    val tagessaldo: Duration = Duration.ZERO,
    val status: StempelStatus = StempelStatus.NICHT_ANWESEND,
    /** Beginn der laufenden Arbeit bzw. Pause. */
    val seit: LocalTime? = null,
    /** Tag läuft oder hat noch nicht begonnen: ein negativer Tagessaldo ist „noch offen“. */
    val tagLaeuftNoch: Boolean = true,
    val buchungen: List<BuchungZeile> = emptyList(),
    val pauseGesamt: Duration = Duration.ZERO,
    val pauseAutomatisch: Duration = Duration.ZERO,
    val gehenUm: LocalTime? = null,
    val homeoffice: Boolean = false,
    val feiertag: FeiertagArt? = null,
    val abwesenheit: AbwesenheitsTyp? = null,
    val abwesenheitUmfang: Umfang? = null,
    /** Abwesenheit der anderen Tageshälfte (z. B. halb krank, halb Urlaub). */
    val zweiteAbwesenheit: AbwesenheitsTyp? = null,
    val warnungen: Set<TagesWarnung> = emptySet(),
    val maxTagesarbeitszeit: Duration = Duration.ofHours(10),
    /** Vergessene offene Buchungen („Ausstempeln vergessen?“) – Beginntage. Kommen fragt erst nach dem Ende. */
    val vergesseneTage: List<LocalDate> = emptyList(),
    /** Gesamtsaldo des Zeitkontos inklusive des laufenden Tages; `null` blendet den Saldo-Chip aus. */
    val saldoGesamt: Duration? = null,
    /** Anteil von [saldoGesamt], der noch offen ist (laufender Tag, bei Nachtschicht samt neuem Kalendertag). */
    val saldoLaufend: Duration? = null,
    /** Aktuelle Uhrzeit für die Zeitleiste; `null` = Ende der laufenden Buchung. */
    val uhrzeit: LocalTime? = null,
    /** Ein Stempel wird gerade geschrieben: Die Stempelknöpfe sind so lange gesperrt. */
    val stempelt: Boolean = false,
) {
    // Vergessene Buchungen zählen nicht als Anwesenheit: Pause und Gehen betreffen sie nie
    val kommenMoeglich: Boolean get() = status == StempelStatus.NICHT_ANWESEND
    val pauseMoeglich: Boolean get() = status != StempelStatus.NICHT_ANWESEND
    val gehenMoeglich: Boolean get() = status != StempelStatus.NICHT_ANWESEND
}

enum class HeuteMeldung { BEREITS_ANWESEND, NICHT_ANWESEND, BEREITS_IN_PAUSE, KEINE_PAUSE, RUECKGAENGIG_NICHT_MOEGLICH }

enum class StempelArt { KOMMEN, PAUSE_START, PAUSE_ENDE, GEHEN }

/** Erfolgreiches Stempeln – für die Bestätigung mit „Rückgängig“. */
data class Gestempelt(
    val art: StempelArt,
    val uhrzeit: LocalTime,
    val buchung: Zeitbuchung,
    /** Beim Stempeln mit beendete Buchungen (Pause beim Gehen); Rückgängig öffnet sie wieder. */
    val mitBeendet: List<Zeitbuchung> = emptyList(),
)

/** Was nach einer Stempelaktion zu zeigen ist. */
private typealias Folge = suspend () -> Unit

@HiltViewModel
class HeuteViewModel @Inject constructor(
    private val kontoRepository: KontoRepository,
    private val buchungen: ZeitbuchungRepository,
    private val konfiguration: KonfigurationRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    private val meldungenKanal = Channel<HeuteMeldung>(Channel.BUFFERED)
    val meldungen: Flow<HeuteMeldung> = meldungenKanal.receiveAsFlow()

    /**
     * Letzter Stempel, bis die Bestätigung mit „Rückgängig“ quittiert ist. Als Zustand statt als
     * Einmal-Ereignis: Nach Drehen oder Theme-Wechsel erscheint die Bestätigung wieder, der Schutz
     * vor Fehltipps bleibt also erhalten.
     */
    private val stempel = MutableStateFlow<Gestempelt?>(null)
    val letzterStempel: StateFlow<Gestempelt?> = stempel.asStateFlow()

    private val frage = MutableStateFlow<VergessenDialog?>(null)

    /** Kommen bei vergessener Buchung: erst deren Ende erfragen, dann beides in einem Schritt. */
    val kommenFrage: StateFlow<VergessenDialog?> = frage.asStateFlow()

    /** Die Bestätigung zu [g] ist verschwunden (abgelaufen, weggewischt oder „Rückgängig“ getippt). */
    fun stempelQuittiert(g: Gestempelt) {
        stempel.compareAndSet(g, null)
    }

    /** Sperre gegen Doppeltipps: Solange eine Stempelaktion läuft, werden weitere ignoriert. */
    private val stempelt = MutableStateFlow(false)

    /**
     * Ende der letzten Stempelaktion. Das Schreiben dauert nur Millisekunden, ein Doppeltipp etwa
     * 200 ms: Ohne Nachlauf träfe der zweite Tipp den schon umgeschalteten Knopf („Pause beenden“).
     */
    @Volatile private var letzteAktion: Instant? = null

    val uiState: StateFlow<HeuteUiState> =
        combine(kontoRepository.konto.filterNotNull(), ticker(zeit), stempelt) { konto, jetzt, laeuft ->
            berechne(konto, jetzt).copy(stempelt = laeuft)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HeuteUiState())

    private fun berechne(konto: Zeitkonto, jetzt: Instant): HeuteUiState {
        val zone = zeit.zone()
        val daten = konto.daten
        val stand = konto.heute(jetzt, zone)
        val tag = stand.tag
        val fortschritt = when {
            tag.soll.soll.isZero -> if (tag.ist.isZero) 0f else 1f
            else -> (tag.ist.seconds.toFloat() / tag.soll.soll.seconds).coerceIn(0f, 1f)
        }
        val gesamt = konto.saldoJetzt(jetzt, zone).saldo
        return HeuteUiState(
            laden = false,
            datum = stand.datum,
            ist = tag.ist,
            soll = tag.soll.soll,
            fortschritt = fortschritt,
            tagessaldo = tag.saldo,
            status = stand.status,
            seit = stand.seit?.atZone(zone)?.toLocalTime(),
            tagLaeuftNoch = stand.laeuftNoch,
            buchungen = stand.buchungen.map { b ->
                val ende = b.ende ?: jetzt
                BuchungZeile(
                    id = b.id,
                    typ = b.typ,
                    beginn = b.beginnZoned.withZoneSameInstant(zone).toLocalTime(),
                    ende = b.endeZoned?.withZoneSameInstant(zone)?.toLocalTime(),
                    dauer = Duration.between(b.beginn, ende).coerceAtLeast(Duration.ZERO),
                    laeuft = b.offen,
                    beginnTag = tageNach(stand.datum, b.beginnZoned.withZoneSameInstant(zone).toLocalDate()),
                    endeTag = b.endeZoned?.let { tageNach(stand.datum, it.withZoneSameInstant(zone).toLocalDate()) } ?: 0,
                )
            },
            pauseGesamt = tag.arbeitszeit.pauseGesamt,
            pauseAutomatisch = tag.arbeitszeit.pauseAutomatisch,
            gehenUm = stand.gehenUm?.toLocalTime(),
            homeoffice = tag.homeoffice,
            feiertag = tag.soll.feiertag?.art,
            abwesenheit = tag.abwesenheit?.typ,
            abwesenheitUmfang = tag.abwesenheit?.umfang,
            zweiteAbwesenheit = tag.anteile.getOrNull(1)?.abwesenheit?.typ,
            warnungen = tag.warnungen,
            maxTagesarbeitszeit = daten.einstellungen.maxTagesarbeitszeit,
            vergesseneTage = stand.vergesseneTage,
            saldoGesamt = gesamt,
            saldoLaufend = if (stand.laeuftNoch) gesamt - konto.saldoVor(stand.datum, jetzt).saldo else null,
            uhrzeit = jetzt.atZone(zone).toLocalTime(),
        )
    }

    fun kommen() = einzeln {
        val konto = kontoRepository.aktuellesKonto() ?: return@einzeln KEINE_FOLGE
        val jetzt = zeit.jetzt()
        val vergessen = konto.heute(jetzt, zeit.zone()).vergesseneArbeit
        if (vergessen != null) {
            frage.value = VergessenDialog.zu(vergessen, konto, jetzt)
            KEINE_FOLGE
        } else {
            stempeln(StempelArt.KOMMEN) { buchungen.kommen() }
        }
    }

    /** Beendet die vergessene Buchung um [uhrzeit] und stempelt Kommen; ein Ende in der Zukunft wird abgelehnt. */
    fun kommenNachKorrektur(uhrzeit: LocalTime) {
        val d = frage.value ?: return
        val ende = d.ende(uhrzeit, zeit.jetzt())
        if (ende == null) {
            frage.value = d.copy(fehler = true)
            return
        }
        einzeln {
            frage.value = null
            stempeln(StempelArt.KOMMEN) { buchungen.nachKorrekturKommen(d.buchungId, ende) }
        }
    }

    fun kommenAbbrechen() {
        frage.value = null
    }

    fun pause() = mitStatus { status ->
        when (status) {
            StempelStatus.IN_PAUSE -> stempeln(StempelArt.PAUSE_ENDE) { buchungen.pauseBeenden() }
            StempelStatus.ARBEITET -> stempeln(StempelArt.PAUSE_START) { buchungen.pauseStarten() }
            StempelStatus.NICHT_ANWESEND -> melden(HeuteMeldung.NICHT_ANWESEND)
        }
    }

    fun gehen() = mitStatus { status ->
        if (status == StempelStatus.NICHT_ANWESEND) melden(HeuteMeldung.NICHT_ANWESEND) else stempeln(StempelArt.GEHEN) { buchungen.gehen() }
    }

    /**
     * Führt [aktion] mit dem Status nach frisch gelesenem Datenstand aus. Eine vergessene Buchung
     * zählt dort nicht als Anwesenheit – Pause und Gehen dürfen sie nicht jetzt beenden.
     */
    private fun mitStatus(aktion: suspend (StempelStatus) -> Folge) = einzeln {
        val konto = kontoRepository.aktuellesKonto() ?: return@einzeln KEINE_FOLGE
        aktion(konto.heute(zeit.jetzt(), zeit.zone()).status)
    }

    /**
     * Führt eine Stempelaktion aus, sofern gerade keine läuft. Ihre [Folge] (Bestätigung oder Meldung)
     * wird erst nach dem Aufheben der Sperre sichtbar: Wer darauf reagiert, kann sofort weiterstempeln.
     */
    private fun einzeln(aktion: suspend () -> Folge) {
        if (imNachlauf()) return
        if (!stempelt.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val folge = try {
                aktion()
            } finally {
                stempelt.value = false
            }
            folge()
        }
    }

    /** Liegt die letzte Stempelaktion weniger als [NACHLAUF] zurück? Eine zurückgestellte Uhr sperrt nicht. */
    private fun imNachlauf(): Boolean {
        val letzte = letzteAktion ?: return false
        val seit = Duration.between(letzte, zeit.jetzt())
        return !seit.isNegative && seit < NACHLAUF
    }

    private fun melden(meldung: HeuteMeldung): Folge = { meldungenKanal.send(meldung) }

    /**
     * Macht einen Stempel rückgängig: neue Buchung entfernen, beendete (samt mit beendeter Pause) wieder öffnen.
     * Nur innerhalb von [RUECKGAENGIG_FRIST] und solange sich nichts geändert hat (z. B. per Widget gestempelt),
     * sonst eine Meldung statt einer stillen, falschen Änderung.
     */
    fun rueckgaengig(g: Gestempelt) {
        viewModelScope.launch {
            val zeitpunkt = g.buchung.ende ?: g.buchung.beginn
            val ok = Duration.between(zeitpunkt, zeit.jetzt()) <= RUECKGAENGIG_FRIST && buchungen.rueckgaengig(g.buchung, g.mitBeendet)
            if (!ok) meldungenKanal.send(HeuteMeldung.RUECKGAENGIG_NICHT_MOEGLICH)
        }
    }

    fun loeschen(id: String) {
        viewModelScope.launch { buchungen.loeschen(id) }
    }

    fun wiederherstellen(id: String) {
        viewModelScope.launch { buchungen.wiederherstellen(id) }
    }

    fun setzeHomeoffice(an: Boolean) {
        // Der angezeigte Tag: In der Nachtschicht ist das nach Mitternacht noch der Beginntag
        val angezeigt = uiState.value.takeUnless { it.laden } ?: return
        viewModelScope.launch { konfiguration.setzeHomeoffice(angezeigt.datum, an) }
    }

    private suspend fun stempeln(art: StempelArt, aktion: suspend () -> StempelErgebnis): Folge =
        when (val ergebnis = aktion()) {
            is StempelErgebnis.Ok -> {
                val zeitpunkt = ergebnis.buchung.ende ?: ergebnis.buchung.beginn
                val gestempelt = Gestempelt(art, zeitpunkt.atZone(zeit.zone()).toLocalTime(), ergebnis.buchung, ergebnis.mitBeendet)
                letzteAktion = zeit.jetzt() // Nachlauf nur nach einem geschriebenen Stempel, nicht nach einer Rückfrage
                ({ stempel.value = gestempelt })
            }
            StempelErgebnis.BereitsAnwesend -> melden(HeuteMeldung.BEREITS_ANWESEND)
            StempelErgebnis.NichtAnwesend -> melden(HeuteMeldung.NICHT_ANWESEND)
            StempelErgebnis.BereitsInPause -> melden(HeuteMeldung.BEREITS_IN_PAUSE)
            StempelErgebnis.KeinePause -> melden(HeuteMeldung.KEINE_PAUSE)
        }

    private fun tageNach(tag: LocalDate, datum: LocalDate) = java.time.temporal.ChronoUnit.DAYS.between(tag, datum).toInt()

    companion object {
        /** So lange nach dem Stempeln lässt er sich zurücknehmen (die Snackbar ist deutlich kürzer sichtbar). */
        val RUECKGAENGIG_FRIST: Duration = Duration.ofMinutes(10)

        private val KEINE_FOLGE: Folge = {}

        /** So lange nach einer Stempelaktion werden weitere Tipps ignoriert (Doppeltipp). */
        val NACHLAUF: Duration = Duration.ofSeconds(1)
    }
}
