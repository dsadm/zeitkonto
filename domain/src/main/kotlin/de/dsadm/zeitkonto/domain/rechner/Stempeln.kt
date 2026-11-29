package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

enum class StempelStatus { NICHT_ANWESEND, ARBEITET, IN_PAUSE }

object Stempeln {
    fun status(buchungen: List<Zeitbuchung>): StempelStatus {
        val offen = buchungen.filter { it.offen }
        return when {
            offen.any { it.typ == BuchungsTyp.PAUSE } -> StempelStatus.IN_PAUSE
            offen.any { it.typ == BuchungsTyp.ARBEIT } -> StempelStatus.ARBEITET
            else -> StempelStatus.NICHT_ANWESEND
        }
    }

    /** Offene Buchungen, die vor [heute] begonnen haben („Ausstempeln vergessen?“). */
    fun vergesseneBuchungen(buchungen: List<Zeitbuchung>, heute: LocalDate): List<Zeitbuchung> =
        buchungen.filter { it.offen && it.datum.isBefore(heute) }

    /**
     * Voraussichtliche Gehen-Zeit, zu der die Nettoarbeitszeit der [buchungen] eines Tages das
     * [soll] erreicht, wenn die offene Arbeitsbuchung ab [jetzt] weiterläuft. Simuliert die
     * vollständige Berechnung (Pausenregel, gestempelte Pausen, Unterbrechungen) minutengenau.
     *
     * @return `null`, wenn keine Arbeitsbuchung läuft, gerade Pause ist, das Soll schon erreicht ist
     *   oder es binnen 24 h nicht erreichbar ist.
     */
    fun voraussichtlichesGehen(
        jetzt: Instant,
        zone: ZoneId,
        buchungen: List<Zeitbuchung>,
        soll: Duration,
        regel: PausenRegel,
    ): ZonedDateTime? {
        if (status(buchungen) != StempelStatus.ARBEITET) return null
        fun netto(t: Instant) = ArbeitszeitRechner.berechne(buchungen, regel, t).netto
        if (netto(jetzt) >= soll) return null
        var tief = 0L // Minuten nach jetzt, Soll noch nicht erreicht
        var hoch = 24L * 60 // Minuten nach jetzt
        if (netto(jetzt.plus(Duration.ofMinutes(hoch))) < soll) return null
        // Netto ist monoton nicht fallend in der Zeit -> binäre Suche
        while (hoch - tief > 1) {
            val mitte = (tief + hoch) / 2
            if (netto(jetzt.plus(Duration.ofMinutes(mitte))) >= soll) hoch = mitte else tief = mitte
        }
        return jetzt.plus(Duration.ofMinutes(hoch)).atZone(zone)
    }
}
