package de.dsadm.zeitkonto.ui.common

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Reine Formatierungs- und Eingabefunktionen für die deutsche Oberfläche. */
object Formatierung {
    private val LOCALE: Locale = Locale.GERMANY
    private val UHRZEIT = DateTimeFormatter.ofPattern("HH:mm", LOCALE)
    private val DATUM_KURZ = DateTimeFormatter.ofPattern("dd.MM.", LOCALE)
    private val DATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy", LOCALE)
    private val DATUM_LANG = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", LOCALE)
    private val WOCHENTAG_DATUM = DateTimeFormatter.ofPattern("EE dd.MM.", LOCALE)

    /** Dauer als h:mm, z. B. „7:45“, „-1:05“; mit [vorzeichen] auch „+2:30“. */
    fun dauer(d: Duration, vorzeichen: Boolean = false): String {
        val minuten = d.toMinutes()
        val betrag = abs(minuten)
        val text = "%d:%02d".format(betrag / 60, betrag % 60)
        return when {
            minuten < 0 -> "-$text"
            vorzeichen && minuten > 0 -> "+$text"
            else -> text
        }
    }

    /** Tage mit bis zu zwei Nachkommastellen im deutschen Format, z. B. „1,5“ oder „15,17“. */
    fun tage(wert: Double): String {
        val format = DecimalFormat("#,##0.##", DecimalFormatSymbols(LOCALE))
        val gerundet = BigDecimal(wert).setScale(2, RoundingMode.HALF_UP)
        val text = format.format(gerundet)
        return if (text == "-0") "0" else text
    }

    fun uhrzeit(t: LocalTime): String = t.format(UHRZEIT)

    /** Zeitpunkt in Ortszeit, z. B. „29.11.2026 17:36“. */
    fun zeitpunkt(i: java.time.Instant, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val z = i.atZone(zone)
        return "${datum(z.toLocalDate())} ${uhrzeit(z.toLocalTime())}"
    }
    fun datumKurz(d: LocalDate): String = d.format(DATUM_KURZ)
    fun datum(d: LocalDate): String = d.format(DATUM)
    fun datumLang(d: LocalDate): String = d.format(DATUM_LANG)
    fun wochentagDatum(d: LocalDate): String = d.format(WOCHENTAG_DATUM)

    /** Zeitraum „03.08. – 07.08.2026“ bzw. ein einzelnes Datum. */
    fun zeitraum(von: LocalDate, bis: LocalDate): String = when {
        von == bis -> datum(von)
        von.year == bis.year -> "${datumKurz(von)} – ${datum(bis)}"
        else -> "${datum(von)} – ${datum(bis)}"
    }

    /**
     * Liest eine Stundeneingabe: „8“, „7,5“, „7.5“ oder „7:30“. Leer → `null`.
     * @throws IllegalArgumentException bei ungültiger Eingabe
     */
    fun parseStunden(text: String, maximum: Duration = Duration.ofHours(24)): Duration? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val minuten = parseMinuten(t, text)
        require(minuten <= maximum.toMinutes()) { text }
        return Duration.ofMinutes(minuten)
    }

    /**
     * Liest einen Saldo mit optionalem Vorzeichen: „-3:30“, „+12“, „7,5“. Leer → 0.
     * @throws IllegalArgumentException bei ungültiger Eingabe
     */
    fun parseSaldo(text: String): Duration {
        val t = text.trim().replace('−', '-')
        if (t.isEmpty()) return Duration.ZERO
        val negativ = t.startsWith("-")
        val betrag = t.removePrefix("-").removePrefix("+").trim()
        require(betrag.isNotEmpty()) { text }
        val minuten = parseMinuten(betrag, text)
        return Duration.ofMinutes(if (negativ) -minuten else minuten)
    }

    /**
     * Liest eine Anzahl Tage ≥ 0 mit höchstens zwei Nachkommastellen („2,5“). Leer → 0.
     * @throws IllegalArgumentException bei ungültiger Eingabe
     */
    fun parseTage(text: String, maximum: Double = 366.0): Double {
        val t = text.trim()
        if (t.isEmpty()) return 0.0
        val wert = t.replace(',', '.').toBigDecimalOrNull() ?: throw IllegalArgumentException(text)
        require(wert.signum() >= 0 && wert.scale() <= 2 && wert.toDouble() <= maximum) { text }
        return wert.toDouble()
    }

    private fun parseMinuten(t: String, original: String): Long {
        val minuten = if (':' in t) {
            val (h, m) = t.split(':', limit = 2)
            val stunden = h.trim().toLongOrNull() ?: throw IllegalArgumentException(original)
            val min = m.trim().toLongOrNull() ?: throw IllegalArgumentException(original)
            require(min in 0..59 && stunden >= 0 && m.trim().length == 2) { original }
            stunden * 60 + min
        } else {
            val wert = t.replace(',', '.').toBigDecimalOrNull() ?: throw IllegalArgumentException(original)
            require(wert.signum() >= 0) { original }
            wert.multiply(BigDecimal(60)).setScale(0, RoundingMode.HALF_UP).toLong()
        }
        return minuten
    }

    /** Dauer für Eingabefelder: „7:30“ bzw. „-3:30“ (ohne „+“). */
    fun dauerEingabe(d: Duration): String = dauer(d)

    /** Tage für Eingabefelder: „2,5“. */
    fun tageEingabe(wert: Double): String = tage(wert)
}
