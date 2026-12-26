package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration

class TagesRechnerTest {
    private val einst = TestDaten.einstellungen()
    private val soll = SollRechner(einst, listOf(TestDaten.modell(d("2020-01-01"))))
    private val rechner = TagesRechner(einst, soll)
    private val mittwoch = d("2026-11-25")

    @Test
    fun `normaler Arbeitstag mit Ueberstunde`() {
        val t = rechner.bewerte(mittwoch, listOf(buchung(mittwoch, "08:00", "17:30")), emptyList())
        assertEquals(h(9), t.ist) // 9:30 brutto – 30 min Pause
        assertEquals(h(1), t.saldo)
        assertTrue(t.warnungen.isEmpty())
    }

    @Test
    fun `Warnung bei mehr als 10 Stunden`() {
        val genau10 = rechner.bewerte(mittwoch, listOf(buchung(mittwoch, "07:00", "17:45")), emptyList())
        assertEquals(h(10), genau10.ist)
        assertFalse(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in genau10.warnungen)
        val ueber = rechner.bewerte(mittwoch, listOf(buchung(mittwoch, "07:00", "17:46")), emptyList())
        assertTrue(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in ueber.warnungen)
    }

    @Test
    fun `ganzer und halber Urlaubstag`() {
        val ganz = rechner.bewerte(mittwoch, emptyList(), listOf(abwesenheit(mittwoch, AbwesenheitsTyp.URLAUB)))
        assertEquals(h(8), ganz.ist)
        assertEquals(Duration.ZERO, ganz.saldo)
        assertEquals(1.0, ganz.urlaubstage)

        val halb = rechner.bewerte(
            mittwoch,
            listOf(buchung(mittwoch, "08:00", "12:00")),
            listOf(abwesenheit(mittwoch, AbwesenheitsTyp.URLAUB, Umfang.HALB)),
        )
        assertEquals(h(8), halb.ist) // 4 h Gutschrift + 4 h gearbeitet
        assertEquals(0.5, halb.urlaubstage)
        assertTrue(TagesWarnung.ARBEIT_AN_ABWESENHEITSTAG in halb.warnungen)
    }

    @Test
    fun `Urlaub am halben Tag 24-12 zaehlt 0,5 Tage`() {
        val heiligabend = d("2026-12-24")
        for (umfang in Umfang.entries) {
            val t = rechner.bewerte(heiligabend, emptyList(), listOf(abwesenheit(heiligabend, AbwesenheitsTyp.URLAUB, umfang)))
            assertEquals(h(4), t.soll.soll)
            assertEquals(h(4), t.ist, "Umfang $umfang")
            assertEquals(0.5, t.urlaubstage, "Umfang $umfang")
        }
    }

    @Test
    fun `Urlaub am Feiertag oder Wochenende verbraucht nichts`() {
        val feiertag = d("2026-06-04")
        assertEquals(0.0, rechner.bewerte(feiertag, emptyList(), listOf(abwesenheit(feiertag, AbwesenheitsTyp.URLAUB))).urlaubstage)
        val samstag = d("2026-11-28")
        assertEquals(0.0, rechner.bewerte(samstag, emptyList(), listOf(abwesenheit(samstag, AbwesenheitsTyp.URLAUB))).urlaubstage)
    }

    @Test
    fun `Krank an einem Urlaubstag hat Vorrang`() {
        val t = rechner.bewerte(
            mittwoch,
            emptyList(),
            listOf(abwesenheit(mittwoch, AbwesenheitsTyp.URLAUB), abwesenheit(mittwoch, AbwesenheitsTyp.KRANK)),
        )
        assertEquals(AbwesenheitsTyp.KRANK, t.abwesenheit?.typ)
        assertEquals(0.0, t.urlaubstage)
        assertEquals(Duration.ZERO, t.saldo)
        assertEquals(listOf(AbwesenheitsTyp.URLAUB), t.verdraengteAbwesenheiten.map { it.typ })
    }

    @Test
    fun `Gleittag reduziert den Saldo`() {
        val ganz = rechner.bewerte(mittwoch, emptyList(), listOf(abwesenheit(mittwoch, AbwesenheitsTyp.GLEITTAG)))
        assertEquals(h(-8), ganz.saldo)
        val halb = rechner.bewerte(
            mittwoch,
            listOf(buchung(mittwoch, "08:00", "12:00")),
            listOf(abwesenheit(mittwoch, AbwesenheitsTyp.GLEITTAG, Umfang.HALB)),
        )
        assertEquals(h(-4), halb.saldo)
        assertEquals(0.0, halb.urlaubstage)
    }

    @Test
    fun `Krank, Kind krank und Sonderurlaub erfuellen den Tag ohne Urlaubsverbrauch`() {
        for (typ in listOf(AbwesenheitsTyp.KRANK, AbwesenheitsTyp.KIND_KRANK, AbwesenheitsTyp.SONDERURLAUB)) {
            val t = rechner.bewerte(mittwoch, emptyList(), listOf(abwesenheit(mittwoch, typ)))
            assertEquals(Duration.ZERO, t.saldo, typ.name)
            assertEquals(0.0, t.urlaubstage, typ.name)
        }
    }

    @Test
    fun `Dienstreise und Schulung zaehlen als Arbeitszeit`() {
        val standard = rechner.bewerte(mittwoch, emptyList(), listOf(abwesenheit(mittwoch, AbwesenheitsTyp.DIENSTREISE)))
        assertEquals(h(8), standard.ist)
        val erfasst = rechner.bewerte(mittwoch, emptyList(), listOf(abwesenheit(mittwoch, AbwesenheitsTyp.SCHULUNG, stunden = h(11))))
        assertEquals(h(3), erfasst.saldo)
        assertTrue(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in erfasst.warnungen)
        val halb = rechner.bewerte(mittwoch, emptyList(), listOf(abwesenheit(mittwoch, AbwesenheitsTyp.DIENSTREISE, Umfang.HALB)))
        assertEquals(h(4), halb.ist)
    }

    @Test
    fun `Arbeit am Feiertag ist komplett Ueberstunde`() {
        val feiertag = d("2026-06-04")
        val t = rechner.bewerte(feiertag, listOf(buchung(feiertag, "09:00", "13:00")), emptyList())
        assertEquals(h(4), t.saldo)
    }

    @Test
    fun `offene Buchung wird markiert und zaehlt fuer die Bilanz nicht`() {
        val t = rechner.bewerte(mittwoch, listOf(buchung(mittwoch, "08:00", null)), emptyList())
        assertTrue(TagesWarnung.OFFENE_BUCHUNG in t.warnungen)
        assertEquals(h(-8), t.saldo)
    }

    @Test
    fun `gestempelte Pause wird auf Mindestpause aufgefuellt`() {
        val t = rechner.bewerte(
            mittwoch,
            listOf(buchung(mittwoch, "08:00", "17:00"), buchung(mittwoch, "12:00", "12:15", BuchungsTyp.PAUSE)),
            emptyList(),
        )
        assertEquals(h(8, 30), t.ist) // 9 h brutto, 15 min gestempelt, aufgefüllt auf 30 min (netto ≤ 9 h)
        assertEquals(Duration.ofMinutes(15), t.arbeitszeit.pauseAutomatisch)
    }

    @Test
    fun `Vorrang der Abwesenheiten je benachbartem Paar`() {
        val reihenfolge = listOf(
            AbwesenheitsTyp.KRANK,
            AbwesenheitsTyp.KIND_KRANK,
            AbwesenheitsTyp.SONDERURLAUB,
            AbwesenheitsTyp.URLAUB,
            AbwesenheitsTyp.GLEITTAG,
            AbwesenheitsTyp.DIENSTREISE,
            AbwesenheitsTyp.SCHULUNG,
        )
        assertEquals(reihenfolge.toSet(), AbwesenheitsTyp.entries.toSet())
        for ((hoch, niedrig) in reihenfolge.zipWithNext()) {
            // Reihenfolge der Eingabe darf keine Rolle spielen
            val eintraege = listOf(abwesenheit(mittwoch, niedrig), abwesenheit(mittwoch, hoch))
            for (liste in listOf(eintraege, eintraege.reversed())) {
                val t = rechner.bewerte(mittwoch, emptyList(), liste)
                assertEquals(hoch, t.abwesenheit?.typ, "$hoch vor $niedrig")
                assertEquals(listOf(niedrig), t.verdraengteAbwesenheiten.map { it.typ }, "$hoch vor $niedrig")
                assertEquals(mapOf(hoch to 1.0), t.tageJeTyp, "$hoch vor $niedrig")
            }
        }
    }

    @Test
    fun `Gestempelte Arbeit an einem ganzen Kranktag kommt hinzu`() {
        val t = rechner.bewerte(
            mittwoch,
            listOf(buchung(mittwoch, "08:00", "10:00")),
            listOf(abwesenheit(mittwoch, AbwesenheitsTyp.KRANK)),
        )
        assertEquals(h(10), t.ist)
        assertEquals(h(2), t.saldo)
    }
}
