package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Abendliche Erinnerung „Heute noch keine Zeit erfasst“ an Tagen mit Soll, an denen weder eine
 * Buchung noch eine Abwesenheit (auch halbe) eingetragen ist. Die Uhrzeit ergibt sich aus dem
 * üblichen Arbeitsende des Wochentags laut Verlauf plus [VERSATZ].
 */
object EintragErinnerung {
    /** Arbeitsende, solange der Verlauf zu wenig Tage hat. */
    val ERSATZ_ENDE: LocalTime = LocalTime.of(17, 0)
    val VERSATZ: Duration = Duration.ofHours(2)
    /** Spätester Zeitpunkt, damit die Erinnerung nicht in den nächsten Tag rutscht. */
    val SPAETESTENS: LocalTime = LocalTime.of(23, 30)
    /** So viele zurückliegende gleiche Wochentage mit Eintrag fließen ein. */
    const val ANZAHL_TAGE = 8
    /** Ab so vielen Tagen gilt der Verlauf statt [ERSATZ_ENDE]. */
    const val MINDEST_TAGE = 3
    /** So weit sucht die Planung nach dem nächsten Tag, an dem erinnert werden müsste. */
    const val SUCHE_TAGE = 60L

    /** Erinnern, wenn am [datum] ein Soll besteht und noch nichts eingetragen ist. */
    fun erinnernNoetig(datum: LocalDate, daten: KontoDaten): Boolean =
        erinnernNoetig(datum, daten, sollRechner(daten), Tageszuordnung.jeTag(daten.buchungen).keys)

    private fun erinnernNoetig(datum: LocalDate, daten: KontoDaten, soll: SollRechner, gebuchteTage: Set<LocalDate>): Boolean =
        !datum.isBefore(daten.einstellungen.stichtag) &&
            soll.soll(datum).arbeitstag &&
            datum !in gebuchteTage &&
            daten.abwesenheiten.none { it.datum == datum }

    /**
     * Übliches Arbeitsende am [wochentag]: Median der Enden der letzten Arbeitsbuchung an den
     * letzten [ANZAHL_TAGE] gleichen Wochentagen vor [vor]. `null` bei weniger als [MINDEST_TAGE].
     * Endet ein Tag erst nach Mitternacht, zählt er mit seiner Länge über 24 Uhr hinaus.
     */
    fun ueblichesEnde(wochentag: DayOfWeek, buchungen: List<Zeitbuchung>, vor: LocalDate): Duration? {
        val enden = buchungen
            .filter { it.typ == BuchungsTyp.ARBEIT && !it.offen }
            .let { Tageszuordnung.jeTag(it) }
            .entries
            .filter { (datum, _) -> datum.dayOfWeek == wochentag && datum.isBefore(vor) }
            .sortedByDescending { it.key }
            .take(ANZAHL_TAGE)
            .map { (datum, tag) -> tag.maxOf { Duration.between(datum.atStartOfDay(it.zeitzone), it.endeZoned!!) } }
            .sorted()
        if (enden.size < MINDEST_TAGE) return null
        val mitte = enden.size / 2
        return if (enden.size % 2 == 1) enden[mitte] else enden[mitte - 1].plus(enden[mitte]).dividedBy(2)
    }

    /** Uhrzeit der Erinnerung am [datum] (auf die Minute abgerundet, höchstens [SPAETESTENS]). */
    fun uhrzeit(datum: LocalDate, buchungen: List<Zeitbuchung>): LocalTime {
        val ende = ueblichesEnde(datum.dayOfWeek, buchungen, datum)
            ?: Duration.ofMinutes(ERSATZ_ENDE.hour * 60L + ERSATZ_ENDE.minute)
        val minuten = ende.plus(VERSATZ).toMinutes()
        val grenze = SPAETESTENS.hour * 60L + SPAETESTENS.minute
        val m = minOf(minuten, grenze).toInt()
        return LocalTime.of(m / 60, m % 60)
    }

    /**
     * Nächster Zeitpunkt nach [jetzt], an dem erinnert werden müsste – nach heutigem Stand. Tage mit
     * bereits eingetragenem Urlaub o. Ä. werden übersprungen. `null`, wenn in den nächsten
     * [SUCHE_TAGE] Tagen keiner ansteht (etwa ohne Arbeitszeitmodell).
     */
    fun naechsterZeitpunkt(jetzt: ZonedDateTime, daten: KontoDaten): ZonedDateTime? {
        val soll = sollRechner(daten)
        val heute = jetzt.toLocalDate()
        val gebuchteTage = Tageszuordnung.jeTag(daten.buchungen).keys
        for (i in 0..SUCHE_TAGE) {
            val datum = heute.plusDays(i)
            if (!erinnernNoetig(datum, daten, soll, gebuchteTage)) continue
            val zeitpunkt = ZonedDateTime.of(datum, uhrzeit(datum, daten.buchungen), jetzt.zone)
            if (zeitpunkt.isAfter(jetzt)) return zeitpunkt
        }
        return null
    }

    private fun sollRechner(daten: KontoDaten) = SollRechner(daten.einstellungen, daten.modelle)
}
