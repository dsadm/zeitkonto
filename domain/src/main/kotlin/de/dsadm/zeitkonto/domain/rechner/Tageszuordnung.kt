package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.LocalDate

/**
 * Welchem Tag eine Buchung zugerechnet wird.
 *
 * Grundsätzlich zählt eine Buchung zu ihrem Beginntag. Ausnahme: Eine Pause, die nach
 * Mitternacht innerhalb einer abgeschlossenen Arbeitsbuchung eines früheren Tages beginnt
 * (Nachtschicht), gehört zur Schicht und damit zu deren Tag. Sonst stünde sie am Folgetag ohne
 * Arbeit, mit der sie sich überschneidet, und würde nirgends abgezogen.
 */
object Tageszuordnung {

    /** Der Tag, zu dem [buchung] zählt; [alle] sind sämtliche Buchungen (für die Schichtsuche). */
    fun tag(buchung: Zeitbuchung, alle: List<Zeitbuchung>): LocalDate {
        if (buchung.typ != BuchungsTyp.PAUSE) return buchung.datum
        val schicht = alle.firstOrNull { a ->
            val ende = a.ende
            a.typ == BuchungsTyp.ARBEIT && ende != null &&
                a.datum.isBefore(buchung.datum) &&
                !buchung.beginn.isBefore(a.beginn) && buchung.beginn.isBefore(ende)
        }
        return schicht?.datum ?: buchung.datum
    }

    /** Alle Buchungen nach dem Tag gruppiert, zu dem sie zählen. */
    fun jeTag(buchungen: List<Zeitbuchung>): Map<LocalDate, List<Zeitbuchung>> {
        // Nur Arbeitsbuchungen über Mitternacht kommen als Schicht in Frage: meist keine einzige
        val schichten = buchungen.filter { a ->
            a.typ == BuchungsTyp.ARBEIT && a.endeZoned?.toLocalDate()?.isAfter(a.datum) == true
        }
        if (schichten.isEmpty()) return buchungen.groupBy { it.datum }
        return buchungen.groupBy { tag(it, schichten) }
    }
}
