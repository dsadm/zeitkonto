package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.BERLIN
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class TagesstandTest {
    private val montag = d("2026-11-30")
    private val modell = TestDaten.modell(d("2020-01-01"))

    private fun um(tag: LocalDate, zeit: String): Instant = tag.atTime(LocalTime.parse(zeit)).atZone(BERLIN).toInstant()

    private fun stand(buchungen: List<Zeitbuchung>, jetzt: Instant, vararg abw: de.dsadm.zeitkonto.domain.model.Abwesenheit) =
        Zeitkonto(KontoDaten(TestDaten.einstellungen(d("2026-11-01")), listOf(modell), buchungen, abw.toList()))
            .heute(jetzt, BERLIN)

    @Test
    fun `laufende Arbeit von heute`() {
        val s = stand(listOf(buchung(montag, "08:00", null)), um(montag, "10:00"))
        assertEquals(montag, s.datum)
        assertEquals(StempelStatus.ARBEITET, s.status)
        assertEquals(um(montag, "08:00"), s.seit)
        assertEquals(h(2), s.tag.ist)
        // 8 h netto + 30 min Pausenregel ab 6 h
        assertEquals(LocalTime.of(16, 30), s.gehenUm?.toLocalTime())
        assertTrue(s.stempelnMoeglich)
        assertTrue(s.laeuftNoch)
    }

    @Test
    fun `laufende Pause zeigt ihren Beginn`() {
        val s = stand(listOf(buchung(montag, "08:00", null), buchung(montag, "12:00", null, BuchungsTyp.PAUSE)), um(montag, "12:10"))
        assertEquals(StempelStatus.IN_PAUSE, s.status)
        assertEquals(um(montag, "12:00"), s.seit)
        assertNull(s.gehenUm)
    }

    @Test
    fun `vergessene Buchung von gestern macht heute nicht zum Arbeitstag`() {
        val gestern = montag.minusDays(3) // Freitag
        val s = stand(listOf(buchung(gestern, "08:00", null)), um(montag, "07:30"))
        assertEquals(StempelStatus.NICHT_ANWESEND, s.status)
        assertNull(s.seit)
        assertNull(s.gehenUm)
        assertEquals(listOf(gestern), s.vergesseneTage)
        assertTrue(s.vergessen)
        assertFalse(s.stempelnMoeglich)
        assertTrue(s.buchungen.isEmpty())
        // Noch nichts gestempelt: der Tag gilt als offen, nicht als Minus
        assertTrue(s.laeuftNoch)
    }

    @Test
    fun `nach dem Gehen laeuft der Tag nicht mehr`() {
        val s = stand(listOf(buchung(montag, "08:00", "12:00")), um(montag, "13:00"))
        assertEquals(StempelStatus.NICHT_ANWESEND, s.status)
        assertFalse(s.laeuftNoch)
        assertEquals(1, s.buchungen.size)
    }

    @Test
    fun `halbe Abwesenheit verkuerzt das Rest-Soll fuer das Gehen`() {
        val s = stand(
            listOf(buchung(montag, "08:00", null)),
            um(montag, "09:00"),
            abwesenheit(montag, AbwesenheitsTyp.URLAUB, Umfang.HALB),
        )
        // 4 h Gutschrift, noch 4 h arbeiten, keine Pausenpflicht unter 6 h
        assertEquals(LocalTime.of(12, 0), s.gehenUm?.toLocalTime())
    }

    @Test
    fun `heutige Buchungen sortiert, andere Tage ausgeblendet`() {
        val spaet = buchung(montag, "13:00", "15:00")
        val frueh = buchung(montag, "08:00", "12:00")
        val s = stand(listOf(spaet, buchung(montag.minusDays(1), "10:00", "11:00"), frueh), um(montag, "16:00"))
        assertEquals(listOf(frueh, spaet), s.buchungen)
    }

    @Test
    fun `vorgeschlagenes Ende einer vergessenen Buchung nutzt das Soll ihres Tages`() {
        val freitag = montag.minusDays(3)
        val offen = buchung(freitag, "08:00", null)
        val konto = Zeitkonto(KontoDaten(TestDaten.einstellungen(d("2026-11-01")), listOf(modell), listOf(offen)))
        assertEquals(um(freitag, "16:30"), konto.vorgeschlagenesEnde(offen))
    }
}
