package de.dsadm.zeitkonto.ui.common

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Reine Formatierungs- und Eingabefunktionen. Die Sprache folgt [Locale.getDefault] (Android setzt
 * es auf die App-Sprache): Deutsch behält die festen Muster „03.08.2026“, alle anderen Sprachen
 * bekommen die englischen Texte und deshalb englische Formate in der Region des Geräts
 * („Aug 3, 2026“ in den USA, „3 Aug 2026“ in Großbritannien).
 */
object Formatierung {
    /** Sprache, in der Datum, Zahlen und CSV formatiert werden – passend zu den angezeigten Texten. */
    val locale: Locale get() = oberflaechenLocale(Locale.getDefault())

    internal fun oberflaechenLocale(geraet: Locale): Locale = when (geraet.language) {
        "de", "en" -> geraet
        else -> runCatching { Locale.Builder().setLanguage("en").setRegion(geraet.country).build() }.getOrDefault(Locale.ENGLISH)
    }

    private class Formate(val locale: Locale) {
        private val deutsch = locale.language == "de"
        val uhrzeit: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", locale)
        val datum: DateTimeFormatter =
            if (deutsch) DateTimeFormatter.ofPattern("dd.MM.yyyy", locale) else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        val datumLang: DateTimeFormatter =
            if (deutsch) DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", locale) else DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
        private val kurzMuster = if (deutsch) "dd.MM." else ohneJahr(
            DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.MEDIUM, null, IsoChronology.INSTANCE, locale))
        val datumKurz: DateTimeFormatter = DateTimeFormatter.ofPattern(kurzMuster, locale)
        val wochentagDatum: DateTimeFormatter = DateTimeFormatter.ofPattern("EE $kurzMuster", locale)
        val monat: DateTimeFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
        val tage = DecimalFormat("#,##0.##", DecimalFormatSymbols(locale))
    }

    /** „MMM d, y“ → „MMM d“, „d MMM y“ → „d MMM“, „y/MM/dd“ → „MM/dd“. */
    internal fun ohneJahr(muster: String): String =
        muster.replace(Regex("""[\s,/-]*y+[\s.,/-]*"""), " ").trim().ifEmpty { muster }

    @Volatile private var zwischenspeicher: Formate? = null

    private fun formate(): Formate {
        val l = locale
        return zwischenspeicher?.takeIf { it.locale == l } ?: Formate(l).also { zwischenspeicher = it }
    }


    /**
     * Typografisches Minus für Anzeigen: so breit wie „+“ (Tabellenziffern springen nicht), TalkBack liest „minus“.
     * Eingabefelder und CSV behalten den Bindestrich, den Tastaturen und Tabellenprogramme kennen.
     */
    const val MINUS = "−"

    /** Dauer zur Anzeige als h:mm, z. B. „7:45“, „−1:05“; mit [vorzeichen] auch „+2:30“. */
    fun dauer(d: Duration, vorzeichen: Boolean = false): String = dauerText(d, vorzeichen, MINUS)

    /** Dauer für CSV-Dateien: wie [dauer], aber mit Bindestrich („-1:05“). */
    fun dauerCsv(d: Duration, vorzeichen: Boolean = false): String = dauerText(d, vorzeichen, "-")

    private fun dauerText(d: Duration, vorzeichen: Boolean, minus: String): String {
        val minuten = d.toMinutes()
        val betrag = abs(minuten)
        val text = "%d:%02d".format(betrag / 60, betrag % 60)
        return when {
            minuten < 0 -> "$minus$text"
            vorzeichen && minuten > 0 -> "+$text"
            else -> text
        }
    }

    /** Tage mit bis zu zwei Nachkommastellen, z. B. „1,5“ oder „15,17“ (englisch „1.5“). */
    fun tage(wert: Double): String = tageText(wert).replace("-", MINUS)

    private fun tageText(wert: Double): String {
        val gerundet = BigDecimal(wert).setScale(2, RoundingMode.HALF_UP)
        val text = formate().tage.format(gerundet)
        return if (text == "-0") "0" else text
    }

    fun uhrzeit(t: LocalTime): String = t.format(formate().uhrzeit)

    /** Zeitpunkt in Ortszeit, z. B. „29.11.2026 17:36“. */
    fun zeitpunkt(i: java.time.Instant, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val z = i.atZone(zone)
        return "${datum(z.toLocalDate())} ${uhrzeit(z.toLocalTime())}"
    }
    fun datumKurz(d: LocalDate): String = d.format(formate().datumKurz)
    fun datum(d: LocalDate): String = d.format(formate().datum)
    fun datumLang(d: LocalDate): String = d.format(formate().datumLang)
    fun wochentagDatum(d: LocalDate): String = d.format(formate().wochentagDatum)

    /** Monat mit Jahr, z. B. „November 2026“. */
    fun monat(m: YearMonth): String = m.format(formate().monat).replaceFirstChar { it.titlecase(locale) }

    /** Wochentag, z. B. „Mo“ / „Mon“; [stil] wie bei [DayOfWeek.getDisplayName]. */
    fun wochentag(tag: DayOfWeek, stil: TextStyle = TextStyle.SHORT): String = tag.getDisplayName(stil, locale)

    /** Großschreibung nach den Regeln der Oberflächensprache. */
    fun gross(text: String): String = text.uppercase(locale)

    /** Zeitraum „03.08. – 07.08.2026“ („Aug 3 – Aug 7, 2026“) bzw. ein einzelnes Datum. */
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
     * Liest eine Anzahl Tage mit höchstens zwei Nachkommastellen („2,5“). Leer → 0.
     * Negative Werte („-2“) nur mit [negativErlaubt], z. B. für einen überzogenen Übertrag; [maximum] gilt dann für den Betrag.
     * @throws IllegalArgumentException bei ungültiger Eingabe
     */
    fun parseTage(text: String, maximum: Double = 366.0, negativErlaubt: Boolean = false): Double {
        val t = text.trim().replace('−', '-')
        if (t.isEmpty()) return 0.0
        val wert = t.replace(',', '.').toBigDecimalOrNull() ?: throw IllegalArgumentException(text)
        require((negativErlaubt || wert.signum() >= 0) && wert.scale() <= 2 && wert.abs().toDouble() <= maximum) { text }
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

    /** Dauer für Eingabefelder: „7:30“ bzw. „-3:30“ (ohne „+“, mit Bindestrich wie auf der Tastatur). */
    fun dauerEingabe(d: Duration): String = dauerText(d, false, "-")

    /** Tage für Eingabefelder: „2,5“. */
    fun tageEingabe(wert: Double): String = tageText(wert)

    /**
     * Menge für `pluralStringResource` bei Tageswerten mit Nachkommastellen: genau 1 ist Singular,
     * alles andere („0,5 Tage“, „1,5 Tage“) Plural – Android-Plurals kennen nur ganze Zahlen.
     * Verglichen wird der angezeigte (gerundete) Wert: 0,999 erscheint als „1“ und ist damit Singular.
     */
    fun pluralAnzahl(wert: Double): Int =
        if (BigDecimal(wert).setScale(2, RoundingMode.HALF_UP).compareTo(BigDecimal.ONE) == 0) 1 else 2
}
