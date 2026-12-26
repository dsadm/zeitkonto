package de.dsadm.zeitkonto.ui.tag

import de.dsadm.zeitkonto.ui.common.laufendeTage
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Korrektur
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.Arbeitszeit
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormularSteuerung
import de.dsadm.zeitkonto.ui.common.Entwurf
import de.dsadm.zeitkonto.ui.common.ticker
import kotlinx.serialization.Serializable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.ZoneId
import javax.inject.Inject

data class TagBuchung(
    val id: String,
    val typ: BuchungsTyp,
    val beginn: LocalTime,
    val ende: LocalTime?,
    /** Beginn liegt am Folgetag (Pause oder weiterer Arbeitsblock nach Mitternacht in einer Nachtschicht). */
    val beginnFolgetag: Boolean = false,
    /** Ende liegt am Folgetag (Buchung über Mitternacht). */
    val endeFolgetag: Boolean,
    val dauer: Duration,
    val notiz: String?,
)

data class TagAbwesenheit(val abwesenheit: Abwesenheit, val gewertet: Boolean)

enum class EditorFehler { ENDE_FEHLT, ENDE_GLEICH_BEGINN, ENDE_VOR_BEGINN, BEREITS_OFFEN }

/** Bearbeiten oder Anlegen einer Buchung; Zeiten in der Zeitzone der Buchung. */
data class BuchungEditor(
    /** `null` = neue Buchung. */
    val id: String?,
    val typ: BuchungsTyp,
    val beginn: LocalTime,
    val ende: LocalTime?,
    val notiz: String = "",
    val zone: ZoneId,
    /** Offen lassen ist nur für heute erlaubt. */
    val offenErlaubt: Boolean,
    val fehler: EditorFehler? = null,
    /** Speichern läuft: weitere Tipps auf „Speichern“ werden ignoriert (sonst entstünde die Buchung doppelt). */
    val speichert: Boolean = false,
    /** Etwas wurde geändert: Schließen fragt erst nach. */
    val geaendert: Boolean = false,
    /** Beginnt nach Mitternacht: Pause oder weiterer Arbeitsblock einer Nachtschicht dieses Tages. */
    val beginnFolgetag: Boolean = false,
    /** An diesem Tag geht eine Schicht über Mitternacht: Für Pausen und weitere Arbeitsblöcke gibt es dann „Beginn am Folgetag“. */
    val folgetagMoeglich: Boolean = false,
) {
    /** Ende vor Beginn bedeutet: Ende einen Tag nach dem Beginn. Verglichen wird auf Minuten (gestempelte Zeiten haben Sekunden). */
    val endeFolgetag: Boolean get() = ende != null && ende.truncatedTo(ChronoUnit.MINUTES).isBefore(beginn.truncatedTo(ChronoUnit.MINUTES))

    /** Der Schalter „Beginn am Folgetag“ wird angeboten. */
    val beginnFolgetagWaehlbar: Boolean get() = beginnFolgetag || folgetagMoeglich

    /** Ende in derselben Minute wie der Beginn. */
    val endeGleichBeginn: Boolean get() = ende != null && ende.truncatedTo(ChronoUnit.MINUTES) == beginn.truncatedTo(ChronoUnit.MINUTES)
}

/** Eingaben des Buchungs-Editors für den SavedStateHandle (ohne Fehler und Speichern-Sperre). */
@Serializable
internal data class BuchungEditorEntwurf(
    val id: String?,
    val typ: String,
    val beginn: String,
    val ende: String?,
    val notiz: String,
    val zone: String,
    val offenErlaubt: Boolean,
    val geaendert: Boolean = false,
    val beginnFolgetag: Boolean = false,
    val folgetagMoeglich: Boolean = false,
) {
    fun editor() = BuchungEditor(
        id, BuchungsTyp.valueOf(typ), LocalTime.parse(beginn), ende?.let(LocalTime::parse), notiz, ZoneId.of(zone), offenErlaubt,
        geaendert = geaendert, beginnFolgetag = beginnFolgetag, folgetagMoeglich = folgetagMoeglich,
    )

    companion object {
        fun aus(e: BuchungEditor) = BuchungEditorEntwurf(
            e.id, e.typ.name, e.beginn.toString(), e.ende?.toString(), e.notiz, e.zone.id, e.offenErlaubt, e.geaendert,
            e.beginnFolgetag, e.folgetagMoeglich,
        )
    }
}

sealed interface Loeschanfrage {
    data class Buchung(val id: String) : Loeschanfrage
    data class Eintrag(val abwesenheit: Abwesenheit) : Loeschanfrage
}

data class TagUiState(
    val laden: Boolean = true,
    val datum: LocalDate = LocalDate.MIN,
    val soll: Duration = Duration.ZERO,
    val ist: Duration = Duration.ZERO,
    val saldo: Duration = Duration.ZERO,
    /** Heute und noch nicht abgeschlossen: ein Minus ist dann „noch offen“, keine Wertung. */
    val laeuftNoch: Boolean = false,
    val feiertag: FeiertagArt? = null,
    val arbeitszeit: Arbeitszeit = Arbeitszeit.LEER,
    val buchungen: List<TagBuchung> = emptyList(),
    val abwesenheiten: List<TagAbwesenheit> = emptyList(),
    val homeoffice: Boolean = false,
    val warnungen: Set<TagesWarnung> = emptySet(),
    /** Vor dem Stichtag wird nicht gerechnet. */
    val vorStichtag: Boolean = false,
    val editor: BuchungEditor? = null,
    val formular: AbwesenheitFormular? = null,
    val loeschen: Loeschanfrage? = null,
)

@HiltViewModel
class TagViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val kontoRepository: KontoRepository,
    private val buchungen: ZeitbuchungRepository,
    private val abwesenheiten: AbwesenheitRepository,
    private val konfiguration: KonfigurationRepository,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) : ViewModel(), TagAktionen {

    val datum: LocalDate = LocalDate.parse(checkNotNull(savedStateHandle.get<String>(ARG_DATUM)))

    // Offene Formulare überstehen das Beenden des Prozesses
    private val editor = Entwurf(savedStateHandle, EDITOR, BuchungEditorEntwurf.serializer(), BuchungEditorEntwurf::aus, BuchungEditorEntwurf::editor)
    private val formular = AbwesenheitFormularSteuerung(viewModelScope, savedStateHandle, kontoRepository, abwesenheiten)
    private val loeschen = MutableStateFlow<Loeschanfrage?>(null)

    private val konto: StateFlow<Zeitkonto?> = kontoRepository.konto
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val uiState: StateFlow<TagUiState> = combine(
        konto.filterNotNull(),
        editor.fluss,
        formular.eingabe,
        loeschen,
        // Laufende Buchungen zählen mit der Zeit weiter
        ticker(zeit, 60_000),
    ) { k, e, f, l, _ ->
        // Formular-Vorschau immer aus dem aktuellen Datenstand ableiten
        berechne(k).copy(editor = e, formular = formular.anzeige(f, k), loeschen = l)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TagUiState())

    private fun tagesBuchungen(k: Zeitkonto) = k.buchungen(datum).sortedBy { it.beginn }

    /** Eine Arbeitsbuchung dieses Tages endet am Folgetag oder läuft noch (Nachtschicht). */
    private fun nachtschicht(k: Zeitkonto) = k.buchungen(datum).any { b ->
        b.typ == BuchungsTyp.ARBEIT && (b.offen || b.endeZoned?.toLocalDate()?.isAfter(b.datum) == true)
    }

    /** Offene Buchungen sind heute erlaubt und am Tag einer noch laufenden Schicht. */
    private fun offenErlaubt(k: Zeitkonto?) = k?.laeuft(datum, zeit.jetzt(), zeit.zone()) ?: (datum == zeit.heute())

    private fun berechne(konto: Zeitkonto): TagUiState {
        val d = konto.daten
        val t = konto.tag(datum, zeit.jetzt(), zeit.zone())
        return TagUiState(
            laden = false,
            datum = datum,
            soll = t.soll.soll,
            ist = t.ist,
            saldo = t.saldo,
            // Auch der neue Kalendertag während einer laufenden Nachtschicht ist noch offen
            laeuftNoch = datum in konto.laufendeTage(zeit.jetzt(), zeit.zone()),
            feiertag = t.soll.feiertag?.art,
            arbeitszeit = t.arbeitszeit,
            buchungen = tagesBuchungen(konto).map { b ->
                val beginn = b.beginnZoned.toLocalDateTime()
                val ende = b.endeZoned?.toLocalDateTime()
                TagBuchung(
                    id = b.id,
                    typ = b.typ,
                    beginn = beginn.toLocalTime(),
                    ende = ende?.toLocalTime(),
                    beginnFolgetag = beginn.toLocalDate().isAfter(datum),
                    endeFolgetag = ende != null && ende.toLocalDate().isAfter(datum),
                    dauer = b.ende?.let { Duration.between(b.beginn, it) } ?: Duration.ZERO,
                    notiz = b.notiz,
                )
            },
            abwesenheiten = (t.anteile.map { TagAbwesenheit(it.abwesenheit, true) } +
                t.verdraengteAbwesenheiten.map { TagAbwesenheit(it, false) }),
            homeoffice = t.homeoffice,
            warnungen = t.warnungen,
            vorStichtag = datum.isBefore(d.einstellungen.stichtag),
        )
    }

    // Buchungen
    override fun buchungNeu(typ: BuchungsTyp) {
        val letzteEnde = uiState.value.buchungen.mapNotNull { it.ende }.maxOrNull()
        val beginn = when (typ) {
            BuchungsTyp.ARBEIT -> letzteEnde ?: LocalTime.of(8, 0)
            BuchungsTyp.PAUSE -> LocalTime.of(12, 0)
        }
        val ende = when (typ) {
            BuchungsTyp.ARBEIT -> beginn.plusHours(8).plusMinutes(30)
            BuchungsTyp.PAUSE -> beginn.plusMinutes(30)
        }
        val k = konto.value
        editor.wert = BuchungEditor(
            null, typ, beginn, ende, zone = zeit.zone(), offenErlaubt = offenErlaubt(k),
            folgetagMoeglich = k != null && nachtschicht(k),
        )
    }

    override fun buchungBearbeiten(id: String) {
        val k = konto.value ?: return
        val b = k.daten.buchungen.firstOrNull { it.id == id } ?: return
        // Vergessene offene Arbeitsbuchung: Ende vorschlagen
        val vorschlag = if (b.typ == BuchungsTyp.ARBEIT && k.vergesseneBuchungen(zeit.jetzt()).any { it.id == b.id }) {
            k.vorgeschlagenesEnde(b).atZone(b.zeitzone).toLocalTime()
        } else {
            null
        }
        editor.wert = BuchungEditor(
            id = b.id,
            typ = b.typ,
            beginn = b.beginnZoned.toLocalTime(),
            ende = b.endeZoned?.toLocalTime() ?: vorschlag,
            notiz = b.notiz.orEmpty(),
            zone = b.zeitzone,
            offenErlaubt = offenErlaubt(k),
            beginnFolgetag = b.beginnZoned.toLocalDate().isAfter(datum),
            folgetagMoeglich = nachtschicht(k),
        )
    }

    override fun editorAendern(aenderung: (BuchungEditor) -> BuchungEditor) = editor.aendern { e -> e?.let(aenderung)?.copy(fehler = null, geaendert = true) }

    override fun editorSchliessen() {
        editor.wert = null
    }

    override fun editorSpeichern() {
        val e = editor.wert ?: return
        if (e.speichert) return
        val fehler = when {
            e.ende == null && !e.offenErlaubt -> EditorFehler.ENDE_FEHLT
            e.endeGleichBeginn -> EditorFehler.ENDE_GLEICH_BEGINN
            else -> null
        }
        if (fehler != null) {
            editor.aendern { it?.copy(fehler = fehler) }
            return
        }
        val beginnTag = if (e.beginnFolgetag) datum.plusDays(1) else datum
        val beginn = beginnTag.atTime(e.beginn).atZone(e.zone).toInstant()
        val ende: Instant? = e.ende?.let { t -> (if (e.endeFolgetag) beginnTag.plusDays(1) else beginnTag).atTime(t).atZone(e.zone).toInstant() }
        // Erst als Zeitpunkte geprüft: Eine bei der Zeitumstellung übersprungene Uhrzeit rückt eine Stunde vor
        if (ende != null && !ende.isAfter(beginn)) {
            editor.aendern { it?.copy(fehler = EditorFehler.ENDE_VOR_BEGINN) }
            return
        }
        // Synchron sperren, bevor die Coroutine startet: ein zweiter Tipp sieht die Sperre schon
        editor.wert = e.copy(speichert = true)
        viewModelScope.launch {
            try {
                val buchung = Zeitbuchung(e.id ?: ids.neu(), beginn, ende, e.zone, e.typ, e.notiz.trim().ifEmpty { null })
                when (buchungen.korrigieren(buchung)) {
                    Korrektur.OK -> editor.wert = null
                    Korrektur.BEREITS_OFFEN -> editor.aendern { it?.copy(fehler = EditorFehler.BEREITS_OFFEN, speichert = false) }
                }
            } catch (abbruch: CancellationException) {
                throw abbruch
            } catch (fehler: Exception) {
                // Der Editor bleibt mit den Eingaben offen, Speichern lässt sich erneut versuchen
                Log.e("TagViewModel", "Buchung nicht gespeichert", fehler)
                editor.aendern { it?.copy(speichert = false) }
            }
        }
    }

    override fun buchungLoeschenAnfragen(id: String) {
        loeschen.value = Loeschanfrage.Buchung(id)
    }

    // Abwesenheiten
    override fun abwesenheitNeu() {
        formular.oeffnen(AbwesenheitFormular(typ = AbwesenheitsTyp.URLAUB, von = datum, bis = datum))
    }

    override fun formularAendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular) = formular.aendern(aenderung)

    override fun formularSchliessen() = formular.schliessen()

    override fun formularSpeichern() = formular.speichern()

    override fun abwesenheitLoeschenAnfragen(a: Abwesenheit) {
        loeschen.value = Loeschanfrage.Eintrag(a)
    }

    override fun loeschenAbbrechen() {
        loeschen.value = null
    }

    override fun loeschenBestaetigen() {
        val anfrage = loeschen.value ?: return
        viewModelScope.launch {
            when (anfrage) {
                is Loeschanfrage.Buchung -> buchungen.loeschen(anfrage.id)
                is Loeschanfrage.Eintrag -> abwesenheiten.loeschen(anfrage.abwesenheit.id)
            }
            loeschen.value = null
        }
    }

    override fun setzeHomeoffice(an: Boolean) {
        viewModelScope.launch { konfiguration.setzeHomeoffice(datum, an) }
    }

    companion object {
        const val ARG_DATUM = "datum"
        private const val EDITOR = "buchung_editor"
    }
}
