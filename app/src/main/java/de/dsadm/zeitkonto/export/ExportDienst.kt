package de.dsadm.zeitkonto.export

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.export.Auswertung
import de.dsadm.zeitkonto.domain.export.Monatsabschluss
import de.dsadm.zeitkonto.domain.export.SteuerUebersicht
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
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

/**
 * Erzeugt die Export-Dateien: holt bei Bedarf die Auswertung, lässt [Berichte] den Inhalt bauen
 * und rendert ihn als CSV oder PDF. Steuerübersicht und Monatsabschluss nimmt der Dienst fertig
 * entgegen, damit die Datei genau das enthält, was die Vorschau zeigt.
 */
@Singleton
class ExportDienst @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val kontoRepository: KontoRepository,
    private val zeit: Zeitgeber,
) {
    private val berichte = Berichte(AndroidTexte(context))

    private suspend fun konto() = Zeitkonto(checkNotNull(kontoRepository.aktuell()))
    private suspend fun pdf(bericht: Bericht) = withContext(Dispatchers.Default) { PdfBericht.zeichnen(bericht) }

    // --- Homeoffice ---

    private suspend fun homeofficeTage(jahr: Int) = Auswertung.homeofficeTage(konto(), jahr, zeit.jetzt(), zeit.zone())

    suspend fun homeofficeCsv(jahr: Int): ByteArray = Csv.dokument(berichte.homeofficeCsv(jahr, homeofficeTage(jahr)))

    suspend fun homeofficePdf(jahr: Int): ByteArray = pdf(berichte.homeoffice(jahr, homeofficeTage(jahr), zeit.heute()))

    // --- Arbeitszeiten und Abwesenheiten ---

    /** Nur der gewertete Zeitraum: ab Stichtag, höchstens bis heute (heute live). */
    suspend fun arbeitszeitenCsv(von: LocalDate, bis: LocalDate): ByteArray {
        val konto = konto()
        val zeitraum = konto.zeitraum(von, bis, zeit.jetzt(), zeit.zone())
        return Csv.dokument(berichte.arbeitszeitenCsv(Auswertung.tage(konto, zeitraum), zeitraum))
    }

    suspend fun arbeitszeitenMonatCsv(monat: YearMonth) = arbeitszeitenCsv(monat.atDay(1), monat.atEndOfMonth())
    suspend fun arbeitszeitenJahrCsv(jahr: Int) = arbeitszeitenCsv(LocalDate.of(jahr, 1, 1), LocalDate.of(jahr, 12, 31))

    // --- Steuerübersicht und Monatsabschluss ---

    /** Auswertung zum aktuellen Datenstand – für Aufrufer ohne eigene Vorschau. */
    suspend fun steuerUebersicht(jahr: Int): SteuerUebersicht = Auswertung.steuer(konto(), jahr, zeit.jetzt(), zeit.zone())
    suspend fun monatsabschluss(monat: YearMonth): Monatsabschluss = Auswertung.monatsabschluss(konto(), monat, zeit.jetzt(), zeit.zone())

    fun steuerCsv(s: SteuerUebersicht): ByteArray = Csv.dokument(berichte.steuerCsv(s))
    suspend fun steuerPdf(s: SteuerUebersicht): ByteArray = pdf(berichte.steuer(s, zeit.heute()))
    suspend fun monatsabschlussPdf(m: Monatsabschluss): ByteArray = pdf(berichte.monatsabschluss(m, zeit.heute()))

    /** Schreibt den Inhalt in eine vom Nutzer gewählte Datei (Storage Access Framework). */
    suspend fun schreiben(ziel: Uri, inhalt: ByteArray) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(ziel, "wt")?.use { it.write(inhalt) }
            ?: throw java.io.IOException("Datei konnte nicht geschrieben werden")
    }
}
