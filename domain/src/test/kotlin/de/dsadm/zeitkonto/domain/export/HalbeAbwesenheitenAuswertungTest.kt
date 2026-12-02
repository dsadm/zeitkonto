package de.dsadm.zeitkonto.domain.export

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.BERLIN
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.DIENSTREISE
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.KRANK
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.SCHULUNG
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.URLAUB
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Umfang.HALB
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Steuerübersicht, Homeoffice-Nachweis, Export und Warnungen bei zwei halben Abwesenheiten an einem Tag. */
class HalbeAbwesenheitenAuswertungTest {
    private val montag = d("2026-03-02")
    private val jetzt = d("2026-03-31").atTime(23, 59).atZone(BERLIN).toInstant()

    private fun konto(abw: List<Abwesenheit>, buchungen: List<Zeitbuchung> = emptyList(), homeoffice: Boolean = false) = Zeitkonto(
        KontoDaten(
            TestDaten.einstellungen(d("2026-01-01")), listOf(TestDaten.modell(d("2020-01-01"))), buchungen, abw,
            if (homeoffice) listOf(Tagesinfo("ho", montag, true)) else emptyList(),
        ),
    )

    private fun steuerTag(k: Zeitkonto) = Auswertung.steuer(k, 2026, jetzt, BERLIN).tage.singleOrNull { it.datum == montag }

    @Test
    fun `Halber Urlaub und halbe Dienstreise - Dienstreisetag mit den 4 Stunden der Reise`() {
        val t = steuerTag(konto(listOf(abwesenheit(montag, URLAUB, HALB), abwesenheit(montag, DIENSTREISE, HALB))))
        assertEquals(Arbeitsort.DIENSTREISE, t?.ort)
        assertEquals(h(4), t?.arbeitszeit)
    }

    @Test
    fun `Dienstreise als zweite Haelfte geht vor Homeoffice`() {
        val k = konto(
            listOf(abwesenheit(montag, URLAUB, HALB), abwesenheit(montag, DIENSTREISE, HALB)),
            listOf(buchung(montag, "13:00", "17:00")),
            homeoffice = true,
        )
        assertEquals(Arbeitsort.DIENSTREISE, steuerTag(k)?.ort)
        assertTrue(Auswertung.homeofficeTage(k, 2026, jetzt, BERLIN).isEmpty())
    }

    @Test
    fun `Homeoffice mit halbem Urlaub und halber Schulung ist ein Homeoffice-Tag`() {
        val k = konto(listOf(abwesenheit(montag, URLAUB, HALB), abwesenheit(montag, SCHULUNG, HALB)), homeoffice = true)
        assertEquals(Arbeitsort.HOMEOFFICE, steuerTag(k)?.ort)
        val ho = Auswertung.homeofficeTage(k, 2026, jetzt, BERLIN).single()
        assertEquals(h(4), ho.arbeitszeit)
    }

    @Test
    fun `Tagesauswertung nennt beide Haelften samt Notizen`() {
        val krank = abwesenheit(montag, KRANK, HALB).copy(notiz = "Arzt")
        val urlaub = abwesenheit(montag, URLAUB, HALB).copy(notiz = "Umzug")
        val k = konto(listOf(krank, urlaub))
        val a = Auswertung.tage(k, k.zeitraum(montag, montag, jetzt, BERLIN)).single()
        assertEquals(KRANK, a.abwesenheit)
        assertEquals(URLAUB, a.zweiteAbwesenheit)
        assertEquals(listOf(KRANK, URLAUB), a.abwesenheiten)
        assertEquals(listOf("Arzt", "Umzug"), a.notizen)
    }

    @Test
    fun `Hoechstarbeitszeit-Warnung zaehlt auch die Stunden einer Dienstreise als zweite Haelfte`() {
        val k = konto(listOf(abwesenheit(montag, URLAUB, HALB), abwesenheit(montag, DIENSTREISE, HALB, stunden = h(11))))
        assertTrue(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in k.tag(montag).warnungen)
    }
}
