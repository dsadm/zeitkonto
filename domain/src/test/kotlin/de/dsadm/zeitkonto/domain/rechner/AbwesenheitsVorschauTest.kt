package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AbwesenheitsVorschauTest {
    private val modell = TestDaten.modell(d("2020-01-01"))

    private fun konto(abw: List<Abwesenheit> = emptyList()) =
        Zeitkonto(KontoDaten(TestDaten.einstellungen(d("2026-01-01")), listOf(modell), abwesenheiten = abw))

    @Test
    fun `Urlaub ueber Weihnachten zaehlt halbe Sondertage`() {
        val v = konto().vorschau(AbwesenheitsEntwurf(d("2026-12-21"), d("2026-12-31"), AbwesenheitsTyp.URLAUB))
        assertEquals(8, v.tage.size)
        assertEquals(7.0, v.urlaubstage) // 6 ganze + 24./31. je 0,5
        assertEquals(0, v.verdraengt)
    }

    @Test
    fun `Urlaub an einem Kranktag verbraucht keinen Urlaub`() {
        val k = konto(listOf(abwesenheit(d("2026-11-25"), AbwesenheitsTyp.KRANK)))
        val v = k.vorschau(AbwesenheitsEntwurf(d("2026-11-24"), d("2026-11-26"), AbwesenheitsTyp.URLAUB))
        assertEquals(3, v.tage.size) // eingetragen wird trotzdem an allen drei Tagen
        assertEquals(2.0, v.urlaubstage)
        assertEquals(1, v.verdraengt)
    }

    @Test
    fun `halber Gleittag gibt das halbe Soll frei`() {
        val v = konto().vorschau(AbwesenheitsEntwurf(d("2026-11-26"), d("2026-11-27"), AbwesenheitsTyp.GLEITTAG, Umfang.HALB))
        assertEquals(h(8), v.freiesSoll)
        assertEquals(0.0, v.urlaubstage)
    }

    @Test
    fun `beim Aendern zaehlt die ersetzte Fassung nicht`() {
        val alt = listOf("2026-11-24", "2026-11-25").map { abwesenheit(d(it), AbwesenheitsTyp.URLAUB).copy(blockId = "b") }
        val k = konto(alt)
        val entwurf = AbwesenheitsEntwurf(d("2026-11-24"), d("2026-11-26"), AbwesenheitsTyp.URLAUB)
        // Ohne Ersetzung würde der alte Urlaub die neuen Tage verdrängen
        assertEquals(1.0, k.vorschau(entwurf).urlaubstage)
        assertEquals(3.0, k.vorschau(entwurf, Ersetzung("b", istBlock = true)).urlaubstage)
    }

    @Test
    fun `Vorschau entspricht dem Ergebnis nach dem Speichern`() {
        val bestand = listOf(
            abwesenheit(d("2026-12-22"), AbwesenheitsTyp.KRANK),
            abwesenheit(d("2026-12-28"), AbwesenheitsTyp.GLEITTAG),
        )
        val entwurf = AbwesenheitsEntwurf(d("2026-12-21"), d("2026-12-31"), AbwesenheitsTyp.URLAUB, Umfang.HALB)
        val v = konto(bestand).vorschau(entwurf)
        val neu = v.tage.map { abwesenheit(it, entwurf.typ, entwurf.umfang) }
        val nachher = konto(bestand + neu)
        assertEquals(v.urlaubstage, v.tage.sumOf { nachher.tag(it).urlaubstage })
    }
}
