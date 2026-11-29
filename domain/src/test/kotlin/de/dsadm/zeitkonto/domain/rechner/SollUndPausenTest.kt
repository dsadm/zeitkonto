package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneId

class SollRechnerTest {
    private val einst = TestDaten.einstellungen()
    private val rechner = SollRechner(einst, listOf(TestDaten.modell(d("2020-01-01"))))

    @Test
    fun `Regulaerer Werktag und Wochenende`() {
        assertEquals(h(8), rechner.soll(d("2026-11-25")).soll) // Mittwoch
        assertEquals(Duration.ZERO, rechner.soll(d("2026-11-28")).soll) // Samstag
        assertEquals(Duration.ZERO, rechner.soll(d("2026-11-29")).soll) // Sonntag
    }

    @Test
    fun `Feiertag an Werktag und am Wochenende`() {
        val fronleichnam = rechner.soll(d("2026-06-04")) // Donnerstag
        assertEquals(Duration.ZERO, fronleichnam.soll)
        assertTrue(fronleichnam.feiertag != null)
        assertTrue(fronleichnam.regulaererArbeitstag)
        val tagDerArbeit2027 = rechner.soll(d("2027-05-01")) // Samstag
        assertEquals(Duration.ZERO, tagDerArbeit2027.soll)
        assertFalse(tagDerArbeit2027.regulaererArbeitstag)
    }

    @Test
    fun `24 und 31 Dezember als halber Tag`() {
        val heiligabend = rechner.soll(d("2026-12-24")) // Donnerstag
        assertEquals(h(4), heiligabend.soll)
        assertTrue(heiligabend.halberTag)
        assertEquals(h(4), rechner.soll(d("2026-12-31")).soll)
    }

    @Test
    fun `24 und 31 Dezember am Wochenende ergeben Soll 0`() {
        assertEquals(Duration.ZERO, rechner.soll(d("2022-12-24")).soll) // Samstag
        assertFalse(rechner.soll(d("2022-12-24")).halberTag)
        assertEquals(Duration.ZERO, rechner.soll(d("2023-12-24")).soll) // Sonntag
        assertEquals(Duration.ZERO, rechner.soll(d("2022-12-31")).soll) // Samstag
        assertEquals(Duration.ZERO, rechner.soll(d("2023-12-31")).soll) // Sonntag
    }

    @Test
    fun `Sondertagregel ganzer Tag und frei`() {
        val modelle = listOf(TestDaten.modell(d("2020-01-01")))
        val ganz = SollRechner(einst.copy(sondertagregel = Sondertagregel.GANZER_TAG), modelle)
        val frei = SollRechner(einst.copy(sondertagregel = Sondertagregel.FREI), modelle)
        assertEquals(h(8), ganz.soll(d("2026-12-24")).soll)
        assertEquals(Duration.ZERO, frei.soll(d("2026-12-31")).soll)
    }

    @Test
    fun `Aenderung des Arbeitszeitmodells mitten im Jahr`() {
        val modelle = listOf(
            TestDaten.modell(d("2026-01-01"), 40),
            TestDaten.modell(d("2026-07-01"), 30, setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY)),
        )
        val r = SollRechner(einst, modelle)
        assertEquals(h(8), r.soll(d("2026-06-30")).soll) // Dienstag, altes Modell
        assertEquals(h(10), r.soll(d("2026-07-01")).soll) // Mittwoch, neues Modell
        assertEquals(Duration.ZERO, r.soll(d("2026-07-02")).soll) // Donnerstag, jetzt frei
        assertEquals(Duration.ZERO, r.soll(d("2025-12-31")).soll) // vor erstem Modell
    }

    @Test
    fun `Arbeitszeitmodell mit unterschiedlichen Tagesstunden`() {
        val m = de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell(
            "x",
            d("2026-01-01"),
            mapOf(DayOfWeek.MONDAY to h(9), DayOfWeek.TUESDAY to h(9), DayOfWeek.WEDNESDAY to h(9), DayOfWeek.THURSDAY to h(9), DayOfWeek.FRIDAY to h(4)),
        )
        assertEquals(h(40), m.wochenstunden)
        assertEquals(h(8), m.durchschnittTagessoll)
        assertEquals(h(4), SollRechner(einst, listOf(m)).soll(d("2026-11-27")).soll)
        assertEquals(h(2), SollRechner(einst, listOf(m)).soll(d("2027-12-24")).soll) // Freitag, halber Tag
    }
}

class PausenRechnerTest {
    private val regel = PausenRegel()

    @ParameterizedTest(name = "brutto {0} min, gestempelt {1} min -> netto {2} min")
    @CsvSource(
        // 6-h-Grenze
        "360, 0, 360",
        "361, 0, 360",
        "370, 0, 360",
        "390, 0, 360",
        "391, 0, 361",
        "400, 0, 370",
        // 9-h-Grenze (Netto zählt: 9:30 brutto – 30 = 9:00, kein weiterer Abzug)
        "560, 0, 530",
        "570, 0, 540",
        "571, 0, 540",
        "585, 0, 540",
        "586, 0, 541",
        "600, 0, 555",
        // Gestempelte Pausen werden aufgefüllt
        "480, 20, 450",
        "480, 30, 450",
        "480, 60, 420",
        "600, 30, 555",
        "600, 50, 550",
        "380, 10, 360",
        // kurze Tage: kein Abzug
        "240, 0, 240",
        "0, 0, 0",
    )
    fun `gleitender Pausenabzug`(brutto: Long, gestempelt: Long, netto: Long) {
        val b = Duration.ofMinutes(brutto)
        val g = Duration.ofMinutes(gestempelt)
        val auto = PausenRechner.automatischerAbzug(b, g, regel)
        assertEquals(Duration.ofMinutes(netto), b - g - auto)
    }

    @Test
    fun `Pausenautomatik abgeschaltet`() {
        assertEquals(Duration.ZERO, PausenRechner.automatischerAbzug(h(10), Duration.ZERO, PausenRegel(aktiv = false)))
    }
}

class ArbeitszeitRechnerTest {
    private val regel = PausenRegel()

    @Test
    fun `Arbeit mit gestempelter Pause`() {
        val tag = d("2026-11-25")
        val a = ArbeitszeitRechner.berechne(
            listOf(
                buchung(tag, "08:00", "17:00"),
                buchung(tag, "12:00", "12:45", BuchungsTyp.PAUSE),
            ),
            regel,
        )
        assertEquals(h(9), a.brutto)
        assertEquals(Duration.ofMinutes(45), a.pauseGestempelt)
        assertEquals(Duration.ZERO, a.pauseAutomatisch)
        assertEquals(h(8, 15), a.netto)
    }

    @Test
    fun `Pause ausserhalb der Arbeitszeit zaehlt nicht`() {
        val tag = d("2026-11-25")
        val a = ArbeitszeitRechner.berechne(
            listOf(buchung(tag, "08:00", "12:00"), buchung(tag, "12:00", "12:30", BuchungsTyp.PAUSE), buchung(tag, "12:30", "14:00")),
            regel,
        )
        assertEquals(h(5, 30), a.brutto)
        assertEquals(Duration.ZERO, a.pauseGestempelt)
        assertEquals(h(5, 30), a.netto)
    }

    @Test
    fun `Unterbrechung zwischen Arbeitsbloecken zaehlt als Pause`() {
        val tag = d("2026-11-25")
        // 45 min ausgestempelt: Mindestpause erfüllt, kein weiterer Abzug
        val lang = ArbeitszeitRechner.berechne(listOf(buchung(tag, "07:00", "11:00"), buchung(tag, "11:45", "16:00")), regel)
        assertEquals(h(8, 15), lang.brutto)
        assertEquals(Duration.ofMinutes(45), lang.unterbrechungen)
        assertEquals(Duration.ZERO, lang.pauseAutomatisch)
        assertEquals(h(8, 15), lang.netto)
        // 10 min ausgestempelt: auf 30 min aufgefüllt
        val kurz = ArbeitszeitRechner.berechne(listOf(buchung(tag, "08:00", "12:00"), buchung(tag, "12:10", "17:00")), regel)
        assertEquals(h(8, 50), kurz.brutto)
        assertEquals(Duration.ofMinutes(20), kurz.pauseAutomatisch)
        assertEquals(h(8, 30), kurz.netto)
    }

    @Test
    fun `Ueberlappende Buchungen werden nicht doppelt gezaehlt`() {
        val tag = d("2026-11-25")
        val a = ArbeitszeitRechner.berechne(listOf(buchung(tag, "08:00", "12:00"), buchung(tag, "11:00", "13:00")), regel)
        assertEquals(h(5), a.brutto)
    }

    @Test
    fun `Zeitumstellung Maerz - Tag mit 23 Stunden`() {
        // 29.03.2026: 02:00 -> 03:00
        val a = ArbeitszeitRechner.berechne(listOf(buchung(d("2026-03-29"), "00:00", "08:00")), PausenRegel(aktiv = false))
        assertEquals(h(7), a.brutto)
    }

    @Test
    fun `Zeitumstellung Oktober - Tag mit 25 Stunden`() {
        // 25.10.2026: 03:00 -> 02:00
        val a = ArbeitszeitRechner.berechne(listOf(buchung(d("2026-10-25"), "00:00", "08:00")), PausenRegel(aktiv = false))
        assertEquals(h(9), a.brutto)
    }

    @Test
    fun `Schicht ueber Mitternacht zaehlt zum Beginntag`() {
        val b = buchung(d("2026-11-25"), "22:00", "06:00")
        assertEquals(d("2026-11-25"), b.datum)
        assertEquals(h(8), ArbeitszeitRechner.berechne(listOf(b), PausenRegel(aktiv = false)).brutto)
    }

    @Test
    fun `Offene Buchung zaehlt nur live`() {
        val tag = d("2026-11-25")
        val offen = buchung(tag, "08:00", null)
        val ohneJetzt = ArbeitszeitRechner.berechne(listOf(offen), regel)
        assertTrue(ohneJetzt.offen)
        assertEquals(Duration.ZERO, ohneJetzt.brutto)
        val jetzt = tag.atTime(11, 0).atZone(TestDaten.BERLIN).toInstant()
        assertEquals(h(3), ArbeitszeitRechner.berechne(listOf(offen), regel, jetzt).brutto)
    }

    @Test
    fun `Buchung in anderer Zeitzone`() {
        val ny = ZoneId.of("America/New_York")
        val b = buchung(d("2026-11-25"), "09:00", "17:00", zone = ny)
        assertEquals(d("2026-11-25"), b.datum)
        assertEquals(h(8), ArbeitszeitRechner.berechne(listOf(b), PausenRegel(aktiv = false)).brutto)
    }
}
