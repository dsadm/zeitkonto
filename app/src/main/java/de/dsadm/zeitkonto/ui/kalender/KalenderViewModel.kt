package de.dsadm.zeitkonto.ui.kalender

import de.dsadm.zeitkonto.ui.common.laufendeTage
import de.dsadm.zeitkonto.ui.common.ticker
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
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
    /** Abwesenheit der anderen Tageshälfte (z. B. halb krank, halb Urlaub). */
    val zweiteAbwesenheit: AbwesenheitsTyp? = null,
    val homeoffice: Boolean,
    val hatBuchungen: Boolean,
    val offeneBuchung: Boolean,
    /** Tagessaldo; nur für vergangene/heutige Tage ab Stichtag mit Soll oder Ist. */
    val saldo: Duration?,
    val arbeitstag: Boolean,
    /** Erstes Kommen und letztes Gehen (null bei offener Buchung) – für die Detailzeile. */
    val kommen: LocalTime? = null,
    val gehen: LocalTime? = null,
    val pause: Duration = Duration.ZERO,
    /** Ist nur für gewertete Tage (ab Stichtag bis heute). */
    val ist: Duration? = null,
    /** Tagessoll; auch für künftige Tage. */
    val soll: Duration = Duration.ZERO,
    /** Noch nicht abgeschlossen (heute bzw. Nachtschicht): ein Minus ist „noch offen“, keine Wertung. */
    val laeuft: Boolean = false,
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
    /** Saldo der noch laufenden Tage dieses Monats; `null`, wenn keiner läuft. */
    val laufenderTag: Duration? = null,
) {
    val saldoMonat: Duration get() = istMonat - sollMonat
}

@HiltViewModel
class KalenderViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    kontoRepository: KontoRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    /**
     * Geblätterter Monat; übersteht das Beenden des Prozesses. `null` = der laufende: Der Tab behält sein
     * ViewModel und soll nach einem Monats- oder Jahreswechsel nicht stehen bleiben.
     */
    private val gewaehlterMonat = handle.getStateFlow<String?>(MONAT, null)

    // Minütlich neu: Ist des laufenden Tages und die Heute-Markierung (auch über Mitternacht)
    val uiState: StateFlow<KalenderUiState> =
        combine(kontoRepository.konto.filterNotNull(), gewaehlterMonat, ticker(zeit, 60_000)) { konto, m, _ ->
            berechne(konto, m?.let(YearMonth::parse) ?: YearMonth.from(zeit.heute()))
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KalenderUiState())

    /** Zurück beim laufenden Monat folgt die Anzeige wieder dem Datum. */
    private fun setzeMonat(m: YearMonth) {
        handle[MONAT] = m.takeIf { it != YearMonth.from(zeit.heute()) }?.toString()
    }

    fun vorMonat() = setzeMonat(aktuell().minusMonths(1))
    fun naechsterMonat() = setzeMonat(aktuell().plusMonths(1))
    fun heute() = setzeMonat(YearMonth.from(zeit.heute()))

    private fun aktuell(): YearMonth = gewaehlterMonat.value?.let(YearMonth::parse) ?: YearMonth.from(zeit.heute())

    private fun berechne(konto: Zeitkonto, m: YearMonth): KalenderUiState {
        val jetzt = zeit.jetzt()
        val zone = zeit.zone()
        val heute = jetzt.atZone(zone).toLocalDate()
        // with(MONDAY/SUNDAY) bleibt in derselben ISO-Woche
        val start = m.atDay(1).with(DayOfWeek.MONDAY)
        val ende = m.atEndOfMonth().with(DayOfWeek.SUNDAY)
        // Gewertet: ab Stichtag bis heute, heute live – wie Zeitkonto und Monatsabschluss
        val gewertet = konto.zeitraum(start, ende, jetzt, zone)
        val gewerteteTage = gewertet.tage.associateBy { it.datum }
        val monat = gewertet.teil(m.atDay(1), m.atEndOfMonth())
        val laufende = konto.laufendeTage(jetzt, zone)
        val tage = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(ende) }.map { d ->
            val g = gewerteteTage[d]
            val t = g ?: konto.tag(d)
            val b = konto.buchungen(d)
            val arbeit = b.filter { it.typ == BuchungsTyp.ARBEIT }
            KalenderTag(
                datum = d,
                imMonat = YearMonth.from(d) == m,
                heute = d == heute,
                feiertag = t.soll.feiertag?.art,
                abwesenheit = t.abwesenheit?.typ,
                abwesenheitHalb = t.abwesenheit?.umfang == Umfang.HALB,
                zweiteAbwesenheit = t.anteile.getOrNull(1)?.abwesenheit?.typ,
                homeoffice = t.homeoffice,
                hatBuchungen = b.isNotEmpty(),
                offeneBuchung = b.any { it.offen },
                saldo = if (g != null && (g.soll.soll > Duration.ZERO || g.ist > Duration.ZERO)) g.saldo else null,
                arbeitstag = t.soll.arbeitstag,
                // Nach Zeitpunkt, nicht nach Uhrzeit: Blöcke einer Nachtschicht liegen auch nach Mitternacht
                kommen = arbeit.minByOrNull { it.beginn }?.beginnZoned?.toLocalTime(),
                gehen = if (arbeit.any { it.offen }) null else arbeit.maxByOrNull { it.ende!! }?.endeZoned?.toLocalTime(),
                pause = t.arbeitszeit.pauseGesamt,
                ist = g?.ist,
                soll = t.soll.soll,
                laeuft = d in laufende,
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
            sollMonat = monat.soll,
            istMonat = monat.ist,
            feiertage = feiertage,
            aktuellerMonat = m == YearMonth.from(heute),
            laufenderTag = laufende.filter { YearMonth.from(it) == m }.mapNotNull { gewerteteTage[it]?.saldo }
                .reduceOrNull(Duration::plus),
        )
    }

    private companion object {
        const val MONAT = "monat"
    }
}
