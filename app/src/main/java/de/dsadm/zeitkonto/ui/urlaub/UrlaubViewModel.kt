package de.dsadm.zeitkonto.ui.urlaub

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormularSteuerung
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.ticker
import java.time.Duration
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
import java.time.LocalDate
import javax.inject.Inject

/** Zusammenhängend eingetragene Abwesenheit (gleiche blockId). */
data class AbwesenheitsBlock(
    /** blockId oder – bei Einzeleinträgen ohne Block – die Id der Abwesenheit. */
    val schluessel: String,
    val istBlock: Boolean,
    val typ: AbwesenheitsTyp,
    val umfang: Umfang,
    val von: LocalDate,
    val bis: LocalDate,
    val anzahlTage: Int,
    /** Tatsächlich verbrauchte Urlaubstage (nach Vorrang, z. B. Krank). */
    val urlaubstage: Double,
    val notiz: String?,
    val inZukunft: Boolean,
    /** Erfasste Stunden (Dienstreise, Schulung), sonst null. */
    val stunden: Duration? = null,
)

/** Zeile der Jahresübersicht: Tage einer Abwesenheitsart. */
data class UebersichtZeile(
    val typ: AbwesenheitsTyp,
    val genommen: Double,
    val geplant: Double,
)

data class UrlaubUiState(
    val laden: Boolean = true,
    val jahr: Int = 0,
    val konto: UrlaubsKonto? = null,
    /** Von Hand gesetzte Werte des Jahres (Anspruch, Übertrag, vor dem Stichtag genommen); `null` = alles berechnet. */
    val jahreskonfig: Jahreskonfig? = null,
    val bloecke: List<AbwesenheitsBlock> = emptyList(),
    /** Urlaub und Gleittage immer, weitere Arten nur, wenn im Jahr eingetragen. */
    val uebersicht: List<UebersichtZeile> = emptyList(),
    val formular: AbwesenheitFormular? = null,
    val loeschenBestaetigen: AbwesenheitsBlock? = null,
    val vorjahrMoeglich: Boolean = false,
)

@HiltViewModel
class UrlaubViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val kontoRepository: KontoRepository,
    private val abwesenheiten: AbwesenheitRepository,
    private val konfiguration: KonfigurationRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    /**
     * Geblättertes Jahr; übersteht das Beenden des Prozesses. `null` = das laufende: Der Tab behält sein
     * ViewModel und soll nach Neujahr nicht beim alten Jahr stehen bleiben.
     */
    private val gewaehltesJahr = savedStateHandle.getStateFlow<Int?>(JAHR, null)
    private val formular = AbwesenheitFormularSteuerung(viewModelScope, savedStateHandle, kontoRepository, abwesenheiten)
    private val loeschen = MutableStateFlow<AbwesenheitsBlock?>(null)

    val uiState: StateFlow<UrlaubUiState> =
        // Minütlich neu, damit ohne Blättern das Jahr und „genommen/geplant“ dem Datum folgen
        combine(kontoRepository.konto.filterNotNull(), gewaehltesJahr, formular.eingabe, loeschen, ticker(zeit, 60_000)) { konto, j, f, l, _ ->
            berechne(konto, j ?: zeit.heute().year).copy(
                formular = formular.anzeige(f, konto),
                loeschenBestaetigen = l,
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UrlaubUiState())

    private fun berechne(k: Zeitkonto, jahr: Int): UrlaubUiState {
        val heute = zeit.heute()
        val daten = k.daten
        // Erst gruppieren, dann nach Jahr wählen: Ein Block über den Jahreswechsel erscheint in
        // beiden Jahren vollständig. Bearbeiten und Löschen betreffen immer den ganzen Block,
        // also muss auch die Anzeige den ganzen Zeitraum nennen.
        val bloecke = daten.abwesenheiten
            .groupBy { it.blockId ?: it.id }
            .filterValues { liste -> liste.any { it.datum.year == jahr } }
            .map { (schluessel, liste) ->
                val sortiert = liste.sortedBy { it.datum }
                val erster = sortiert.first()
                AbwesenheitsBlock(
                    schluessel = schluessel,
                    istBlock = erster.blockId != null,
                    typ = erster.typ,
                    umfang = erster.umfang,
                    von = erster.datum,
                    bis = sortiert.last().datum,
                    anzahlTage = sortiert.size,
                    urlaubstage = sortiert.sumOf { k.tag(it.datum).urlaubstage },
                    notiz = erster.notiz,
                    inZukunft = erster.datum.isAfter(heute),
                    stunden = erster.stunden,
                )
            }
            .sortedBy { it.von }
        val urlaub = k.urlaub(jahr, heute)
        val tage = k.abwesenheitstage(jahr, heute)
        val immer = listOf(AbwesenheitsTyp.URLAUB, AbwesenheitsTyp.GLEITTAG)
        val uebersicht = (immer + AbwesenheitsTyp.entries.filterNot { it in immer }).mapNotNull { typ ->
            when {
                // Wie im Urlaubskonto, also inkl. „bereits genommen“ beim Einstieg
                typ == AbwesenheitsTyp.URLAUB -> UebersichtZeile(typ, urlaub.genommen, urlaub.geplant)
                else -> tage[typ]?.let { UebersichtZeile(typ, it.genommen, it.geplant) }
                    ?: UebersichtZeile(typ, 0.0, 0.0).takeIf { typ in immer }
            }
        }
        return UrlaubUiState(
            laden = false,
            jahr = jahr,
            konto = urlaub,
            jahreskonfig = daten.jahreskonfigs.firstOrNull { it.jahr == jahr },
            bloecke = bloecke,
            uebersicht = uebersicht,
            vorjahrMoeglich = jahr > daten.einstellungen.stichtag.year,
        )
    }

    fun vorjahr() {
        if (uiState.value.vorjahrMoeglich) setzeJahr(jahr() - 1)
    }

    fun folgejahr() = setzeJahr(jahr() + 1)

    private fun jahr(): Int = gewaehltesJahr.value ?: zeit.heute().year

    /** Zurück beim laufenden Jahr folgt die Anzeige wieder dem Datum. */
    private fun setzeJahr(j: Int) {
        savedStateHandle[JAHR] = j.takeIf { it != zeit.heute().year }
    }

    // Werte des gewählten Jahres, z. B. laut Lohnabrechnung. Texteingaben melden `false` bei ungültiger Eingabe.

    /** Leer = berechnen. */
    fun setzeJahresanspruch(text: String): Boolean =
        mitWert({ if (text.isBlank()) null else Formatierung.parseTage(text) }) { t -> aendereJahr { it.copy(urlaubsanspruch = t) } }

    /** Leer = aus dem Vorjahr berechnen. */
    fun setzeJahresuebertrag(text: String): Boolean =
        mitWert({ if (text.isBlank()) null else Formatierung.parseTage(text, negativErlaubt = true) }) { t ->
            aendereJahr { it.copy(uebertragVorjahr = t) }
        }

    fun setzeBereitsGenommen(text: String): Boolean =
        mitWert({ Formatierung.parseTage(text) }) { t -> aendereJahr { it.copy(bereitsGenommen = t) } }

    private fun <T> mitWert(lesen: () -> T, anwenden: (T) -> Unit): Boolean {
        val wert = runCatching(lesen).getOrElse { return false }
        anwenden(wert)
        return true
    }

    private fun aendereJahr(aenderung: (Jahreskonfig) -> Jahreskonfig) {
        val j = jahr()
        viewModelScope.launch { konfiguration.aendereJahreskonfig(j, aenderung) }
    }

    fun abwesenheitEintragen(typ: AbwesenheitsTyp = AbwesenheitsTyp.URLAUB) {
        formular.oeffnen(AbwesenheitFormular(typ = typ))
    }

    /** Öffnet das Formular mit den Werten der Abwesenheit; Speichern ersetzt sie. */
    fun bearbeiten(block: AbwesenheitsBlock) {
        formular.oeffnen(
            AbwesenheitFormular(
                typ = block.typ,
                von = block.von,
                bis = block.bis,
                umfang = block.umfang,
                stundenText = block.stunden?.let(Formatierung::dauerEingabe).orEmpty(),
                notiz = block.notiz.orEmpty(),
                ersetzt = Ersetzung(block.schluessel, block.istBlock),
            ),
        )
    }

    fun formularAendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular) = formular.aendern(aenderung)

    fun formularSchliessen() = formular.schliessen()

    /** Beim Ändern ersetzt das Speichern die bisherige Fassung in derselben Transaktion. */
    fun formularSpeichern() = formular.speichern()

    fun loeschenAnfragen(block: AbwesenheitsBlock) {
        loeschen.value = block
    }

    fun loeschenAbbrechen() {
        loeschen.value = null
    }

    fun loeschenBestaetigen() {
        val block = loeschen.value ?: return
        viewModelScope.launch {
            if (block.istBlock) abwesenheiten.loescheBlock(block.schluessel) else abwesenheiten.loeschen(block.schluessel)
            loeschen.value = null
        }
    }

    private companion object {
        const val JAHR = "jahr"
    }
}
