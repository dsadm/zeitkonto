package de.dsadm.zeitkonto.domain.feiertage

import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate

class FeiertageTest {

    @Nested
    inner class OsternTest {
        @ParameterizedTest
        @CsvSource(
            "2000-04-23", "2001-04-15", "2002-03-31", "2003-04-20", "2004-04-11", "2005-03-27",
            "2006-04-16", "2007-04-08", "2008-03-23", "2009-04-12", "2010-04-04", "2011-04-24",
            "2012-04-08", "2013-03-31", "2014-04-20", "2015-04-05", "2016-03-27", "2017-04-16",
            "2018-04-01", "2019-04-21", "2020-04-12", "2021-04-04", "2022-04-17", "2023-04-09",
            "2024-03-31", "2025-04-20", "2026-04-05", "2027-03-28", "2028-04-16", "2029-04-01",
            "2030-04-21", "2031-04-13", "2032-03-28", "2033-04-17", "2034-04-09", "2035-03-25",
            // Sonderfälle der Gauß'schen Formel (25./26. April-Regel)
            "1954-04-18", "1981-04-19", "2049-04-18", "2076-04-19",
            // frühestes und spätestes Osterdatum
            "2285-03-22", "1943-04-25", "2038-04-25",
        )
        fun `Ostersonntag bekannter Jahre`(erwartet: String) {
            val datum = d(erwartet)
            assertEquals(datum, Ostern.ostersonntag(datum.year))
        }

        /** Unabhängiger Abgleich mit dem Meeus/Jones/Butcher-Algorithmus über den gesamten Gültigkeitsbereich. */
        @Test
        fun `Abgleich mit Meeus-Algorithmus 1583 bis 4099`() {
            for (jahr in 1583..4099) {
                assertEquals(meeus(jahr), Ostern.ostersonntag(jahr), "Jahr $jahr")
            }
        }

        private fun meeus(y: Int): LocalDate {
            val a = y % 19
            val b = y / 100
            val c = y % 100
            val d = b / 4
            val e = b % 4
            val f = (b + 8) / 25
            val g = (b - f + 1) / 3
            val h = (19 * a + b - d - g + 15) % 30
            val i = c / 4
            val k = c % 4
            val l = (32 + 2 * e + 2 * i - h - k) % 7
            val m = (a + 11 * h + 22 * l) / 451
            val monat = (h + l - 7 * m + 114) / 31
            val tag = (h + l - 7 * m + 114) % 31 + 1
            return LocalDate.of(y, monat, tag)
        }
    }

    @Test
    fun `Baden-Wuerttemberg 2026 vollstaendig`() {
        val erwartet = listOf(
            "2026-01-01", "2026-01-06", "2026-04-03", "2026-04-06", "2026-05-01", "2026-05-14",
            "2026-05-25", "2026-06-04", "2026-10-03", "2026-11-01", "2026-12-25", "2026-12-26",
        ).map(::d)
        assertEquals(erwartet, FeiertagsRechner(Bundesland.BADEN_WUERTTEMBERG).feiertage(2026).map { it.datum })
    }

    @ParameterizedTest(name = "{0}: {1} Feiertage 2026")
    @CsvSource(
        "BADEN_WUERTTEMBERG, 12", "BAYERN, 13", "BERLIN, 10", "BRANDENBURG, 12",
        "BREMEN, 10", "HAMBURG, 10", "HESSEN, 10", "MECKLENBURG_VORPOMMERN, 11",
        "NIEDERSACHSEN, 10", "NORDRHEIN_WESTFALEN, 11", "RHEINLAND_PFALZ, 11", "SAARLAND, 12",
        "SACHSEN, 11", "SACHSEN_ANHALT, 11", "SCHLESWIG_HOLSTEIN, 10", "THUERINGEN, 11",
    )
    fun `Anzahl Feiertage je Bundesland 2026`(land: Bundesland, anzahl: Int) {
        assertEquals(anzahl, FeiertagsRechner(land).feiertage(2026).size)
    }

    @ParameterizedTest
    @CsvSource("2023-11-22", "2024-11-20", "2025-11-19", "2026-11-18", "2027-11-17", "2028-11-22")
    fun `Buss- und Bettag nur in Sachsen`(datum: String) {
        val tag = d(datum)
        assertEquals(FeiertagArt.BUSS_UND_BETTAG, FeiertagsRechner(Bundesland.SACHSEN).feiertag(tag)?.art)
        assertNull(FeiertagsRechner(Bundesland.BAYERN).feiertag(tag))
        assertEquals(tag, FeiertagsRechner.bussUndBettag(tag.year))
    }

    @Test
    fun `Frauentag Berlin ab 2019, Mecklenburg-Vorpommern ab 2023`() {
        assertFalse(FeiertagsRechner(Bundesland.BERLIN).istFeiertag(d("2018-03-08")))
        assertTrue(FeiertagsRechner(Bundesland.BERLIN).istFeiertag(d("2019-03-08")))
        assertFalse(FeiertagsRechner(Bundesland.MECKLENBURG_VORPOMMERN).istFeiertag(d("2022-03-08")))
        assertTrue(FeiertagsRechner(Bundesland.MECKLENBURG_VORPOMMERN).istFeiertag(d("2023-03-08")))
        assertFalse(FeiertagsRechner(Bundesland.BADEN_WUERTTEMBERG).istFeiertag(d("2026-03-08")))
    }

    @Test
    fun `Tag der Befreiung Berlin nur 2020 und 2025`() {
        val be = FeiertagsRechner(Bundesland.BERLIN)
        assertTrue(be.istFeiertag(d("2020-05-08")))
        assertTrue(be.istFeiertag(d("2025-05-08")))
        assertFalse(be.istFeiertag(d("2026-05-08")))
    }

    @Test
    fun `Weltkindertag Thueringen ab 2019`() {
        val th = FeiertagsRechner(Bundesland.THUERINGEN)
        assertFalse(th.istFeiertag(d("2018-09-20")))
        assertEquals(FeiertagArt.WELTKINDERTAG, th.feiertag(d("2026-09-20"))?.art)
        assertFalse(FeiertagsRechner(Bundesland.SACHSEN).istFeiertag(d("2026-09-20")))
    }

    @Test
    fun `Reformationstag - 2017 bundesweit, Norddeutschland ab 2018`() {
        assertTrue(FeiertagsRechner(Bundesland.BADEN_WUERTTEMBERG).istFeiertag(d("2017-10-31")))
        assertFalse(FeiertagsRechner(Bundesland.BADEN_WUERTTEMBERG).istFeiertag(d("2018-10-31")))
        assertFalse(FeiertagsRechner(Bundesland.NIEDERSACHSEN).istFeiertag(d("2016-10-31")))
        assertTrue(FeiertagsRechner(Bundesland.NIEDERSACHSEN).istFeiertag(d("2018-10-31")))
        assertTrue(FeiertagsRechner(Bundesland.SACHSEN).istFeiertag(d("2016-10-31")))
        assertTrue(FeiertagsRechner(Bundesland.HAMBURG).istFeiertag(d("2026-10-31")))
    }

    @Test
    fun `Brandenburg feiert Oster- und Pfingstsonntag`() {
        val bb = FeiertagsRechner(Bundesland.BRANDENBURG)
        assertEquals(FeiertagArt.OSTERSONNTAG, bb.feiertag(d("2026-04-05"))?.art)
        assertEquals(FeiertagArt.PFINGSTSONNTAG, bb.feiertag(d("2026-05-24"))?.art)
        assertNull(FeiertagsRechner(Bundesland.BERLIN).feiertag(d("2026-04-05")))
    }

    @Test
    fun `Bewegliche Feiertage 2025 und 2027`() {
        val bw = FeiertagsRechner(Bundesland.BADEN_WUERTTEMBERG)
        // 2025: Ostern 20.04.
        assertEquals(FeiertagArt.KARFREITAG, bw.feiertag(d("2025-04-18"))?.art)
        assertEquals(FeiertagArt.CHRISTI_HIMMELFAHRT, bw.feiertag(d("2025-05-29"))?.art)
        assertEquals(FeiertagArt.PFINGSTMONTAG, bw.feiertag(d("2025-06-09"))?.art)
        assertEquals(FeiertagArt.FRONLEICHNAM, bw.feiertag(d("2025-06-19"))?.art)
        // 2027: Ostern 28.03.
        assertEquals(FeiertagArt.OSTERMONTAG, bw.feiertag(d("2027-03-29"))?.art)
        assertEquals(FeiertagArt.FRONLEICHNAM, bw.feiertag(d("2027-05-27"))?.art)
    }

    @Test
    fun `Regionale Feiertage Bayern, Sachsen, Thueringen abschaltbar`() {
        assertTrue(FeiertagsRechner(Bundesland.BAYERN).istFeiertag(d("2026-08-15")))
        assertFalse(
            FeiertagsRechner(Bundesland.BAYERN, RegionaleFeiertage(mariaeHimmelfahrtBayern = false))
                .istFeiertag(d("2026-08-15")),
        )
        assertTrue(FeiertagsRechner(Bundesland.SAARLAND).istFeiertag(d("2026-08-15")))
        assertFalse(FeiertagsRechner(Bundesland.BAYERN).istFeiertag(d("2026-08-08")))
        assertTrue(
            FeiertagsRechner(Bundesland.BAYERN, RegionaleFeiertage(augsburgerFriedensfest = true))
                .istFeiertag(d("2026-08-08")),
        )
        assertFalse(FeiertagsRechner(Bundesland.SACHSEN).istFeiertag(d("2026-06-04")))
        assertTrue(
            FeiertagsRechner(Bundesland.THUERINGEN, RegionaleFeiertage(fronleichnamSachsenThueringen = true))
                .istFeiertag(d("2026-06-04")),
        )
    }

    @Test
    fun `Allerheiligen und Heilige Drei Koenige`() {
        assertTrue(FeiertagsRechner(Bundesland.NORDRHEIN_WESTFALEN).istFeiertag(d("2026-11-01")))
        assertFalse(FeiertagsRechner(Bundesland.HESSEN).istFeiertag(d("2026-11-01")))
        assertTrue(FeiertagsRechner(Bundesland.SACHSEN_ANHALT).istFeiertag(d("2026-01-06")))
        assertFalse(FeiertagsRechner(Bundesland.BERLIN).istFeiertag(d("2026-01-06")))
    }
}
