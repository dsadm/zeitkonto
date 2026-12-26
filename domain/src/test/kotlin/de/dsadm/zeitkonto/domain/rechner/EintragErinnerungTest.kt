package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

class EintragErinnerungTest {
    private val zone = TestDaten.BERLIN
    private fun zdt(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)
    private val start = d("2026-01-01")

    private fun daten(
        buchungen: List<Zeitbuchung> = emptyList(),
        abwesenheiten: List<de.dsadm.zeitkonto.domain.model.Abwesenheit> = emptyList(),
        stichtag: LocalDate = start,
    ) = KontoDaten(TestDaten.einstellungen(stichtag), listOf(TestDaten.modell(start)), buchungen, abwesenheiten)

    /** Montage im November 2026: 2., 9., 16., 23., 30. */
    private fun montag(n: Int) = d("2026-11-02").plusWeeks(n.toLong())

    @Test
    fun `erinnern an Arbeitstag ohne Eintrag`() {
        assertTrue(EintragErinnerung.erinnernNoetig(d("2026-11-25"), daten()))
    }

    @Test
    fun `nicht erinnern an Wochenende, Feiertag und vor dem Stichtag`() {
        assertFalse(EintragErinnerung.erinnernNoetig(d("2026-11-28"), daten())) // Samstag
        assertFalse(EintragErinnerung.erinnernNoetig(d("2026-12-25"), daten())) // 1. Weihnachtstag
        assertFalse(EintragErinnerung.erinnernNoetig(d("2026-11-25"), daten(stichtag = d("2026-11-26"))))
    }

    @Test
    fun `nicht erinnern, wenn Buchung oder auch halbe Abwesenheit eingetragen`() {
        val tag = d("2026-11-25")
        assertFalse(EintragErinnerung.erinnernNoetig(tag, daten(buchungen = listOf(buchung(tag, "08:00", null)))))
        assertFalse(EintragErinnerung.erinnernNoetig(tag, daten(buchungen = listOf(buchung(tag, "12:00", "12:30", BuchungsTyp.PAUSE)))))
        assertFalse(
            EintragErinnerung.erinnernNoetig(tag, daten(abwesenheiten = listOf(abwesenheit(tag, AbwesenheitsTyp.URLAUB, Umfang.HALB)))),
        )
    }

    @Test
    fun `Ersatzuhrzeit 19 Uhr bei weniger als drei Tagen Verlauf`() {
        val b = listOf(buchung(montag(0), "08:00", "16:00"), buchung(montag(1), "08:00", "16:00"))
        assertNull(EintragErinnerung.ueblichesEnde(DayOfWeek.MONDAY, b, montag(4)))
        assertEquals(LocalTime.of(19, 0), EintragErinnerung.uhrzeit(montag(4), b))
    }

    @Test
    fun `Median des letzten Endes je Tag plus zwei Stunden`() {
        val b = listOf(
            buchung(montag(0), "08:00", "12:00"), buchung(montag(0), "12:30", "16:30"), // Ende 16:30
            buchung(montag(1), "08:00", "15:00"),
            buchung(montag(2), "08:00", "17:00"),
            buchung(d("2026-11-17"), "08:00", "22:00"), // Dienstag zählt nicht
        )
        assertEquals(Duration.ofHours(16).plusMinutes(30), EintragErinnerung.ueblichesEnde(DayOfWeek.MONDAY, b, montag(4)))
        assertEquals(LocalTime.of(18, 30), EintragErinnerung.uhrzeit(montag(4), b))
    }

    @Test
    fun `gerade Anzahl - Mittel der beiden mittleren Werte`() {
        val b = listOf(
            buchung(montag(0), "08:00", "15:00"),
            buchung(montag(1), "08:00", "16:00"),
            buchung(montag(2), "08:00", "16:30"),
            buchung(montag(3), "08:00", "18:00"),
        )
        assertEquals(LocalTime.of(18, 15), EintragErinnerung.uhrzeit(montag(4), b))
    }

    @Test
    fun `nur die letzten acht gleichen Wochentage, offene Buchungen und Pausen zaehlen nicht`() {
        val alt = (0 until 5).map { buchung(d("2026-08-03").plusWeeks(it.toLong()), "08:00", "23:00") }
        val neu = (0 until 8).map { buchung(d("2026-09-14").plusWeeks(it.toLong()), "08:00", "15:00") }
        val stoer = listOf(
            buchung(d("2026-11-09"), "16:00", null),
            buchung(d("2026-11-09"), "15:00", "21:00", BuchungsTyp.PAUSE),
        )
        assertEquals(LocalTime.of(17, 0), EintragErinnerung.uhrzeit(d("2026-11-16"), alt + neu + stoer))
    }

    @Test
    fun `spaetestens 23 Uhr 30, auch wenn ueber Mitternacht gearbeitet wurde`() {
        val b = (0 until 3).map { buchung(montag(it), "14:00", "01:00") }
        assertEquals(Duration.ofHours(25), EintragErinnerung.ueblichesEnde(DayOfWeek.MONDAY, b, montag(4)))
        assertEquals(LocalTime.of(23, 30), EintragErinnerung.uhrzeit(montag(4), b))
    }

    @Test
    fun `naechster Zeitpunkt heute, wenn noch bevorstehend und nichts eingetragen`() {
        assertEquals(zdt("2026-11-25T19:00"), EintragErinnerung.naechsterZeitpunkt(zdt("2026-11-25T08:00"), daten()))
    }

    @Test
    fun `naechster Zeitpunkt ueberspringt erledigte Tage, Wochenende und eingetragenen Urlaub`() {
        val fr = d("2026-11-27")
        val montag = d("2026-11-30")
        val d = daten(
            buchungen = listOf(buchung(fr, "08:00", "16:00")),
            abwesenheiten = listOf(abwesenheit(montag, AbwesenheitsTyp.URLAUB)),
        )
        assertEquals(zdt("2026-12-01T19:00"), EintragErinnerung.naechsterZeitpunkt(zdt("2026-11-27T10:00"), d))
    }

    @Test
    fun `naechster Zeitpunkt morgen, wenn heutige Uhrzeit vorbei`() {
        assertEquals(zdt("2026-11-26T19:00"), EintragErinnerung.naechsterZeitpunkt(zdt("2026-11-25T19:00"), daten()))
    }

    @Test
    fun `kein Zeitpunkt ohne Soll`() {
        val ohneModell = KontoDaten(TestDaten.einstellungen(start), emptyList())
        assertNull(EintragErinnerung.naechsterZeitpunkt(zdt("2026-11-25T08:00"), ohneModell))
    }

    @Test
    fun `Zweiter Block nach Mitternacht zaehlt nicht als Eintrag des Folgetags`() {
        val b = listOf(buchung(d("2026-11-25"), "18:00", "01:00"), buchung(d("2026-11-26"), "01:30", "03:00"))
        assertTrue(EintragErinnerung.erinnernNoetig(d("2026-11-26"), daten(buchungen = b)))
        assertFalse(EintragErinnerung.erinnernNoetig(d("2026-11-25"), daten(buchungen = b)))
        // Für das übliche Ende zählt die Schicht bis 27 Uhr zum Mittwoch
        val wochen = (0L..2L).flatMap { w ->
            listOf(
                buchung(d("2026-11-04").plusWeeks(w), "18:00", "01:00"),
                buchung(d("2026-11-05").plusWeeks(w), "01:30", "03:00"),
            )
        }
        assertEquals(Duration.ofHours(27), EintragErinnerung.ueblichesEnde(DayOfWeek.WEDNESDAY, wochen, d("2026-12-02")))
        assertNull(EintragErinnerung.ueblichesEnde(DayOfWeek.THURSDAY, wochen, d("2026-12-02")))
    }
}
