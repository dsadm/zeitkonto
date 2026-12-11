package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

class ErinnerungTest {
    private val zone = TestDaten.BERLIN
    private fun zdt(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)

    private val grenze = h(12)
    private fun um(text: String) = zdt(text).toInstant()

    @Test
    fun `Faellig ist die Grenze nach dem Beginn der offenen Arbeitsbuchung`() {
        val offen = buchung(d("2026-11-25"), "22:00", null)
        assertEquals(um("2026-11-26T10:00"), Erinnerung.faellig(listOf(offen), grenze))
        assertNull(Erinnerung.faellig(listOf(buchung(d("2026-11-25"), "08:00", "16:00")), grenze))
        assertNull(Erinnerung.faellig(listOf(buchung(d("2026-11-25"), "12:00", null, BuchungsTyp.PAUSE)), grenze))
    }

    @Test
    fun `Naechster Termin - faellig oder je 24 h spaeter`() {
        val faellig = um("2026-11-26T10:00")
        assertEquals(faellig, Erinnerung.naechsterZeitpunkt(faellig, um("2026-11-26T08:00")))
        assertEquals(um("2026-11-27T10:00"), Erinnerung.naechsterZeitpunkt(faellig, faellig))
        assertEquals(um("2026-11-28T10:00"), Erinnerung.naechsterZeitpunkt(faellig, um("2026-11-27T11:00")))
    }

    @Test
    fun `Erinnern erst, wenn die offene Arbeitsbuchung als vergessen gilt`() {
        val tag = d("2026-11-25")
        val offen = listOf(buchung(tag, "22:00", null))
        assertFalse(Erinnerung.erinnernNoetig(offen, um("2026-11-26T06:00"), grenze))
        assertTrue(Erinnerung.erinnernNoetig(offen, um("2026-11-26T10:00"), grenze))
        assertFalse(Erinnerung.erinnernNoetig(listOf(buchung(tag, "12:00", null, BuchungsTyp.PAUSE)), um("2026-11-27T12:00"), grenze))
        assertFalse(Erinnerung.erinnernNoetig(emptyList(), um("2026-11-27T12:00"), grenze))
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
