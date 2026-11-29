package de.dsadm.zeitkonto.ui.urlaub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormularLogik
import de.dsadm.zeitkonto.ui.abwesenheit.Ersetzung
import de.dsadm.zeitkonto.ui.common.Formatierung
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

data class UrlaubUiState(
    val laden: Boolean = true,
    val jahr: Int = 0,
    val konto: UrlaubsKonto? = null,
    val bloecke: List<AbwesenheitsBlock> = emptyList(),
    val formular: AbwesenheitFormular? = null,
    val loeschenBestaetigen: AbwesenheitsBlock? = null,
    val vorjahrMoeglich: Boolean = false,
)

@HiltViewModel
class UrlaubViewModel @Inject constructor(
    private val kontoRepository: KontoRepository,
    private val abwesenheiten: AbwesenheitRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    private val jahr = MutableStateFlow(zeit.heute().year)
    /** Roheingabe; Vorschau und Validierung werden aus den aktuellen Daten abgeleitet. */
    private val formular = MutableStateFlow<AbwesenheitFormular?>(null)
    private val loeschen = MutableStateFlow<AbwesenheitsBlock?>(null)

    val uiState: StateFlow<UrlaubUiState> =
        combine(kontoRepository.kontoDaten.filterNotNull(), jahr, formular, loeschen) { daten, j, f, l ->
            berechne(daten, j).copy(
                formular = f?.let { AbwesenheitFormularLogik.aktualisiere(it, Zeitkonto(daten)) },
                loeschenBestaetigen = l,
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UrlaubUiState())

    private fun berechne(daten: KontoDaten, jahr: Int): UrlaubUiState {
        val heute = zeit.heute()
        val k = Zeitkonto(daten)
        val bloecke = daten.abwesenheiten
            .filter { it.datum.year == jahr }
            .groupBy { it.blockId ?: it.id }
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
        return UrlaubUiState(
            laden = false,
            jahr = jahr,
            konto = k.urlaub(jahr, heute),
            bloecke = bloecke,
            vorjahrMoeglich = jahr > daten.einstellungen.stichtag.year,
        )
    }

    fun vorjahr() {
        if (uiState.value.vorjahrMoeglich) jahr.update { it - 1 }
    }

    fun folgejahr() = jahr.update { it + 1 }

    fun abwesenheitEintragen(typ: AbwesenheitsTyp = AbwesenheitsTyp.URLAUB) {
        formular.value = AbwesenheitFormular(typ = typ)
    }

    /** Öffnet das Formular mit den Werten der Abwesenheit; Speichern ersetzt sie. */
    fun bearbeiten(block: AbwesenheitsBlock) {
        formular.value = AbwesenheitFormular(
            typ = block.typ,
            von = block.von,
            bis = block.bis,
            umfang = block.umfang,
            stundenText = block.stunden?.let(Formatierung::dauerEingabe).orEmpty(),
            notiz = block.notiz.orEmpty(),
            ersetzt = Ersetzung(block.schluessel, block.istBlock),
        )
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
            if (AbwesenheitFormularLogik.speichereAktuell(roh, kontoRepository, abwesenheiten)) {
                // Erst nach erfolgreichem Speichern die alte Fassung entfernen – so geht nie etwas verloren
                roh.ersetzt?.let { alt ->
                    if (alt.istBlock) abwesenheiten.loescheBlock(alt.schluessel) else abwesenheiten.loeschen(alt.schluessel)
                }
                formular.value = null
            }
        }
    }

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
}
