package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration

/** Nachtschicht: Pausen nach Mitternacht gehören zur Schicht (Issue #26). */
class TageszuordnungTest {
    private val einst = TestDaten.einstellungen(d("2026-01-01"))
    private val modell = TestDaten.modell(d("2020-01-01"))

    private fun konto(buchungen: List<Zeitbuchung>, regel: PausenRegel = einst.pausenRegel) =
        Zeitkonto(KontoDaten(einst.copy(pausenRegel = regel), listOf(modell), buchungen))

    @Test
    fun `Pause nach Mitternacht zaehlt zum Schichttag`() {
        // Mi 25.11. 22:00 – Do 26.11. 06:00, Pause Do 01:00–02:00
        val schicht = buchung(d("2026-11-25"), "22:00", "06:00")
        val pause = buchung(d("2026-11-26"), "01:00", "02:00", BuchungsTyp.PAUSE)
        val k = konto(listOf(schicht, pause))

        assertEquals(h(7), k.tag(d("2026-11-25")).ist)
        assertEquals(h(1), k.tag(d("2026-11-25")).arbeitszeit.pauseGestempelt)
        assertEquals(Duration.ZERO, k.tag(d("2026-11-26")).ist)
        assertTrue(k.buchungen(d("2026-11-26")).isEmpty())
        assertEquals(listOf(schicht, pause), k.buchungen(d("2026-11-25")))
    }

    @Test
    fun `Ohne Pausenautomatik wird die ganze Pause abgezogen`() {
        val schicht = buchung(d("2026-11-25"), "22:00", "06:00")
        val pause = buchung(d("2026-11-26"), "01:00", "01:30", BuchungsTyp.PAUSE)
        assertEquals(h(7, 30), konto(listOf(schicht, pause), PausenRegel(aktiv = false)).tag(d("2026-11-25")).ist)
    }

    @Test
    fun `Pause genau um Mitternacht`() {
        val schicht = buchung(d("2026-11-25"), "22:00", "06:00")
        val pause = buchung(d("2026-11-26"), "00:00", "01:00", BuchungsTyp.PAUSE)
        val k = konto(listOf(schicht, pause))
        assertEquals(h(7), k.tag(d("2026-11-25")).ist)
        assertEquals(d("2026-11-25"), Tageszuordnung.tag(pause, listOf(schicht, pause)))
    }

    @Test
    fun `Zwei Nachtschichten hintereinander - jede Pause in ihrer Schicht`() {
        val s1 = buchung(d("2026-11-24"), "22:00", "06:00")
        val p1 = buchung(d("2026-11-25"), "02:00", "03:00", BuchungsTyp.PAUSE)
        val s2 = buchung(d("2026-11-25"), "22:00", "06:00")
        val p2 = buchung(d("2026-11-25"), "23:00", "23:30", BuchungsTyp.PAUSE) // vor Mitternacht
        val p3 = buchung(d("2026-11-26"), "03:00", "03:30", BuchungsTyp.PAUSE)
        val k = konto(listOf(s1, p1, s2, p2, p3))

        assertEquals(h(7), k.tag(d("2026-11-24")).ist)
        assertEquals(h(7), k.tag(d("2026-11-25")).ist)
        assertEquals(setOf(s2, p2, p3), k.buchungen(d("2026-11-25")).toSet())
        assertTrue(k.buchungen(d("2026-11-26")).isEmpty())
    }

    @Test
    fun `Pause ohne Schicht bleibt am Beginntag`() {
        val frueh = buchung(d("2026-11-26"), "00:30", "08:30") // Schicht beginnt nach Mitternacht
        val pause = buchung(d("2026-11-26"), "04:00", "04:30", BuchungsTyp.PAUSE)
        val vortag = buchung(d("2026-11-25"), "08:00", "16:00") // endet vor Mitternacht
        val k = konto(listOf(vortag, frueh, pause))
        assertEquals(setOf(frueh, pause), k.buchungen(d("2026-11-26")).toSet())
        assertEquals(h(7, 30), k.tag(d("2026-11-26")).ist)
    }

    @Test
    fun `Pause nach dem Schichtende bleibt am Beginntag`() {
        val schicht = buchung(d("2026-11-25"), "22:00", "02:00")
        val pause = buchung(d("2026-11-26"), "02:00", "02:30", BuchungsTyp.PAUSE)
        assertEquals(d("2026-11-26"), Tageszuordnung.tag(pause, listOf(schicht, pause)))
    }
}
