package de.dsadm.zeitkonto.ui.zeitkonto

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormularSteuerung
import de.dsadm.zeitkonto.ui.common.laufendeTage
import de.dsadm.zeitkonto.ui.common.ticker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    /** Noch nicht abgeschlossen (heute bzw. Nachtschicht): ein Minus ist „noch offen“, keine Wertung. */
    val laeuft: Boolean = false,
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
    /** Saldo zum Ende des Tages vor dem laufenden (gestern bzw. vor der Nachtschicht). */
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
     * Der laufende Tag ist noch offen (eingestempelt oder noch nichts gebucht): Ein Minus ist dann
     * noch kein Defizit, sondern offene Restzeit.
     */
    val tagOffen: Boolean = false,
) {
    /** Saldo der laufenden Tage (bei einer Nachtschicht auch ihr Tag), solange sie laufen; sonst `null`. */
    val laufenderTag: Duration? get() = if (tagOffen) saldo - saldoVortag else null
}

@HiltViewModel
class ZeitkontoViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val kontoRepository: KontoRepository,
    private val abwesenheiten: AbwesenheitRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    private val formular = AbwesenheitFormularSteuerung(viewModelScope, savedStateHandle, kontoRepository, abwesenheiten)

    val uiState: StateFlow<ZeitkontoUiState> =
        combine(kontoRepository.konto.filterNotNull(), ticker(zeit, 60_000), formular.eingabe) { konto, jetzt, f ->
            berechne(konto, jetzt).copy(formular = formular.anzeige(f, konto))
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ZeitkontoUiState())

    private fun berechne(k: Zeitkonto, jetzt: Instant): ZeitkontoUiState {
        val zone = zeit.zone()
        val heute = jetzt.atZone(zone).toLocalDate()
        val daten = k.daten
        val stand = k.saldoJetzt(jetzt, zone)
        // Läuft eine Nachtschicht, zählt auch ihr Tag (gestern) noch zum offenen Stand
        val laufende = k.laufendeTage(jetzt, zone)
        val vortag = k.saldo(k.heute(jetzt, zone).datum.minusDays(1))
        val planung = k.geplanteGleittage(heute)
        // Alle Wochen seit dem Stichtag; die LazyColumn rendert nur die sichtbaren Karten
        val wochen = k.zeitraum(daten.einstellungen.stichtag, heute, jetzt, zone).wochen().map { w ->
            WocheZeile(
                jahr = w.jahr,
                kw = w.kw,
                von = w.tage.first().datum,
                bis = w.tage.last().datum,
                soll = w.soll,
                ist = w.ist,
                saldo = w.saldo,
                aktuell = w.tage.last().datum == heute,
                tage = w.tage.map {
                    TagZeile(
                        it.datum, it.soll.soll, it.ist, it.saldo, it.soll.feiertag?.art, it.abwesenheit?.typ, it.homeoffice,
                        laeuft = it.datum in laufende,
                    )
                },
            )
        }.reversed()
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
            tagOffen = laufende.isNotEmpty(),
        )
    }

    fun gleittagPlanen() {
        val morgen = zeit.heute().plusDays(1)
        formular.oeffnen(AbwesenheitFormular(typ = AbwesenheitsTyp.GLEITTAG, von = morgen, bis = morgen, typWaehlbar = false))
    }

    fun formularAendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular) = formular.aendern(aenderung)

    fun formularSchliessen() = formular.schliessen()

    fun formularSpeichern() = formular.speichern()
}
