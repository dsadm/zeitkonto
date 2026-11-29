package de.dsadm.zeitkonto.ui.common

import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate

/** Eingabe eines Arbeitszeitmodells (Assistent und Einstellungen). */
data class ModellEingabe(
    val wochenstundenText: String = "40",
    val arbeitstage: Set<DayOfWeek> = MO_FR,
    val individuell: Boolean = false,
    val tagesstundenText: Map<DayOfWeek, String> = DayOfWeek.entries.associateWith { if (it in MO_FR) "8:00" else "0:00" },
) {
    /** Wochenstunden bei gleichmäßiger Verteilung; `null` bei ungültiger Eingabe. */
    fun wochenstunden(): Duration? =
        runCatching { Formatierung.parseStunden(wochenstundenText, Duration.ofHours(168)) }.getOrNull()
            ?.takeIf { it > Duration.ZERO }

    /** Stunden je Arbeitstag; `null` bei ungültiger Eingabe oder ohne Arbeitstage. */
    fun stundenJeTag(): Map<DayOfWeek, Duration>? {
        if (arbeitstage.isEmpty()) return null
        return if (individuell) {
            val werte = arbeitstage.associateWith { tag ->
                runCatching { Formatierung.parseStunden(tagesstundenText[tag].orEmpty()) }.getOrNull() ?: return null
            }
            werte.takeIf { m -> m.values.all { it > Duration.ZERO } }
        } else {
            val woche = wochenstunden() ?: return null
            Arbeitszeitmodell.gleichverteilt("", LocalDate.MIN, woche, arbeitstage).stundenJeWochentag
        }
    }

    fun mitIndividuell(an: Boolean): ModellEingabe {
        if (!an) return copy(individuell = false)
        val verteilung = stundenJeTag().orEmpty()
        return copy(
            individuell = true,
            tagesstundenText = DayOfWeek.entries.associateWith { Formatierung.dauerEingabe(verteilung[it] ?: Duration.ZERO) },
        )
    }

    fun mitArbeitstag(tag: DayOfWeek) = copy(arbeitstage = if (tag in arbeitstage) arbeitstage - tag else arbeitstage + tag)

    companion object {
        val MO_FR = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

        fun aus(modell: Arbeitszeitmodell): ModellEingabe {
            val tage = modell.arbeitstage
            return ModellEingabe(
                wochenstundenText = Formatierung.dauerEingabe(modell.wochenstunden),
                arbeitstage = tage,
                individuell = tage.map { modell.stunden(it) }.distinct().size > 1,
                tagesstundenText = DayOfWeek.entries.associateWith { Formatierung.dauerEingabe(modell.stunden(it)) },
            )
        }
    }
}
