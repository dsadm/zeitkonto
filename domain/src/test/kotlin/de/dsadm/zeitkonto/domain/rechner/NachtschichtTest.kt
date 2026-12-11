package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Gestempelte Schicht über Mitternacht: läuft weiter, bis sie endet oder die Grenze erreicht. */
class NachtschichtTest {
    private val zone = TestDaten.BERLIN
    private val mittwoch = d("2026-11-25")
    private val donnerstag = d("2026-11-26")

    private fun konto(vararg b: Zeitbuchung) =
        Zeitkonto(KontoDaten(TestDaten.einstellungen(d("2026-11-01")), listOf(TestDaten.modell(d("2020-01-01"))), b.toList()))

    private fun um(tag: LocalDate, zeit: String): Instant = tag.atTime(LocalTime.parse(zeit)).atZone(zone).toInstant()

    @Test
    fun `Nach Mitternacht laeuft die Schicht weiter`() {
        val schicht = buchung(mittwoch, "22:00", null)
        val stand = konto(schicht).heute(um(donnerstag, "02:00"), zone)
        assertEquals(mittwoch, stand.datum)
        assertEquals(StempelStatus.ARBEITET, stand.status)
        assertEquals(schicht.beginn, stand.seit)
        assertFalse(stand.vergessen)
        assertTrue(stand.stempelnMoeglich)
        assertEquals(h(4), stand.tag.arbeitszeit.brutto)
    }

    @Test
    fun `Gestempelte Pause nach Mitternacht gehoert zur laufenden Schicht`() {
        val schicht = buchung(mittwoch, "22:00", null)
        val pause = buchung(donnerstag, "01:00", null, BuchungsTyp.PAUSE)
        val k = konto(schicht, pause)
        assertEquals(setOf(schicht, pause), k.buchungen(mittwoch).toSet())
        val stand = k.heute(um(donnerstag, "01:10"), zone)
        assertEquals(mittwoch, stand.datum)
        assertEquals(StempelStatus.IN_PAUSE, stand.status)
    }

    @Test
    fun `Abgeschlossene Schicht zaehlt ganz zum Tag des Kommens`() {
        val k = konto(buchung(mittwoch, "22:00", "06:00"), buchung(donnerstag, "01:00", "01:30", BuchungsTyp.PAUSE))
        assertEquals(h(7, 30), k.tag(mittwoch).ist)
        assertTrue(k.buchungen(donnerstag).isEmpty())
        // Nach dem Gehen ist wieder der Kalendertag dran
        assertEquals(donnerstag, k.heute(um(donnerstag, "06:30"), zone).datum)
    }

    @Test
    fun `Saldo springt um Mitternacht nicht`() {
        val k = konto(buchung(mittwoch, "22:00", null))
        val vorher = k.saldoJetzt(um(mittwoch, "23:59"), zone).saldo
        val nachher = k.saldoJetzt(um(donnerstag, "00:01"), zone).saldo
        // Zwei Minuten mehr Arbeit, aber am Donnerstag kommt dessen Soll hinzu
        val sollDonnerstag = k.tag(donnerstag).soll.soll
        assertEquals(Duration.ofMinutes(2).minus(sollDonnerstag), nachher.minus(vorher))
        // Ebenso im Zeitraum (Kalender, Wochen)
        val zeitraum = k.zeitraum(mittwoch, donnerstag, um(donnerstag, "02:00"), zone)
        assertEquals(h(4), zeitraum.tage.first { it.datum == mittwoch }.arbeitszeit.brutto)
    }

    @Test
    fun `Ueber der Grenze gilt die Schicht als vergessen`() {
        val schicht = buchung(mittwoch, "22:00", null)
        val k = konto(schicht)
        val stand = k.heute(um(donnerstag, "10:00"), zone)
        assertTrue(stand.vergessen)
        assertFalse(stand.stempelnMoeglich)
        assertEquals(donnerstag, stand.datum)
        assertEquals(StempelStatus.NICHT_ANWESEND, stand.status)
        assertEquals(schicht, stand.vergesseneArbeit)
        assertEquals(listOf(mittwoch), stand.vergesseneTage)
        // Kurz davor läuft sie noch
        assertFalse(k.heute(um(donnerstag, "09:59"), zone).vergessen)
    }

    @Test
    fun `Schicht ueber die Zeitumstellung im Oktober`() {
        // 25.10.2026: um 3 Uhr wird die Uhr auf 2 Uhr zurückgestellt
        val samstag = d("2026-10-24")
        val k = konto(buchung(samstag, "22:00", null))
        val stand = k.heute(um(d("2026-10-25"), "05:00"), zone)
        assertEquals(samstag, stand.datum)
        assertEquals(h(8), stand.tag.arbeitszeit.brutto)
        assertEquals(h(9), konto(buchung(samstag, "22:00", "06:00")).tag(samstag).arbeitszeit.brutto)
    }
}
