package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.export.Auswertung
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.GLEITTAG
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.KRANK
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.URLAUB
import de.dsadm.zeitkonto.domain.model.Umfang.GANZ
import de.dsadm.zeitkonto.domain.model.Umfang.HALB
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.YearMonth

/**
 * Zwei Abwesenheiten an einem Tag, von denen die mit Vorrang nur halb ist: Die andere deckt die zweite Hälfte ab
 * (vom Nutzer bestätigt 02.12.2026: halber Urlaub + halbe Krankmeldung = 0,5 Urlaubstage, Saldo 0).
 */
class HalbeAbwesenheitenTest {
    private val montag = d("2026-03-02")

    private fun konto(vararg abw: Abwesenheit) =
        Zeitkonto(KontoDaten(TestDaten.einstellungen(d("2026-01-01")), listOf(TestDaten.modell(d("2020-01-01"))), emptyList(), abw.toList()))

    @Test
    fun `Halber Urlaub und halbe Krankmeldung - 0,5 Urlaubstage, Saldo 0`() {
        val t = konto(abwesenheit(montag, URLAUB, HALB), abwesenheit(montag, KRANK, HALB)).tag(montag)
        assertEquals(Duration.ZERO, t.saldo)
        assertEquals(h(8), t.gutschrift)
        assertEquals(0.5, t.urlaubstage)
        assertEquals(1.0, t.abwesenheitTage)
        assertEquals(KRANK, t.abwesenheit?.typ) // Vorrang bleibt für die Anzeige
        assertEquals(mapOf(KRANK to 0.5, URLAUB to 0.5), t.tageJeTyp)
        assertTrue(t.verdraengteAbwesenheiten.isEmpty())
    }

    @Test
    fun `Halb krank waehrend eines ganzen Urlaubstags - nur die gesunde Haelfte ist Urlaub`() {
        val t = konto(abwesenheit(montag, URLAUB, GANZ), abwesenheit(montag, KRANK, HALB)).tag(montag)
        assertEquals(Duration.ZERO, t.saldo)
        assertEquals(0.5, t.urlaubstage)
        assertEquals(mapOf(KRANK to 0.5, URLAUB to 0.5), t.tageJeTyp)
    }

    @Test
    fun `Ganz krank verdraengt einen halben Urlaub weiterhin`() {
        val t = konto(abwesenheit(montag, URLAUB, HALB), abwesenheit(montag, KRANK, GANZ)).tag(montag)
        assertEquals(0.0, t.urlaubstage)
        assertEquals(mapOf(KRANK to 1.0), t.tageJeTyp)
        assertEquals(listOf(URLAUB), t.verdraengteAbwesenheiten.map { it.typ })
    }

    @Test
    fun `Halber Gleittag und halber Urlaub - Gleittag zaehlt die freie Haelfte`() {
        val k = konto(abwesenheit(montag, GLEITTAG, HALB), abwesenheit(montag, URLAUB, HALB))
        val t = k.tag(montag)
        assertEquals(h(-4), t.saldo) // Urlaub erfüllt 4 h, der Gleittag-Anteil geht vom Saldo ab
        assertEquals(0.5, t.urlaubstage)
        val planung = k.geplanteGleittage(d("2026-03-01"))
        assertEquals(0.5, planung.tage)
        assertEquals(h(4), planung.abzug)
    }

    @Test
    fun `Halber Sondertag 24-12 bleibt die kleinste Einheit - nur der Vorrang zaehlt`() {
        val hl = d("2026-12-24")
        val t = konto(abwesenheit(hl, URLAUB, HALB), abwesenheit(hl, KRANK, HALB)).tag(hl)
        assertEquals(0.0, t.urlaubstage)
        assertEquals(mapOf(KRANK to 0.5), t.tageJeTyp)
    }

    @Test
    fun `Urlaubskonto, Jahresuebersicht und Monatsabschluss zaehlen beide Haelften`() {
        val k = konto(abwesenheit(montag, URLAUB, HALB), abwesenheit(montag, KRANK, HALB))
        assertEquals(0.5, k.urlaub(2026, d("2026-12-31")).genommen)
        val jahr = k.abwesenheitstage(2026, d("2026-12-31"))
        assertEquals(0.5, jahr[URLAUB]?.genommen)
        assertEquals(0.5, jahr[KRANK]?.genommen)
        val monat = Auswertung.monatsabschluss(k, YearMonth.of(2026, 3), d("2026-03-31").atStartOfDay(TestDaten.BERLIN).toInstant(), TestDaten.BERLIN)
        assertEquals(mapOf(KRANK to 0.5, URLAUB to 0.5), monat.abwesenheiten)
    }

    @Test
    fun `Vorschau - halber Urlaub an einem Tag mit halber Krankmeldung wird gewertet`() {
        val k = konto(abwesenheit(montag, KRANK, HALB))
        val v = k.vorschau(AbwesenheitsEntwurf(montag, montag, URLAUB, HALB))
        assertEquals(0.5, v.urlaubstage)
        assertEquals(0, v.verdraengt)
    }

    @Test
    fun `Typ-Hilfe fuer Abwesenheitstage`() {
        // Ein Tag ohne zweite Hälfte verhält sich wie bisher
        val t = konto(abwesenheit(montag, AbwesenheitsTyp.SCHULUNG, HALB)).tag(montag)
        assertEquals(mapOf(AbwesenheitsTyp.SCHULUNG to 0.5), t.tageJeTyp)
        assertEquals(0.5, t.abwesenheitTage)
    }
}
