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
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.Stempeln
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.common.ticker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    val buchungen: List<BuchungZeile> = emptyList(),
    val pauseGesamt: Duration = Duration.ZERO,
    val pauseAutomatisch: Duration = Duration.ZERO,
    val gehenUm: LocalTime? = null,
    val homeoffice: Boolean = false,
    val feiertag: FeiertagArt? = null,
    val abwesenheit: AbwesenheitsTyp? = null,
    val abwesenheitUmfang: Umfang? = null,
    val warnungen: Set<TagesWarnung> = emptySet(),
    val maxTagesarbeitszeit: Duration = Duration.ofHours(10),
    /** Offene Buchungen von Vortagen („Ausstempeln vergessen?“) – Beginntage. */
    val vergesseneTage: List<LocalDate> = emptyList(),
) {
    val kommenMoeglich: Boolean get() = status == StempelStatus.NICHT_ANWESEND
    val pauseMoeglich: Boolean get() = status != StempelStatus.NICHT_ANWESEND
    val gehenMoeglich: Boolean get() = status != StempelStatus.NICHT_ANWESEND
}

enum class HeuteMeldung { BEREITS_ANWESEND, NICHT_ANWESEND, BEREITS_IN_PAUSE, KEINE_PAUSE }

@HiltViewModel
class HeuteViewModel @Inject constructor(
    kontoRepository: KontoRepository,
    private val buchungen: ZeitbuchungRepository,
    private val konfiguration: KonfigurationRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    private val meldungenKanal = Channel<HeuteMeldung>(Channel.BUFFERED)
    val meldungen: Flow<HeuteMeldung> = meldungenKanal.receiveAsFlow()

    val uiState: StateFlow<HeuteUiState> =
        combine(kontoRepository.kontoDaten.filterNotNull(), ticker(zeit)) { daten, jetzt -> berechne(daten, jetzt) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HeuteUiState())

    private fun berechne(daten: KontoDaten, jetzt: Instant): HeuteUiState {
        val zone = zeit.zone()
        val heute = jetzt.atZone(zone).toLocalDate()
        val konto = Zeitkonto(daten)
        val tag = konto.tag(heute, jetzt)
        val heutigeBuchungen = daten.buchungen.filter { it.datum == heute }
        val status = Stempeln.status(daten.buchungen)
        val restSoll = (tag.soll.soll - tag.gutschrift).coerceAtLeast(Duration.ZERO)
        val gehen = Stempeln.voraussichtlichesGehen(jetzt, zone, heutigeBuchungen, restSoll, daten.einstellungen.pausenRegel)
        val fortschritt = when {
            tag.soll.soll.isZero -> if (tag.ist.isZero) 0f else 1f
            else -> (tag.ist.seconds.toFloat() / tag.soll.soll.seconds).coerceIn(0f, 1f)
        }
        return HeuteUiState(
            laden = false,
            datum = heute,
            ist = tag.ist,
            soll = tag.soll.soll,
            fortschritt = fortschritt,
            tagessaldo = tag.saldo,
            status = status,
            buchungen = heutigeBuchungen.sortedBy { it.beginn }.map { b ->
                val ende = b.ende ?: jetzt
                BuchungZeile(
                    id = b.id,
                    typ = b.typ,
                    beginn = b.beginnZoned.withZoneSameInstant(zone).toLocalTime(),
                    ende = b.endeZoned?.withZoneSameInstant(zone)?.toLocalTime(),
                    dauer = Duration.between(b.beginn, ende).coerceAtLeast(Duration.ZERO),
                    laeuft = b.offen,
                )
            },
            pauseGesamt = tag.arbeitszeit.pauseGesamt,
            pauseAutomatisch = tag.arbeitszeit.pauseAutomatisch,
            gehenUm = gehen?.toLocalTime(),
            homeoffice = tag.homeoffice,
            feiertag = tag.soll.feiertag?.art,
            abwesenheit = tag.abwesenheit?.typ,
            abwesenheitUmfang = tag.abwesenheit?.umfang,
            warnungen = tag.warnungen,
            maxTagesarbeitszeit = daten.einstellungen.maxTagesarbeitszeit,
            vergesseneTage = Stempeln.vergesseneBuchungen(daten.buchungen, heute).map { it.datum }.distinct(),
        )
    }

    fun kommen() = stempeln { buchungen.kommen() }

    fun pause() = stempeln {
        if (uiState.value.status == StempelStatus.IN_PAUSE) buchungen.pauseBeenden() else buchungen.pauseStarten()
    }

    fun gehen() = stempeln { buchungen.gehen() }

    fun loeschen(id: String) {
        viewModelScope.launch { buchungen.loeschen(id) }
    }

    fun wiederherstellen(id: String) {
        viewModelScope.launch { buchungen.wiederherstellen(id) }
    }

    fun setzeHomeoffice(an: Boolean) {
        viewModelScope.launch { konfiguration.setzeHomeoffice(zeit.heute(), an) }
    }

    private fun stempeln(aktion: suspend () -> StempelErgebnis) {
        viewModelScope.launch {
            val meldung = when (aktion()) {
                is StempelErgebnis.Ok -> null
                StempelErgebnis.BereitsAnwesend -> HeuteMeldung.BEREITS_ANWESEND
                StempelErgebnis.NichtAnwesend -> HeuteMeldung.NICHT_ANWESEND
                StempelErgebnis.BereitsInPause -> HeuteMeldung.BEREITS_IN_PAUSE
                StempelErgebnis.KeinePause -> HeuteMeldung.KEINE_PAUSE
            }
            meldung?.let { meldungenKanal.send(it) }
        }
    }
}
