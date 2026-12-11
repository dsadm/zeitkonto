package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.Instant

object Erinnerung {
    /**
     * Ab wann an die offene Arbeitsbuchung erinnert wird: wenn sie als vergessen gilt, also
     * [grenze] nach ihrem Beginn (siehe [Stempeln.grenze]). `null`, wenn keine offen ist.
     */
    fun faellig(buchungen: List<Zeitbuchung>, grenze: Duration): Instant? =
        buchungen.filter { it.offen && it.typ == BuchungsTyp.ARBEIT }.minOfOrNull { it.beginn.plus(grenze) }

    /**
     * Nächster Termin nach [jetzt]: [faellig] selbst oder, solange die Buchung offen bleibt,
     * jeweils 24 h später.
     */
    fun naechsterZeitpunkt(faellig: Instant, jetzt: Instant): Instant {
        if (faellig.isAfter(jetzt)) return faellig
        val tage = Duration.between(faellig, jetzt).toDays() + 1
        return faellig.plus(Duration.ofDays(tage))
    }

    /** Erinnern, wenn eine Arbeitsbuchung als vergessen gilt. */
    fun erinnernNoetig(buchungen: List<Zeitbuchung>, jetzt: Instant, grenze: Duration): Boolean =
        Stempeln.vergesseneBuchungen(buchungen, jetzt, grenze).any { it.typ == BuchungsTyp.ARBEIT }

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
