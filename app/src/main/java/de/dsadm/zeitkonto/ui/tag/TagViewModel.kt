package de.dsadm.zeitkonto.ui.tag

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.Arbeitszeit
import de.dsadm.zeitkonto.domain.rechner.Erinnerung
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormularLogik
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
import java.time.ZoneId
import javax.inject.Inject

data class TagBuchung(
    val id: String,
    val typ: BuchungsTyp,
    val beginn: LocalTime,
    val ende: LocalTime?,
    /** Ende liegt am Folgetag (Buchung über Mitternacht). */
    val endeFolgetag: Boolean,
    val dauer: Duration,
    val notiz: String?,
)

data class TagAbwesenheit(val abwesenheit: Abwesenheit, val gewertet: Boolean)

enum class EditorFehler { ENDE_FEHLT, ENDE_GLEICH_BEGINN, BEREITS_OFFEN }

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
) {
    /** Ende vor/gleich Beginn bedeutet: Ende am Folgetag. */
    val endeFolgetag: Boolean get() = ende != null && !ende.isAfter(beginn) && ende != beginn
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
) : ViewModel() {

    val datum: LocalDate = LocalDate.parse(checkNotNull(savedStateHandle.get<String>(ARG_DATUM)))

    private val editor = MutableStateFlow<BuchungEditor?>(null)
    private val formular = MutableStateFlow<AbwesenheitFormular?>(null)
    private val loeschen = MutableStateFlow<Loeschanfrage?>(null)

    private val daten: StateFlow<KontoDaten?> = kontoRepository.kontoDaten
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val uiState: StateFlow<TagUiState> = combine(
        daten.filterNotNull(),
        editor,
        formular,
        loeschen,
    ) { d, e, f, l ->
        // Formular-Vorschau immer aus dem aktuellen Datenstand ableiten
        berechne(d).copy(editor = e, formular = f?.let { AbwesenheitFormularLogik.aktualisiere(it, Zeitkonto(d)) }, loeschen = l)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TagUiState())

    private fun tagesBuchungen(d: KontoDaten) = d.buchungen.filter { it.datum == datum }.sortedBy { it.beginn }

    private fun berechne(d: KontoDaten): TagUiState {
        val konto = Zeitkonto(d)
        val t = konto.tag(datum, if (datum == zeit.heute()) zeit.jetzt() else null)
        return TagUiState(
            laden = false,
            datum = datum,
            soll = t.soll.soll,
            ist = t.ist,
            saldo = t.saldo,
            feiertag = t.soll.feiertag?.art,
            arbeitszeit = t.arbeitszeit,
            buchungen = tagesBuchungen(d).map { b ->
                val beginn = b.beginnZoned.toLocalDateTime()
                val ende = b.endeZoned?.toLocalDateTime()
                TagBuchung(
                    id = b.id,
                    typ = b.typ,
                    beginn = beginn.toLocalTime(),
                    ende = ende?.toLocalTime(),
                    endeFolgetag = ende != null && ende.toLocalDate().isAfter(beginn.toLocalDate()),
                    dauer = b.ende?.let { Duration.between(b.beginn, it) } ?: Duration.ZERO,
                    notiz = b.notiz,
                )
            },
            abwesenheiten = (listOfNotNull(t.abwesenheit).map { TagAbwesenheit(it, true) } +
                t.verdraengteAbwesenheiten.map { TagAbwesenheit(it, false) }),
            homeoffice = t.homeoffice,
            warnungen = t.warnungen,
            vorStichtag = datum.isBefore(d.einstellungen.stichtag),
        )
    }

    // Buchungen
    fun buchungNeu(typ: BuchungsTyp) {
        val letzteEnde = uiState.value.buchungen.mapNotNull { it.ende }.maxOrNull()
        val beginn = when (typ) {
            BuchungsTyp.ARBEIT -> letzteEnde ?: LocalTime.of(8, 0)
            BuchungsTyp.PAUSE -> LocalTime.of(12, 0)
        }
        val ende = when (typ) {
            BuchungsTyp.ARBEIT -> beginn.plusHours(8).plusMinutes(30)
            BuchungsTyp.PAUSE -> beginn.plusMinutes(30)
        }
        editor.value = BuchungEditor(null, typ, beginn, ende, zone = zeit.zone(), offenErlaubt = datum == zeit.heute())
    }

    fun buchungBearbeiten(id: String) {
        val d = daten.value ?: return
        val b = d.buchungen.firstOrNull { it.id == id } ?: return
        // Vergessene (offene) Buchung eines vergangenen Tages: Ende vorschlagen
        val vorschlag = if (b.offen && b.typ == BuchungsTyp.ARBEIT && datum != zeit.heute()) {
            val soll = Zeitkonto(d).tag(datum).soll.soll
            Erinnerung.vorgeschlagenesEnde(b, tagesBuchungen(d), soll, d.einstellungen.pausenRegel).atZone(b.zeitzone).toLocalTime()
        } else {
            null
        }
        editor.value = BuchungEditor(
            id = b.id,
            typ = b.typ,
            beginn = b.beginnZoned.toLocalTime(),
            ende = b.endeZoned?.toLocalTime() ?: vorschlag,
            notiz = b.notiz.orEmpty(),
            zone = b.zeitzone,
            offenErlaubt = datum == zeit.heute(),
        )
    }

    fun editorAendern(aenderung: (BuchungEditor) -> BuchungEditor) = editor.update { e -> e?.let(aenderung)?.copy(fehler = null) }

    fun editorSchliessen() {
        editor.value = null
    }

    fun editorSpeichern() {
        val e = editor.value ?: return
        val fehler = when {
            e.ende == null && !e.offenErlaubt -> EditorFehler.ENDE_FEHLT
            e.ende == e.beginn -> EditorFehler.ENDE_GLEICH_BEGINN
            e.ende == null && e.typ == BuchungsTyp.ARBEIT &&
                daten.value?.buchungen.orEmpty().any { it.offen && it.typ == BuchungsTyp.ARBEIT && it.id != e.id } -> EditorFehler.BEREITS_OFFEN
            else -> null
        }
        if (fehler != null) {
            editor.update { it?.copy(fehler = fehler) }
            return
        }
        val beginn = datum.atTime(e.beginn).atZone(e.zone).toInstant()
        val ende: Instant? = e.ende?.let { t -> (if (e.endeFolgetag) datum.plusDays(1) else datum).atTime(t).atZone(e.zone).toInstant() }
        viewModelScope.launch {
            val alt = e.id?.let { id -> daten.value?.buchungen?.firstOrNull { it.id == id } }
            val buchung = Zeitbuchung(e.id ?: ids.neu(), beginn, ende, e.zone, e.typ, e.notiz.trim().ifEmpty { null })
            buchungen.speichern(buchung)
            // Eine bisher offene Arbeitsbuchung wird beendet: offene Pausen mit beenden
            if (alt != null && alt.offen && ende != null && alt.typ == BuchungsTyp.ARBEIT) buchungen.beenden(buchung.id, ende)
            editor.value = null
        }
    }

    fun buchungLoeschenAnfragen(id: String) {
        loeschen.value = Loeschanfrage.Buchung(id)
    }

    // Abwesenheiten
    fun abwesenheitNeu() {
        formular.value = AbwesenheitFormular(typ = AbwesenheitsTyp.URLAUB, von = datum, bis = datum)
    }

    fun formularAendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular) {
        formular.update { f -> f?.let(aenderung) }
    }

    fun formularSchliessen() {
        formular.value = null
    }

    fun formularSpeichern() {
        val roh = formular.value ?: return
        viewModelScope.launch {
            if (AbwesenheitFormularLogik.speichereAktuell(roh, kontoRepository, abwesenheiten)) formular.value = null
        }
    }

    fun abwesenheitLoeschenAnfragen(a: Abwesenheit) {
        loeschen.value = Loeschanfrage.Eintrag(a)
    }

    fun loeschenAbbrechen() {
        loeschen.value = null
    }

    fun loeschenBestaetigen() {
        val anfrage = loeschen.value ?: return
        viewModelScope.launch {
            when (anfrage) {
                is Loeschanfrage.Buchung -> buchungen.loeschen(anfrage.id)
                is Loeschanfrage.Eintrag -> abwesenheiten.loeschen(anfrage.abwesenheit.id)
            }
            loeschen.value = null
        }
    }

    fun setzeHomeoffice(an: Boolean) {
        viewModelScope.launch { konfiguration.setzeHomeoffice(datum, an) }
    }

    companion object {
        const val ARG_DATUM = "datum"
    }
}
