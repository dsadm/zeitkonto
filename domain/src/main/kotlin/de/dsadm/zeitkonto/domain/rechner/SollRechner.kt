package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.feiertage.Feiertag
import de.dsadm.zeitkonto.domain.feiertage.FeiertagsRechner
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import java.time.Duration
import java.time.LocalDate
import java.time.Month

data class TagesSoll(
    val datum: LocalDate,
    /** Tatsächliches Soll des Tages nach Feiertagen und Sondertagregel. */
    val soll: Duration,
    /** Soll laut Arbeitszeitmodell (ohne Feiertag/Sondertag). */
    val regelSoll: Duration,
    val feiertag: Feiertag?,
    /** 24.12. oder 31.12. */
    val sondertag: Boolean,
) {
    /** Laut Modell ein Arbeitstag (unabhängig von Feiertagen). */
    val regulaererArbeitstag: Boolean get() = regelSoll > Duration.ZERO

    /** Tag, an dem tatsächlich zu arbeiten ist (Soll > 0). */
    val arbeitstag: Boolean get() = soll > Duration.ZERO

    /** Halber Sondertag (24./31.12. mit Regel „halber Tag“ an einem Arbeitstag). */
    val halberTag: Boolean get() = sondertag && arbeitstag && soll < regelSoll
}

class SollRechner(
    private val einstellungen: Einstellungen,
    modelle: List<Arbeitszeitmodell>,
    private val feiertage: FeiertagsRechner = FeiertagsRechner(einstellungen.bundesland, einstellungen.regionaleFeiertage),
) {
    private val modelleSortiert = modelle.sortedBy { it.gueltigAb }

    /** Das am [datum] gültige Modell; vor dem ersten Modell gibt es kein Soll. */
    fun modellAm(datum: LocalDate): Arbeitszeitmodell? = modelleSortiert.lastOrNull { !it.gueltigAb.isAfter(datum) }

    fun feiertag(datum: LocalDate): Feiertag? = feiertage.feiertag(datum)

    fun soll(datum: LocalDate): TagesSoll {
        val regel = modellAm(datum)?.stunden(datum.dayOfWeek) ?: Duration.ZERO
        val feiertag = feiertage.feiertag(datum)
        val sondertag = datum.month == Month.DECEMBER && (datum.dayOfMonth == 24 || datum.dayOfMonth == 31)
        val soll = when {
            feiertag != null -> Duration.ZERO
            sondertag -> when (einstellungen.sondertagregel) {
                Sondertagregel.HALBER_TAG -> regel.dividedBy(2)
                Sondertagregel.GANZER_TAG -> regel
                Sondertagregel.FREI -> Duration.ZERO
            }
            else -> regel
        }
        return TagesSoll(datum, soll, regel, feiertag, sondertag)
    }
}
