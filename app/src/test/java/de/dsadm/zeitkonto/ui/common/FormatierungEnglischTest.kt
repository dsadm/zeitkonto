package de.dsadm.zeitkonto.ui.common

import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.export.Csv
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** Formate folgen der Gerätesprache; ohne deutsche Sprache gelten englische Formate. */
class FormatierungEnglischTest {
    private lateinit var vorher: Locale

    @Before fun merken() { vorher = Locale.getDefault() }
    @After fun zuruecksetzen() = Locale.setDefault(vorher)

    @Test
    fun `US-Englisch`() {
        Locale.setDefault(Locale.US)
        assertThat(Formatierung.datum(LocalDate.of(2026, 8, 3))).isEqualTo("Aug 3, 2026")
        assertThat(Formatierung.datumKurz(LocalDate.of(2026, 8, 3))).isEqualTo("Aug 3")
        assertThat(Formatierung.zeitraum(LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 7))).isEqualTo("Aug 3 – Aug 7, 2026")
        assertThat(Formatierung.datumLang(LocalDate.of(2026, 11, 25))).isEqualTo("Wednesday, November 25, 2026")
        assertThat(Formatierung.wochentagDatum(LocalDate.of(2026, 11, 25))).isEqualTo("Wed Nov 25")
        assertThat(Formatierung.monat(YearMonth.of(2026, 11))).isEqualTo("November 2026")
        assertThat(Formatierung.wochentag(DayOfWeek.MONDAY)).isEqualTo("Mon")
        assertThat(Formatierung.tage(1.5)).isEqualTo("1.5")
        assertThat(Formatierung.tage(15.1667)).isEqualTo("15.17")
        assertThat(Formatierung.uhrzeit(java.time.LocalTime.of(16, 5))).isEqualTo("16:05")
        assertThat(Formatierung.parseTage(Formatierung.tageEingabe(2.5))).isEqualTo(2.5)
    }

    @Test
    fun `Britisches Englisch`() {
        Locale.setDefault(Locale.UK)
        assertThat(Formatierung.datum(LocalDate.of(2026, 8, 3))).isEqualTo("3 Aug 2026")
        assertThat(Formatierung.zeitraum(LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 7))).isEqualTo("3 Aug – 7 Aug 2026")
    }

    @Test
    fun `Andere Sprachen bekommen englische Formate in ihrer Region`() {
        assertThat(Formatierung.oberflaechenLocale(Locale.FRANCE)).isEqualTo(Locale.Builder().setLanguage("en").setRegion("FR").build())
        assertThat(Formatierung.oberflaechenLocale(Locale.forLanguageTag("ja"))).isEqualTo(Locale.ENGLISH)
        assertThat(Formatierung.oberflaechenLocale(Locale.forLanguageTag("de-AT"))).isEqualTo(Locale.forLanguageTag("de-AT"))
    }

    @Test
    fun `Jahr aus Datumsmustern entfernen`() {
        assertThat(Formatierung.ohneJahr("MMM d, y")).isEqualTo("MMM d")
        assertThat(Formatierung.ohneJahr("d MMM y")).isEqualTo("d MMM")
        assertThat(Formatierung.ohneJahr("y/MM/dd")).isEqualTo("MM/dd")
    }

    @Test
    fun `CSV folgt der Sprache`() {
        Locale.setDefault(Locale.US)
        assertThat(Csv.stunden(Duration.ofMinutes(450))).isEqualTo("7.50")
        assertThat(String(Csv.dokument(listOf(listOf("Aug 3, 2026", "7.50"))), Charsets.UTF_8))
            .isEqualTo("﻿\"Aug 3, 2026\",7.50\r\n")
        Locale.setDefault(Locale.GERMANY)
        assertThat(Csv.stunden(Duration.ofMinutes(450))).isEqualTo("7,50")
        assertThat(String(Csv.dokument(listOf(listOf("03.08.2026", "7,50"))), Charsets.UTF_8))
            .isEqualTo("﻿03.08.2026;7,50\r\n")
    }
}
