package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Stand des laufenden Tages, wie ihn Heute, Widget/Kachel und Zeitkonto zeigen.
 * Erzeugt über [Zeitkonto.heute].
 *
 * Eine offene Buchung von einem Vortag („Ausstempeln vergessen“) zählt nicht als Anwesenheit
 * heute: [status] ist dann [StempelStatus.NICHT_ANWESEND], und Stempeln ist gesperrt, bis die
 * Buchung korrigiert ist ([stempelnMoeglich]).
 */
data class Tagesstand(
    val datum: LocalDate,
    val tag: TagesErgebnis,
    /** Buchungen, die heute begonnen haben, nach Beginn sortiert. */
    val buchungen: List<Zeitbuchung>,
    val status: StempelStatus,
    /** Beginn der laufenden Arbeit bzw. der laufenden Pause. */
    val seit: Instant?,
    /** Wann das Soll (abzüglich Gutschrift) erreicht ist, wenn die laufende Arbeit weiterläuft. */
    val gehenUm: ZonedDateTime?,
    /** Beginntage offener Buchungen von Vortagen. */
    val vergesseneTage: List<LocalDate>,
) {
    val vergessen: Boolean get() = vergesseneTage.isNotEmpty()
    val stempelnMoeglich: Boolean get() = !vergessen

    /**
     * Der Tag ist noch nicht abgeschlossen (läuft oder hat noch nicht begonnen): ein negativer
     * Tagessaldo ist dann „noch offen“ und kein Minus.
     */
    val laeuftNoch: Boolean get() = status != StempelStatus.NICHT_ANWESEND || buchungen.isEmpty()

    internal companion object {
        fun berechne(konto: Zeitkonto, alleBuchungen: List<Zeitbuchung>, jetzt: Instant, zone: ZoneId): Tagesstand {
            val heute = jetzt.atZone(zone).toLocalDate()
            val tag = konto.tag(heute, jetzt)
            val vergessene = Stempeln.vergesseneBuchungen(alleBuchungen, heute)
            val heutige = alleBuchungen.filter { it.datum == heute }.sortedBy { it.beginn }
            val status = if (vergessene.isEmpty()) Stempeln.status(heutige) else StempelStatus.NICHT_ANWESEND
            val laufend = when (status) {
                StempelStatus.IN_PAUSE -> heutige.lastOrNull { it.offen && it.typ == BuchungsTyp.PAUSE }
                StempelStatus.ARBEITET -> heutige.lastOrNull { it.offen && it.typ == BuchungsTyp.ARBEIT }
                StempelStatus.NICHT_ANWESEND -> null
            }
            val gehen = if (status == StempelStatus.ARBEITET) {
                val restSoll = (tag.soll.soll - tag.gutschrift).coerceAtLeast(Duration.ZERO)
                Stempeln.voraussichtlichesGehen(jetzt, zone, heutige, restSoll, konto.einstellungen.pausenRegel)
            } else {
                null
            }
            return Tagesstand(
                datum = heute,
                tag = tag,
                buchungen = heutige,
                status = status,
                seit = laufend?.beginn,
                gehenUm = gehen,
                vergesseneTage = vergessene.map { it.datum }.distinct().sorted(),
            )
        }
    }
}
