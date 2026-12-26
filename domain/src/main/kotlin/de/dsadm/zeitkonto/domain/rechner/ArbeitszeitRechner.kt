package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.Instant

data class Arbeitszeit(
    /** Summe der Arbeitsintervalle (Anwesenheit). */
    val brutto: Duration,
    /** Gestempelte Pausen innerhalb der Arbeitsintervalle. */
    val pauseGestempelt: Duration,
    /** Zusätzlich automatisch abgezogene Pause (Auffüllen auf Mindestpause). */
    val pauseAutomatisch: Duration,
    /** Mindestens eine Buchung ist offen (Ende fehlt). */
    val offen: Boolean,
    /**
     * Unterbrechungen zwischen Arbeitsblöcken desselben Tages (ausgestempelt und wieder eingestempelt).
     * Sie zählen als Ruhepause im Sinne des ArbZG, sind aber nicht Teil von [brutto].
     */
    val unterbrechungen: Duration = Duration.ZERO,
) {
    val pauseGesamt: Duration get() = pauseGestempelt + pauseAutomatisch
    val netto: Duration get() = brutto - pauseGesamt

    companion object {
        val LEER = Arbeitszeit(Duration.ZERO, Duration.ZERO, Duration.ZERO, false)
    }
}

object PausenRechner {
    /**
     * Gleitender Pausenabzug nach ArbZG: Die Gesamtpause wird so weit aufgefüllt, bis entweder
     * die Mindestpause der Stufe erreicht ist oder die Nettoarbeitszeit auf die Schwelle sinkt.
     * Die Schwellen beziehen sich auf die Nettoarbeitszeit („Arbeitszeit von mehr als …“).
     *
     * Beispiele (ohne gestempelte Pause, ArbZG-Stufen):
     * 6:10 → 6:00, 6:40 → 6:10, 9:20 → 8:50, 9:40 → 9:00, 10:00 → 9:15.
     *
     * @return zusätzlich abzuziehende Pause (≥ 0)
     */
    fun automatischerAbzug(brutto: Duration, pauseGestempelt: Duration, regel: PausenRegel): Duration {
        if (!regel.aktiv) return Duration.ZERO
        var pause = pauseGestempelt
        for (stufe in regel.stufen.sortedBy { it.abMehrAls }) {
            val netto = brutto - pause
            if (netto > stufe.abMehrAls && pause < stufe.mindestpause) {
                val bisSchwelle = netto - stufe.abMehrAls
                val fehlend = stufe.mindestpause - pause
                pause += minOf(fehlend, bisSchwelle)
            }
        }
        return pause - pauseGestempelt
    }
}

object ArbeitszeitRechner {
    /**
     * Berechnet die Arbeitszeit aus den Buchungen eines Tages. Offene Buchungen werden nur
     * berücksichtigt, wenn [jetzt] angegeben ist (Live-Anzeige für heute); sonst zählen sie 0.
     * Eine offene Pause läuft nur mit, solange auch eine Arbeitsbuchung offen ist; sonst wurde sie
     * vergessen und zählt wie an früheren Tagen nicht (es greift die Mindestpause).
     * Dauern werden über Instants berechnet, Tage mit Zeitumstellung (23 h / 25 h) sind damit korrekt.
     */
    fun berechne(buchungen: List<Zeitbuchung>, regel: PausenRegel, jetzt: Instant? = null): Arbeitszeit {
        if (buchungen.isEmpty()) return Arbeitszeit.LEER
        val offen = buchungen.any { it.offen }
        val arbeitOffen = buchungen.any { it.offen && it.typ == BuchungsTyp.ARBEIT }

        fun intervalle(typ: BuchungsTyp): List<Pair<Instant, Instant>> = buchungen
            .filter { it.typ == typ }
            .mapNotNull { b ->
                val live = jetzt.takeIf { typ == BuchungsTyp.ARBEIT || arbeitOffen }
                val ende = b.ende ?: live ?: return@mapNotNull null
                if (ende.isAfter(b.beginn)) b.beginn to ende else null
            }

        val arbeit = vereinige(intervalle(BuchungsTyp.ARBEIT))
        val pausen = vereinige(intervalle(BuchungsTyp.PAUSE))
        val brutto = arbeit.fold(Duration.ZERO) { acc, (a, b) -> acc + Duration.between(a, b) }
        val pauseGestempelt = schnittDauer(arbeit, pausen)
        val unterbrechungen = arbeit.zipWithNext { (_, ende), (beginn, _) -> Duration.between(ende, beginn) }
            .fold(Duration.ZERO) { acc, d -> acc + d }
        // Für die Pausenregel zählt die gesamte Spanne; Unterbrechungen gelten als genommene Pause.
        val auto = PausenRechner.automatischerAbzug(brutto + unterbrechungen, pauseGestempelt + unterbrechungen, regel)
        return Arbeitszeit(brutto, pauseGestempelt, auto, offen, unterbrechungen)
    }

    /** Vereinigt überlappende Intervalle (doppelte Buchungen zählen nicht doppelt). */
    internal fun vereinige(intervalle: List<Pair<Instant, Instant>>): List<Pair<Instant, Instant>> {
        val sortiert = intervalle.sortedBy { it.first }
        val ergebnis = mutableListOf<Pair<Instant, Instant>>()
        for (iv in sortiert) {
            val letzte = ergebnis.lastOrNull()
            if (letzte != null && !iv.first.isAfter(letzte.second)) {
                ergebnis[ergebnis.lastIndex] = letzte.first to maxOf(letzte.second, iv.second)
            } else {
                ergebnis += iv
            }
        }
        return ergebnis
    }

    private fun schnittDauer(a: List<Pair<Instant, Instant>>, b: List<Pair<Instant, Instant>>): Duration {
        var summe = Duration.ZERO
        for ((a1, a2) in a) for ((b1, b2) in b) {
            val start = maxOf(a1, b1)
            val ende = minOf(a2, b2)
            if (ende.isAfter(start)) summe += Duration.between(start, ende)
        }
        return summe
    }
}
