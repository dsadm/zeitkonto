package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.LocalDate

/**
 * Welchem Tag eine Buchung zugerechnet wird.
 *
 * Grundsätzlich zählt eine Buchung zu ihrem Beginntag. Ausnahmen bei Nachtschichten:
 *
 * - Ein Arbeitsblock, der nach Mitternacht höchstens [LUECKE_HOECHSTENS] nach dem Ende eines
 *   Blocks der Schicht vom Vortag beginnt, setzt diese Schicht fort und zählt zu deren Tag. Das
 *   gilt auch für jeden weiteren Block, solange er noch am Folgetag des Schichttags beginnt. So
 *   gilt die Lücke als Pause, und die Pausenregel rechnet über die ganze Schicht.
 * - Eine Pause, die nach Mitternacht innerhalb einer Arbeitsbuchung eines früheren Schichttags
 *   beginnt, gehört zur Schicht. Sonst stünde sie am Folgetag ohne Arbeit, mit der sie sich
 *   überschneidet, und würde nirgends abgezogen. Eine noch offene Schicht reicht dafür höchstens
 *   [offenBis][tag] über ihren Beginn hinaus.
 */
object Tageszuordnung {

    /** Standard für `offenBis`: so weit reicht eine offene Schicht höchstens. */
    val OFFEN_HOECHSTENS: Duration = Duration.ofHours(24)

    /**
     * Längste Unterbrechung, nach der ein Arbeitsblock nach Mitternacht noch zur Schicht vom Vortag
     * zählt. Länger als jede übliche Pause, aber deutlich kürzer als die Ruhezeit vor der nächsten Schicht.
     */
    val LUECKE_HOECHSTENS: Duration = Duration.ofHours(2)

    /** Der Tag, zu dem [buchung] zählt; [alle] sind sämtliche Buchungen (für die Schichtsuche). */
    fun tag(buchung: Zeitbuchung, alle: List<Zeitbuchung>, offenBis: Duration = OFFEN_HOECHSTENS): LocalDate =
        abweichungen(alle, offenBis)[buchung.id] ?: buchung.datum

    /** Alle Buchungen nach dem Tag gruppiert, zu dem sie zählen. */
    fun jeTag(buchungen: List<Zeitbuchung>, offenBis: Duration = OFFEN_HOECHSTENS): Map<LocalDate, List<Zeitbuchung>> {
        val abweichend = abweichungen(buchungen, offenBis)
        if (abweichend.isEmpty()) return buchungen.groupBy { it.datum }
        return buchungen.groupBy { abweichend[it.id] ?: it.datum }
    }

    private fun Zeitbuchung.ueberMitternacht() = endeZoned?.toLocalDate()?.isAfter(datum) == true

    /** Buchungen (Id), die nicht zu ihrem Beginntag zählen, mit dem Tag, zu dem sie zählen. */
    private fun abweichungen(buchungen: List<Zeitbuchung>, offenBis: Duration): Map<String, LocalDate> {
        // Nur Arbeitsbuchungen über Mitternacht und offene kommen als Schicht in Frage: meist keine einzige
        if (buchungen.none { it.typ == BuchungsTyp.ARBEIT && (it.offen || it.ueberMitternacht()) }) return emptyMap()
        val abweichend = mutableMapOf<String, LocalDate>()
        val arbeit = buchungen.filter { it.typ == BuchungsTyp.ARBEIT }.sortedBy { it.beginn }
        // Beendete Blöcke je Tag, zu dem sie zählen: nur sie können fortgesetzt werden
        val beendet = mutableMapOf<LocalDate, MutableList<Zeitbuchung>>()
        // Blöcke, die über ihren Tag hinausreichen (können); nur in ihnen liegen Pausen eines früheren Tages
        val schichten = mutableListOf<Pair<Zeitbuchung, LocalDate>>()
        for (a in arbeit) {
            val vortag = a.datum.minusDays(1)
            val setztFort = beendet[vortag].orEmpty().any { v ->
                // Die Schicht muss über Mitternacht gegangen sein
                v.endeZoned!!.toLocalDate().isAfter(vortag) &&
                    Duration.between(v.ende, a.beginn) <= LUECKE_HOECHSTENS
            }
            val tag = if (setztFort) vortag else a.datum
            if (setztFort) abweichend[a.id] = tag
            if (!a.offen) beendet.getOrPut(tag) { mutableListOf() } += a
            if (a.offen || a.endeZoned!!.toLocalDate().isAfter(tag)) schichten += a to tag
        }
        for (pause in buchungen) {
            if (pause.typ != BuchungsTyp.PAUSE) continue
            val schicht = schichten.firstOrNull { (a, tag) ->
                val ende = a.ende ?: a.beginn.plus(offenBis)
                tag.isBefore(pause.datum) && !pause.beginn.isBefore(a.beginn) && pause.beginn.isBefore(ende)
            }
            if (schicht != null) abweichend[pause.id] = schicht.second
        }
        return abweichend
    }
}
