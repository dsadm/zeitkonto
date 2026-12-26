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
 * Läuft eine Schicht vom Vortag noch (Nachtschicht), ist das ihr Tag, bis sie endet.
 * Eine vergessene offene Buchung ([Stempeln.vergesseneBuchungen]) zählt nicht als Anwesenheit:
 * [status] ist dann [StempelStatus.NICHT_ANWESEND]. Kommen ist nur nach ihrer Korrektur möglich
 * ([stempelnMoeglich] = direkt, ohne Rückfrage).
 */
data class Tagesstand(
    /** Heute oder – solange sie läuft – der Tag einer Schicht vom Vortag. */
    val datum: LocalDate,
    val tag: TagesErgebnis,
    /** Buchungen, die zu heute zählen, nach Beginn sortiert. */
    val buchungen: List<Zeitbuchung>,
    val status: StempelStatus,
    /** Beginn der laufenden Arbeit bzw. der laufenden Pause. */
    val seit: Instant?,
    /** Wann das Soll (abzüglich Gutschrift) erreicht ist, wenn die laufende Arbeit weiterläuft. */
    val gehenUm: ZonedDateTime?,
    /** Tage, zu denen vergessene offene Buchungen zählen. */
    val vergesseneTage: List<LocalDate>,
    /** Die vergessene Arbeitsbuchung, deren Ende vor dem nächsten Kommen erfragt wird. */
    val vergesseneArbeit: Zeitbuchung? = null,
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
            val datum = konto.schichttag(jetzt) ?: jetzt.atZone(zone).toLocalDate()
            val tag = konto.tag(datum, jetzt)
            val vergessene = Stempeln.vergesseneBuchungen(alleBuchungen, jetzt, konto.grenze)
            val vergesseneIds = vergessene.map { it.id }.toSet()
            val buchungen = konto.buchungen(datum).sortedBy { it.beginn }
            // Vergessene Buchungen laufen nicht mehr: weder Anwesenheit noch Prognose
            val aktive = buchungen.filter { it.id !in vergesseneIds }
            val status = Stempeln.status(aktive)
            val laufend = when (status) {
                StempelStatus.IN_PAUSE -> aktive.lastOrNull { it.offen && it.typ == BuchungsTyp.PAUSE }
                StempelStatus.ARBEITET -> aktive.lastOrNull { it.offen && it.typ == BuchungsTyp.ARBEIT }
                StempelStatus.NICHT_ANWESEND -> null
            }
            val gehen = if (status == StempelStatus.ARBEITET) {
                val restSoll = (tag.soll.soll - tag.gutschrift).coerceAtLeast(Duration.ZERO)
                Stempeln.voraussichtlichesGehen(jetzt, zone, aktive, restSoll, konto.einstellungen.pausenRegel)
            } else {
                null
            }
            return Tagesstand(
                datum = datum,
                tag = tag,
                buchungen = buchungen,
                status = status,
                seit = laufend?.beginn,
                gehenUm = gehen,
                vergesseneTage = vergessene.map { konto.zuordnungstag(it) }.distinct().sorted(),
                vergesseneArbeit = vergessene.filter { it.typ == BuchungsTyp.ARBEIT }.minByOrNull { it.beginn },
            )
        }
    }
}
