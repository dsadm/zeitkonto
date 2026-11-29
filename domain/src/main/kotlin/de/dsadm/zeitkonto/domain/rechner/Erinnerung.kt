package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

object Erinnerung {
    /**
     * Nächster Zeitpunkt der täglichen Erinnerung „Ausstempeln vergessen?“ – heute, falls die
     * Uhrzeit noch nicht erreicht ist, sonst morgen. Fällt die Uhrzeit in eine Lücke der
     * Zeitumstellung, wird sie nach java.time-Regeln nach hinten verschoben.
     */
    fun naechsterZeitpunkt(jetzt: ZonedDateTime, uhrzeit: LocalTime): ZonedDateTime {
        val heute = ZonedDateTime.of(jetzt.toLocalDate(), uhrzeit, jetzt.zone)
        return if (heute.isAfter(jetzt)) heute else ZonedDateTime.of(jetzt.toLocalDate().plusDays(1), uhrzeit, jetzt.zone)
    }

    /** Erinnern, wenn eine Arbeitsbuchung offen ist. */
    fun erinnernNoetig(offeneBuchungen: List<Zeitbuchung>): Boolean = offeneBuchungen.any { it.typ == BuchungsTyp.ARBEIT }

    /**
     * Vorschlag für das Ende einer vergessenen Arbeitsbuchung: der Zeitpunkt, zu dem das
     * [tagessoll] erreicht gewesen wäre (inkl. Pausenregel und bereits abgeschlossener Buchungen
     * des Tages). Ohne Soll oder bei bereits erfülltem Soll: [standardDauer] nach Beginn.
     */
    fun vorgeschlagenesEnde(
        offen: Zeitbuchung,
        buchungenDesTages: List<Zeitbuchung>,
        tagessoll: Duration,
        regel: PausenRegel,
        standardDauer: Duration = Duration.ofHours(8),
    ): Instant {
        // Abgeschlossene Buchungen plus die offene Arbeitsbuchung; offene Pausen werden mit ihr beendet.
        val relevant = buchungenDesTages.filter { !it.offen } + offen
        val gehen = Stempeln.voraussichtlichesGehen(
            jetzt = offen.beginn,
            zone = offen.zeitzone,
            buchungen = relevant,
            soll = tagessoll,
            regel = regel,
        )
        return gehen?.toInstant()?.takeIf { it.isAfter(offen.beginn) } ?: offen.beginn.plus(standardDauer)
    }
}
