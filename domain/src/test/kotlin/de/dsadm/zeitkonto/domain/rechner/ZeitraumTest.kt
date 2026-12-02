package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.BERLIN
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.export.Auswertung
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class ZeitraumTest {
    private val modell = TestDaten.modell(d("2020-01-01"))
    private val stichtag = d("2026-11-04") // Mittwoch
    private val montag = d("2026-11-30")

    private fun um(tag: LocalDate, zeit: String): Instant = tag.atTime(LocalTime.parse(zeit)).atZone(BERLIN).toInstant()

    private fun konto(buchungen: List<Zeitbuchung>, infos: List<Tagesinfo> = emptyList()) =
        Zeitkonto(KontoDaten(TestDaten.einstellungen(stichtag), listOf(modell), buchungen, tagesinfos = infos))

    @Test
    fun `Zeitraum beginnt am Stichtag und endet heute`() {
        val z = konto(emptyList()).zeitraum(d("2026-11-01"), d("2026-12-31"), um(montag, "10:00"), BERLIN)
        assertEquals(stichtag, z.tage.first().datum)
        assertEquals(montag, z.bis)
        assertTrue(konto(emptyList()).zeitraum(d("2026-12-01"), d("2026-12-31"), um(montag, "10:00"), BERLIN).tage.isEmpty())
    }

    @Test
    fun `heute zaehlt live, eine vergessene Buchung frueher nicht bis jetzt`() {
        val vergessen = buchung(d("2026-11-26"), "08:00", null) // Donnerstag, nie ausgestempelt
        val laufend = buchung(montag, "08:00", null)
        val k = konto(listOf(vergessen, laufend))
        val jetzt = um(montag, "10:00")
        val z = k.zeitraum(stichtag, montag, jetzt, BERLIN)
        assertEquals(h(0), z.tage.single { it.datum == d("2026-11-26") }.ist)
        assertEquals(h(2), z.tage.single { it.datum == montag }.ist)
        assertEquals(h(2), z.ist)
        // Live-Saldo: Startsaldo 0 + Zeitraum, nicht 4 Tage Dauerarbeit
        assertEquals(z.saldo, k.saldoJetzt(jetzt, BERLIN).saldo)
        assertEquals(k.saldo(montag.minusDays(1)).saldo + z.tage.last().saldo, k.saldoJetzt(jetzt, BERLIN).saldo)
    }

    @Test
    fun `Wochen enthalten nur gewertete Tage`() {
        val k = konto(listOf(buchung(stichtag, "08:00", "16:30")))
        val wochen = k.zeitraum(stichtag, montag, um(montag, "07:00"), BERLIN).wochen()
        assertEquals(stichtag, wochen.first().tage.first().datum) // KW 45 ab Mittwoch
        assertEquals(h(24), wochen.first().soll)
        assertEquals(listOf(montag), wochen.last().tage.map { it.datum }) // KW 49 nur bis heute
    }

    @Test
    fun `Monatsabschluss, Kalendermonat und Live-Saldo stimmen ueberein`() {
        val k = konto(listOf(buchung(d("2026-11-27"), "08:00", "16:30"), buchung(montag, "07:00", null)))
        val jetzt = um(montag, "11:00")
        val monat = YearMonth.of(2026, 11)
        val abschluss = Auswertung.monatsabschluss(k, monat, jetzt, BERLIN)
        val z = k.zeitraum(monat.atDay(1), monat.atEndOfMonth(), jetzt, BERLIN)
        assertEquals(z.ist, abschluss.ist)
        assertEquals(z.soll, abschluss.soll)
        assertEquals(h(4) + h(8), abschluss.ist) // heute 4 h live
        assertEquals(k.saldoJetzt(jetzt, BERLIN).saldo, abschluss.saldoEnde)
    }

    @Test
    fun `Homeoffice-Tage nur bis heute`() {
        val infos = listOf(Tagesinfo("1", d("2026-11-27"), true), Tagesinfo("2", d("2026-12-02"), true))
        val buchungen = listOf(buchung(d("2026-11-27"), "08:00", "12:00"), buchung(d("2026-12-02"), "08:00", "12:00"))
        val tage = Auswertung.homeofficeTage(konto(buchungen, infos), 2026, um(montag, "10:00"), BERLIN)
        assertEquals(listOf(d("2026-11-27")), tage.map { it.datum })
    }

    @Test
    fun `Steuer zaehlt die laufende Arbeit von heute`() {
        val s = Auswertung.steuer(konto(listOf(buchung(montag, "08:00", null))), 2026, um(montag, "10:00"), BERLIN)
        assertEquals(montag, s.stand)
        assertEquals(montag, s.tage.last().datum)
        assertNull(s.tage.last().ende)
    }
}
