package de.dsadm.zeitkonto.ui.kalender

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class KalenderTag(
    val datum: LocalDate,
    val imMonat: Boolean,
    val heute: Boolean,
    val feiertag: FeiertagArt?,
    /** Gewertete Abwesenheit. */
    val abwesenheit: AbwesenheitsTyp?,
    val abwesenheitHalb: Boolean,
    val homeoffice: Boolean,
    val hatBuchungen: Boolean,
    val offeneBuchung: Boolean,
    /** Tagessaldo; nur für vergangene/heutige Tage ab Stichtag mit Soll oder Ist. */
    val saldo: Duration?,
    val arbeitstag: Boolean,
)

data class KalenderUiState(
    val laden: Boolean = true,
    val monat: YearMonth = YearMonth.of(2000, 1),
    /** Wochen Mo–So, inklusive angrenzender Tage der Nachbarmonate. */
    val wochen: List<List<KalenderTag>> = emptyList(),
    val sollMonat: Duration = Duration.ZERO,
    val istMonat: Duration = Duration.ZERO,
    val feiertage: List<Pair<LocalDate, FeiertagArt>> = emptyList(),
    /** Der angezeigte Monat enthält heute („Heute“-Knopf dann überflüssig). */
    val aktuellerMonat: Boolean = true,
) {
    val saldoMonat: Duration get() = istMonat - sollMonat
}

@HiltViewModel
class KalenderViewModel @Inject constructor(
    kontoRepository: KontoRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    private val monat = MutableStateFlow(YearMonth.from(zeit.heute()))

    val uiState: StateFlow<KalenderUiState> =
        combine(kontoRepository.kontoDaten.filterNotNull(), monat) { daten, m -> berechne(daten, m) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KalenderUiState())

    fun vorMonat() = monat.update { it.minusMonths(1) }
    fun naechsterMonat() = monat.update { it.plusMonths(1) }
    fun heute() {
        monat.value = YearMonth.from(zeit.heute())
    }

    private fun berechne(daten: KontoDaten, m: YearMonth): KalenderUiState {
        val heute = zeit.heute()
        val konto = Zeitkonto(daten)
        val stichtag = daten.einstellungen.stichtag
        val buchungsTage = daten.buchungen.groupBy { it.datum }
        // with(MONDAY/SUNDAY) bleibt in derselben ISO-Woche
        val start = m.atDay(1).with(DayOfWeek.MONDAY)
        val ende = m.atEndOfMonth().with(DayOfWeek.SUNDAY)
        var soll = Duration.ZERO
        var ist = Duration.ZERO
        val tage = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(ende) }.map { d ->
            // Heute live rechnen (laufende Buchung zählt bis jetzt), sonst abgeschlossen
            val t = konto.tag(d, if (d == heute) zeit.jetzt() else null)
            val gewertet = !d.isAfter(heute) && !d.isBefore(stichtag)
            if (gewertet && YearMonth.from(d) == m) {
                soll += t.soll.soll
                ist += t.ist
            }
            val b = buchungsTage[d].orEmpty()
            KalenderTag(
                datum = d,
                imMonat = YearMonth.from(d) == m,
                heute = d == heute,
                feiertag = t.soll.feiertag?.art,
                abwesenheit = t.abwesenheit?.typ,
                abwesenheitHalb = t.abwesenheit?.umfang == Umfang.HALB,
                homeoffice = t.homeoffice,
                hatBuchungen = b.isNotEmpty(),
                offeneBuchung = b.any { it.offen },
                saldo = if (gewertet && (t.soll.soll > Duration.ZERO || t.ist > Duration.ZERO)) t.saldo else null,
                arbeitstag = t.soll.arbeitstag,
            )
        }.toList()
        val feiertage = konto.sollRechner.let { r ->
            generateSequence(m.atDay(1)) { it.plusDays(1) }.takeWhile { !it.isAfter(m.atEndOfMonth()) }
                .mapNotNull { d -> r.feiertag(d)?.let { d to it.art } }.toList()
        }
        return KalenderUiState(
            laden = false,
            monat = m,
            wochen = tage.chunked(7),
            sollMonat = soll,
            istMonat = ist,
            feiertage = feiertage,
            aktuellerMonat = m == YearMonth.from(heute),
        )
    }
}
