package de.dsadm.zeitkonto.export

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.export.Auswertung
import de.dsadm.zeitkonto.domain.export.HomeofficeTag
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** CSV-Hilfen: Semikolon-getrennt, Felder bei Bedarf in Anführungszeichen, UTF-8 mit BOM (Excel). */
object Csv {
    private val BOM = Char(0xFEFF).toString()

    fun feld(wert: String): String =
        if (wert.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + wert.replace("\"", "\"\"") + "\"" else wert

    fun dokument(zeilen: List<List<String>>): ByteArray =
        (BOM + zeilen.joinToString("\r\n") { z -> z.joinToString(";") { feld(it) } } + "\r\n").toByteArray(Charsets.UTF_8)

    /** Dezimalstunden mit Komma, z. B. 7,5. */
    fun stunden(d: Duration): String = "%.2f".format(Locale.GERMANY, d.toMinutes() / 60.0)
}

@Singleton
class ExportDienst @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val kontoRepository: KontoRepository,
    private val zeit: Zeitgeber,
) {
    private val r get() = context.resources
    private fun t(id: Int, vararg args: Any) = r.getString(id, *args)
    private fun wochentag(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY)

    private suspend fun daten() = kontoRepository.kontoDaten.filterNotNull().first()

    // --- Homeoffice ---

    suspend fun homeofficeCsv(jahr: Int): ByteArray {
        val tage = Auswertung.homeofficeTage(Zeitkonto(daten()), jahr)
        val zeilen = mutableListOf(
            listOf(t(R.string.exp_spalte_datum), t(R.string.exp_spalte_wochentag), t(R.string.exp_spalte_arbeitszeit),
                t(R.string.exp_spalte_stunden), t(R.string.exp_spalte_hinweis)),
        )
        tage.forEach { h ->
            zeilen += listOf(
                Formatierung.datum(h.datum), wochentag(h.datum), Formatierung.dauer(h.arbeitszeit), Csv.stunden(h.arbeitszeit),
                h.abwesenheit?.let { r.getString(it.bezeichnung) }.orEmpty(),
            )
        }
        zeilen += listOf<String>()
        zeilen += listOf(t(R.string.exp_summe_homeoffice, jahr), tage.size.toString())
        return Csv.dokument(zeilen)
    }

    suspend fun homeofficePdf(jahr: Int): ByteArray {
        val tage = Auswertung.homeofficeTage(Zeitkonto(daten()), jahr)
        return withContext(Dispatchers.Default) { homeofficePdfRendern(jahr, tage, zeit.heute()) }
    }

    /** Zeichnet die PDF-Liste (A4, mehrseitig); getrennt von der Datenbeschaffung testbar. */
    fun homeofficePdfRendern(jahr: Int, tage: List<HomeofficeTag>, erstellt: LocalDate): ByteArray {
        val dokument = PdfDocument()
        val breite = 595 // A4 in Punkt
        val hoehe = 842
        val rand = 48f
        val titel = Paint().apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val text = Paint().apply { textSize = 10.5f; isAntiAlias = true }
        val fett = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val klein = Paint(text).apply { textSize = 8.5f }
        val zeilenHoehe = 16f
        val spalten = floatArrayOf(rand, rand + 110f, rand + 190f, rand + 290f)

        var seitenNr = 0
        var seite: PdfDocument.Page? = null
        var y = 0f
        fun neueSeite() {
            seite?.let(dokument::finishPage)
            seitenNr++
            seite = dokument.startPage(PdfDocument.PageInfo.Builder(breite, hoehe, seitenNr).create())
            val c = seite!!.canvas
            y = rand
            if (seitenNr == 1) {
                c.drawText(t(R.string.exp_pdf_titel, jahr), rand, y + 10f, titel)
                y += 30f
                c.drawText(t(R.string.exp_pdf_erstellt, Formatierung.datum(erstellt)), rand, y, klein)
                y += 22f
            }
            listOf(R.string.exp_spalte_datum, R.string.exp_spalte_wochentag, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_hinweis)
                .forEachIndexed { i, id -> c.drawText(t(id), spalten[i], y, fett) }
            y += 6f
            c.drawLine(rand, y, breite - rand, y, text)
            y += zeilenHoehe
        }
        neueSeite()
        tage.forEach { h ->
            if (y > hoehe - rand - 3 * zeilenHoehe) neueSeite()
            val c = seite!!.canvas
            c.drawText(Formatierung.datum(h.datum), spalten[0], y, text)
            c.drawText(wochentag(h.datum), spalten[1], y, text)
            c.drawText(Formatierung.dauer(h.arbeitszeit), spalten[2], y, text)
            h.abwesenheit?.let { c.drawText(r.getString(it.bezeichnung), spalten[3], y, text) }
            y += zeilenHoehe
        }
        if (y > hoehe - rand - 4 * zeilenHoehe) neueSeite()
        val c = seite!!.canvas
        y += 6f
        c.drawLine(rand, y - zeilenHoehe + 4f, breite - rand, y - zeilenHoehe + 4f, text)
        c.drawText(t(R.string.exp_summe_homeoffice, jahr) + ": " + tage.size, rand, y, fett)
        c.drawText(t(R.string.ueber_hinweis_privat), rand, hoehe - rand, klein)
        dokument.finishPage(seite)
        val aus = ByteArrayOutputStream()
        dokument.writeTo(aus)
        dokument.close()
        return aus.toByteArray()
    }

    // --- Arbeitszeiten und Abwesenheiten ---

    suspend fun arbeitszeitenCsv(von: LocalDate, bis: LocalDate): ByteArray {
        val d = daten()
        // Nur der berechnete Zeitraum: ab Stichtag, höchstens bis heute
        val start = maxOf(von, d.einstellungen.stichtag)
        val ende = minOf(bis, zeit.heute())
        val zeilen = mutableListOf(
            listOf(R.string.exp_spalte_datum, R.string.exp_spalte_wochentag, R.string.exp_spalte_soll, R.string.exp_spalte_ist,
                R.string.exp_spalte_saldo, R.string.exp_spalte_beginn, R.string.exp_spalte_ende, R.string.exp_spalte_pause,
                R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_abwesenheit, R.string.exp_spalte_umfang,
                R.string.exp_spalte_feiertag, R.string.exp_spalte_homeoffice, R.string.exp_spalte_notiz).map { t(it) },
        )
        if (!start.isAfter(ende)) {
            val tage = Auswertung.tage(Zeitkonto(d), d.buchungen, start, ende)
            tage.forEach { a ->
                zeilen += listOf(
                    Formatierung.datum(a.datum), wochentag(a.datum), Formatierung.dauer(a.soll), Formatierung.dauer(a.ist),
                    Formatierung.dauer(a.saldo, vorzeichen = true), a.beginn?.let(Formatierung::uhrzeit).orEmpty(),
                    a.ende?.let(Formatierung::uhrzeit).orEmpty(),
                    if (a.pause > Duration.ZERO) Formatierung.dauer(a.pause) else "",
                    if (a.arbeitszeit > Duration.ZERO) Formatierung.dauer(a.arbeitszeit) else "",
                    a.abwesenheit?.let { r.getString(it.bezeichnung) }.orEmpty(),
                    when (a.abwesenheitUmfang) { Umfang.HALB -> t(R.string.umfang_halb); Umfang.GANZ -> t(R.string.umfang_ganz); null -> "" },
                    a.feiertag?.let { r.getString(it.bezeichnung) }.orEmpty(),
                    if (a.homeoffice) t(R.string.exp_ja) else "",
                    a.notizen.joinToString(" | "),
                )
            }
            val soll = tage.fold(Duration.ZERO) { s, a -> s + a.soll }
            val ist = tage.fold(Duration.ZERO) { s, a -> s + a.ist }
            zeilen += listOf(t(R.string.exp_summe), "", Formatierung.dauer(soll), Formatierung.dauer(ist), Formatierung.dauer(ist - soll, vorzeichen = true))
        }
        return Csv.dokument(zeilen)
    }

    suspend fun arbeitszeitenMonatCsv(monat: YearMonth) = arbeitszeitenCsv(monat.atDay(1), monat.atEndOfMonth())
    suspend fun arbeitszeitenJahrCsv(jahr: Int) = arbeitszeitenCsv(LocalDate.of(jahr, 1, 1), LocalDate.of(jahr, 12, 31))

    /** Schreibt den Inhalt in eine vom Nutzer gewählte Datei (Storage Access Framework). */
    suspend fun schreiben(ziel: Uri, inhalt: ByteArray) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(ziel, "wt")?.use { it.write(inhalt) }
            ?: throw java.io.IOException("Datei konnte nicht geschrieben werden")
    }
}
