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
     * Voraussichtliche Gehen-Zeit, zu der das [restSoll] erreicht ist, wenn ab [jetzt]
     * durchgearbeitet wird – inklusive noch fälliger automatischer Pause.
     * `null`, wenn nicht gearbeitet wird oder das Soll schon erreicht ist.
     */
    fun voraussichtlichesGehen(
        jetzt: Instant,
        zone: ZoneId,
        arbeitszeit: Arbeitszeit,
        soll: Duration,
        regel: PausenRegel,
        status: StempelStatus,
    ): ZonedDateTime? {
        if (status != StempelStatus.ARBEITET) return null
        if (arbeitszeit.netto >= soll) return null
        // Brutto suchen, bei dem netto = soll (monoton steigend) – minutengenau
        var brutto = arbeitszeit.brutto
        while (true) {
            val auto = PausenRechner.automatischerAbzug(brutto, arbeitszeit.pauseGestempelt, regel)
            val netto = brutto - arbeitszeit.pauseGestempelt - auto
            if (netto >= soll) break
            brutto += (soll - netto).coerceAtLeast(Duration.ofMinutes(1))
        }
        val fehlend = brutto - arbeitszeit.brutto
        return jetzt.plus(fehlend).atZone(zone)
    }
}
