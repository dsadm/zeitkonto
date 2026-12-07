package de.dsadm.zeitkonto.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Duration
import java.time.LocalDate

class FormatierungTest {
    @Test
    fun `Dauer als h_mm mit Vorzeichen`() {
        assertThat(Formatierung.dauer(Duration.ofMinutes(465))).isEqualTo("7:45")
        // Anzeige mit typografischem Minus, CSV mit Bindestrich
        assertThat(Formatierung.dauer(Duration.ofMinutes(-65))).isEqualTo("−1:05")
        assertThat(Formatierung.dauerCsv(Duration.ofMinutes(-65))).isEqualTo("-1:05")
        assertThat(Formatierung.dauerCsv(Duration.ofMinutes(150), vorzeichen = true)).isEqualTo("+2:30")
        assertThat(Formatierung.dauer(Duration.ofMinutes(150), vorzeichen = true)).isEqualTo("+2:30")
        assertThat(Formatierung.dauer(Duration.ZERO, vorzeichen = true)).isEqualTo("0:00")
        assertThat(Formatierung.dauer(Duration.ofHours(123))).isEqualTo("123:00")
    }

    @Test
    fun `Tage im deutschen Format`() {
        assertThat(Formatierung.tage(1.5)).isEqualTo("1,5")
        assertThat(Formatierung.tage(30.0)).isEqualTo("30")
        assertThat(Formatierung.tage(15.1667)).isEqualTo("15,17")
        assertThat(Formatierung.tage(-2.5)).isEqualTo("−2,5")
        // Eingabefelder mit Bindestrich wie auf der Tastatur
        assertThat(Formatierung.tageEingabe(-2.5)).isEqualTo("-2,5")
        assertThat(Formatierung.tage(-0.0001)).isEqualTo("0")
    }

    @Test
    fun `Datum und Zeitraum`() {
        assertThat(Formatierung.datum(LocalDate.of(2026, 8, 3))).isEqualTo("03.08.2026")
        assertThat(Formatierung.zeitraum(LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 7))).isEqualTo("03.08. – 07.08.2026")
        assertThat(Formatierung.zeitraum(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 2))).isEqualTo("28.12.2026 – 02.01.2027")
        assertThat(Formatierung.zeitraum(LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 3))).isEqualTo("03.08.2026")
        assertThat(Formatierung.datumLang(LocalDate.of(2026, 11, 25))).isEqualTo("Mittwoch, 25. November 2026")
    }

    @Test
    fun `Saldo- und Tageseingabe`() {
        assertThat(Formatierung.parseSaldo("-3:30")).isEqualTo(Duration.ofMinutes(-210))
        assertThat(Formatierung.parseSaldo("+12")).isEqualTo(Duration.ofHours(12))
        assertThat(Formatierung.parseSaldo("−1,5")).isEqualTo(Duration.ofMinutes(-90))
        assertThat(Formatierung.parseSaldo("250:00")).isEqualTo(Duration.ofHours(250))
        assertThat(Formatierung.parseSaldo("")).isEqualTo(Duration.ZERO)
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseSaldo("-") }
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseSaldo("3:5") }
        assertThat(Formatierung.parseTage("2,5")).isEqualTo(2.5)
        assertThat(Formatierung.parseTage("")).isEqualTo(0.0)
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseTage("1,234") }
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseTage("-1") }
        assertThat(Formatierung.parseTage("-2", negativErlaubt = true)).isEqualTo(-2.0)
        assertThat(Formatierung.parseTage("−1,5", negativErlaubt = true)).isEqualTo(-1.5)
        assertThat(Formatierung.parseTage("+3", negativErlaubt = true)).isEqualTo(3.0)
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseTage("-", negativErlaubt = true) }
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseTage("-400", negativErlaubt = true) }
        assertThat(Formatierung.parseStunden("38,5", Duration.ofHours(168))).isEqualTo(Duration.ofMinutes(2310))
        assertThat(Formatierung.dauerEingabe(Duration.ofMinutes(-210))).isEqualTo("-3:30")
    }

    @Test
    fun `Stundeneingabe`() {
        assertThat(Formatierung.parseStunden("8")).isEqualTo(Duration.ofHours(8))
        assertThat(Formatierung.parseStunden("7,5")).isEqualTo(Duration.ofMinutes(450))
        assertThat(Formatierung.parseStunden("7.25")).isEqualTo(Duration.ofMinutes(435))
        assertThat(Formatierung.parseStunden(" 7:30 ")).isEqualTo(Duration.ofMinutes(450))
        assertThat(Formatierung.parseStunden("")).isNull()
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseStunden("abc") }
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseStunden("7:75") }
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseStunden("-1") }
        assertThrows(IllegalArgumentException::class.java) { Formatierung.parseStunden("25") }
    }
}
