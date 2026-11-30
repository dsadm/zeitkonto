package de.dsadm.zeitkonto.ui.zeitkonto

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.Stempeln
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormularLogik
import de.dsadm.zeitkonto.ui.common.ticker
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
import javax.inject.Inject

data class TagZeile(
    val datum: LocalDate,
    val soll: Duration,
    val ist: Duration,
    val saldo: Duration,
    val feiertag: FeiertagArt?,
    val abwesenheit: AbwesenheitsTyp?,
    val homeoffice: Boolean,
)

data class WocheZeile(
    val jahr: Int,
    val kw: Int,
    val von: LocalDate,
    val bis: LocalDate,
    val soll: Duration,
    val ist: Duration,
    val saldo: Duration,
    val tage: List<TagZeile>,
    /** Enthält den heutigen Tag (wird beim Öffnen aufgeklappt gezeigt). */
    val aktuell: Boolean = false,
)

data class ZeitkontoUiState(
    val laden: Boolean = true,
    /** Saldo inklusive des laufenden Tages (live). */
    val saldo: Duration = Duration.ZERO,
    /** Saldo zum Ende des Vortags. */
    val saldoVortag: Duration = Duration.ZERO,
    val gleittage: Double = 0.0,
    /** Bereits eingetragene zukünftige Gleittage (0 = keine). */
    val geplanteGleittage: Double = 0.0,
    /** Saldo, nachdem alle geplanten Gleittage erreicht sind (ohne sonstige künftige Tage). */
    val saldoNachPlanung: Duration = Duration.ZERO,
    val obergrenze: Duration? = null,
    val obergrenzeUeberschritten: Boolean = false,
    val wochen: List<WocheZeile> = emptyList(),
    val formular: AbwesenheitFormular? = null,
    /**
     * Der heutige Tag läuft noch (eingestempelt oder noch nichts gebucht): Ein Minus ist dann
     * noch kein Defizit, sondern offene Restzeit.
     */
    val tagOffen: Boolean = false,
)

@HiltViewModel
class ZeitkontoViewModel @Inject constructor(
    private val kontoRepository: KontoRepository,
    private val abwesenheiten: AbwesenheitRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    /** Roheingabe des Formulars; Vorschau und Validierung werden aus den aktuellen Daten abgeleitet. */
    private val formular = MutableStateFlow<AbwesenheitFormular?>(null)

    val uiState: StateFlow<ZeitkontoUiState> =
        combine(kontoRepository.kontoDaten.filterNotNull(), ticker(zeit, 60_000), formular) { daten, jetzt, f ->
            berechne(daten, jetzt).copy(formular = f?.let { AbwesenheitFormularLogik.aktualisiere(it, Zeitkonto(daten)) })
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ZeitkontoUiState())

    private fun berechne(daten: KontoDaten, jetzt: Instant): ZeitkontoUiState {
        val heute = jetzt.atZone(zeit.zone()).toLocalDate()
        val k = Zeitkonto(daten)
        val stand = k.saldo(heute, jetzt)
        val vortag = k.saldo(heute.minusDays(1))
        val planung = k.geplanteGleittage(heute)
        val stichtag = daten.einstellungen.stichtag
        // Alle Wochen seit dem Stichtag; die LazyColumn rendert nur die sichtbaren Karten
        val wochen = if (heute.isBefore(stichtag)) {
            emptyList()
        } else {
            k.wochen(stichtag, heute, jetzt).mapNotNull { w ->
                val tage = w.tage.filter { !it.datum.isAfter(heute) && !it.datum.isBefore(stichtag) }
                if (tage.isEmpty()) return@mapNotNull null
                val soll = tage.fold(Duration.ZERO) { a, t -> a + t.soll.soll }
                val ist = tage.fold(Duration.ZERO) { a, t -> a + t.ist }
                WocheZeile(
                    jahr = w.jahr,
                    kw = w.kw,
                    von = tage.first().datum,
                    bis = tage.last().datum,
                    soll = soll,
                    ist = ist,
                    saldo = ist - soll,
                    aktuell = !heute.isAfter(tage.last().datum),
                    tage = tage.map {
                        TagZeile(it.datum, it.soll.soll, it.ist, it.saldo, it.soll.feiertag?.art, it.abwesenheit?.typ, it.homeoffice)
                    },
                )
            }.reversed()
        }
        return ZeitkontoUiState(
            laden = false,
            saldo = stand.saldo,
            saldoVortag = vortag.saldo,
            gleittage = stand.gleittage,
            geplanteGleittage = planung.tage,
            saldoNachPlanung = stand.saldo - planung.abzug,
            obergrenze = daten.einstellungen.saldoObergrenze,
            obergrenzeUeberschritten = stand.obergrenzeUeberschritten,
            wochen = wochen,
            tagOffen = Stempeln.status(daten.buchungen) != StempelStatus.NICHT_ANWESEND || daten.buchungen.none { it.datum == heute },
        )
    }

    fun gleittagPlanen() {
        val morgen = zeit.heute().plusDays(1)
        formular.value = AbwesenheitFormular(typ = AbwesenheitsTyp.GLEITTAG, von = morgen, bis = morgen, typWaehlbar = false)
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
}
