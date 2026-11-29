package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

class ErinnerungTest {
    private val zone = TestDaten.BERLIN
    private fun zdt(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)

    @Test
    fun `Erinnerung heute, wenn Uhrzeit noch bevorsteht`() {
        assertEquals(zdt("2026-11-25T20:00"), Erinnerung.naechsterZeitpunkt(zdt("2026-11-25T08:00"), LocalTime.of(20, 0)))
    }

    @Test
    fun `Erinnerung morgen, wenn Uhrzeit erreicht oder vorbei`() {
        assertEquals(zdt("2026-11-26T20:00"), Erinnerung.naechsterZeitpunkt(zdt("2026-11-25T20:00"), LocalTime.of(20, 0)))
        assertEquals(zdt("2026-11-26T20:00"), Erinnerung.naechsterZeitpunkt(zdt("2026-11-25T21:30"), LocalTime.of(20, 0)))
    }

    @Test
    fun `Zeitumstellung - Abstand ist 23 bzw 25 Stunden`() {
        val vorMaerz = Erinnerung.naechsterZeitpunkt(zdt("2026-03-28T20:00"), LocalTime.of(20, 0))
        assertEquals(Duration.ofHours(23), Duration.between(zdt("2026-03-28T20:00"), vorMaerz))
        val vorOktober = Erinnerung.naechsterZeitpunkt(zdt("2026-10-24T20:00"), LocalTime.of(20, 0))
        assertEquals(Duration.ofHours(25), Duration.between(zdt("2026-10-24T20:00"), vorOktober))
    }

    @Test
    fun `Erinnern nur bei offener Arbeitsbuchung`() {
        val tag = d("2026-11-25")
        assertTrue(Erinnerung.erinnernNoetig(listOf(buchung(tag, "08:00", null))))
        assertFalse(Erinnerung.erinnernNoetig(listOf(buchung(tag, "12:00", null, BuchungsTyp.PAUSE))))
        assertFalse(Erinnerung.erinnernNoetig(emptyList()))
    }

    @Test
    fun `Vorgeschlagenes Ende erreicht Tagessoll inklusive Pause`() {
        val tag = d("2026-11-25")
        val offen = buchung(tag, "08:00", null)
        val ende = Erinnerung.vorgeschlagenesEnde(offen, listOf(offen), h(8), PausenRegel())
        assertEquals(LocalTime.of(16, 30), ende.atZone(zone).toLocalTime())
    }

    @Test
    fun `Vorgeschlagenes Ende beruecksichtigt abgeschlossene Buchungen und gestempelte Pause`() {
        val tag = d("2026-11-25")
        val vormittag = buchung(tag, "07:00", "11:00")
        val offen = buchung(tag, "11:45", null)
        val ende = Erinnerung.vorgeschlagenesEnde(offen, listOf(vormittag, offen), h(8), PausenRegel())
        // 4 h erledigt; 45 min Unterbrechung gelten als Pause -> weitere 4 h ab 11:45
        assertEquals(LocalTime.of(15, 45), ende.atZone(zone).toLocalTime())
    }

    @Test
    fun `Vorgeschlagenes Ende fuellt gestempelte Pause auf und beendet offene Pause mit`() {
        val tag = d("2026-11-25")
        val offen = buchung(tag, "08:00", null)
        val pause = buchung(tag, "12:00", "12:15", BuchungsTyp.PAUSE)
        val offenePause = buchung(tag, "14:00", null, BuchungsTyp.PAUSE)
        val ende = Erinnerung.vorgeschlagenesEnde(offen, listOf(offen, pause, offenePause), h(8), PausenRegel())
        assertEquals(LocalTime.of(16, 30), ende.atZone(zone).toLocalTime())
    }

    @Test
    fun `Ohne Soll greift die Standarddauer`() {
        val samstag = d("2026-11-28")
        val offen = buchung(samstag, "10:00", null)
        val ende = Erinnerung.vorgeschlagenesEnde(offen, listOf(offen), Duration.ZERO, PausenRegel())
        assertEquals(LocalTime.of(18, 0), ende.atZone(zone).toLocalTime())
    }
}
