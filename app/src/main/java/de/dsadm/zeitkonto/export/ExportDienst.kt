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
import de.dsadm.zeitkonto.domain.export.Arbeitsort
import de.dsadm.zeitkonto.domain.export.Auswertung
import de.dsadm.zeitkonto.domain.export.HomeofficeTag
import de.dsadm.zeitkonto.domain.export.Monatsabschluss
import de.dsadm.zeitkonto.domain.export.SteuerUebersicht
import de.dsadm.zeitkonto.domain.export.TagesAuswertung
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
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private val MONAT = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.GERMANY)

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

    // --- Steuerübersicht (Büro-/Fahrtage, Homeoffice, Dienstreisen) ---

    private fun ortName(o: Arbeitsort) = t(
        when (o) {
            Arbeitsort.BUERO -> R.string.ber_ort_buero
            Arbeitsort.HOMEOFFICE -> R.string.ber_ort_homeoffice
            Arbeitsort.DIENSTREISE -> R.string.ber_ort_dienstreise
            Arbeitsort.SCHULUNG -> R.string.ber_ort_schulung
        },
    )

    private fun uhr(zeitpunkt: LocalTime?) = zeitpunkt?.let(Formatierung::uhrzeit).orEmpty()

    suspend fun steuerUebersicht(jahr: Int): SteuerUebersicht {
        val d = daten()
        return Auswertung.steuer(Zeitkonto(d), d.buchungen, jahr, zeit.heute())
    }

    private fun steuerSummen(s: SteuerUebersicht): List<Pair<String, Int>> = buildList {
        add(t(R.string.ber_fahrtage) to s.anzahl(Arbeitsort.BUERO))
        add(t(R.string.ber_homeofficetage) to s.anzahl(Arbeitsort.HOMEOFFICE))
        add(t(R.string.ber_dienstreisetage) to s.anzahl(Arbeitsort.DIENSTREISE))
        s.anzahl(Arbeitsort.SCHULUNG).takeIf { it > 0 }?.let { add(t(R.string.ber_schulungstage) to it) }
    }

    suspend fun steuerCsv(jahr: Int): ByteArray {
        val s = steuerUebersicht(jahr)
        val zeilen = mutableListOf(
            listOf(R.string.exp_spalte_datum, R.string.exp_spalte_wochentag, R.string.ber_spalte_art, R.string.exp_spalte_beginn,
                R.string.exp_spalte_ende, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_stunden, R.string.exp_spalte_notiz).map { t(it) },
        )
        s.tage.forEach { tag ->
            zeilen += listOf(
                Formatierung.datum(tag.datum), wochentag(tag.datum), ortName(tag.ort), uhr(tag.beginn), uhr(tag.ende),
                Formatierung.dauer(tag.arbeitszeit), Csv.stunden(tag.arbeitszeit), tag.notizen.joinToString(" | "),
            )
        }
        zeilen += listOf<String>()
        steuerSummen(s).forEach { (name, n) -> zeilen += listOf(name, n.toString()) }
        return Csv.dokument(zeilen)
    }

    suspend fun steuerPdf(jahr: Int): ByteArray {
        val s = steuerUebersicht(jahr)
        return withContext(Dispatchers.Default) { steuerPdfRendern(s, zeit.heute()) }
    }

    private fun untertitel(stand: LocalDate?, erstellt: LocalDate) =
        listOfNotNull(stand?.let { t(R.string.ber_stand, Formatierung.datum(it)) }, t(R.string.exp_pdf_erstellt, Formatierung.datum(erstellt)))
            .joinToString(" · ")

    fun steuerPdfRendern(s: SteuerUebersicht, erstellt: LocalDate): ByteArray {
        val pdf = PdfBericht(t(R.string.ber_steuer_pdf_titel, s.jahr), untertitel(s.stand, erstellt), t(R.string.ueber_hinweis_privat))
        pdf.abschnitt(t(R.string.ber_abschnitt_orte))
        steuerSummen(s).forEach { (name, n) -> pdf.kennzahl(name, n.toString(), hervorheben = true) }
        pdf.abstand(4f)
        pdf.hinweis(t(R.string.ber_steuer_regeln))

        val reisen = s.tage.filter { it.ort == Arbeitsort.DIENSTREISE }
        if (reisen.isNotEmpty()) {
            pdf.abschnitt(t(R.string.ber_abschnitt_dienstreisen))
            pdf.hinweis(t(R.string.ber_steuer_dienstreise_hinweis))
            pdf.tabelle(
                listOf(R.string.exp_spalte_datum, R.string.ber_spalte_tag, R.string.exp_spalte_beginn, R.string.exp_spalte_ende,
                    R.string.ber_spalte_dauer, R.string.exp_spalte_notiz).map { t(it) },
                floatArrayOf(0f, 62f, 100f, 145f, 190f, 240f),
            )
            reisen.forEach {
                pdf.zeile(listOf(Formatierung.datum(it.datum), wochentag(it.datum), uhr(it.beginn), uhr(it.ende),
                    Formatierung.dauer(it.arbeitszeit), it.notizen.joinToString(" | ")))
            }
        }

        pdf.abschnitt(t(R.string.ber_abschnitt_tage))
        pdf.tabelle(
            listOf(R.string.exp_spalte_datum, R.string.ber_spalte_tag, R.string.ber_spalte_art, R.string.exp_spalte_beginn,
                R.string.exp_spalte_ende, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_notiz).map { t(it) },
            floatArrayOf(0f, 62f, 100f, 210f, 250f, 290f, 345f),
        )
        s.tage.forEach {
            pdf.zeile(listOf(Formatierung.datum(it.datum), wochentag(it.datum), ortName(it.ort), uhr(it.beginn), uhr(it.ende),
                Formatierung.dauer(it.arbeitszeit), it.notizen.joinToString(" | ")))
        }
        return pdf.fertig()
    }

    // --- Monatsabschluss ---

    suspend fun monatsabschluss(monat: YearMonth): Monatsabschluss {
        val d = daten()
        return Auswertung.monatsabschluss(Zeitkonto(d), d.buchungen, monat, zeit.heute())
    }

    suspend fun monatsabschlussPdf(monat: YearMonth): ByteArray {
        val m = monatsabschluss(monat)
        return withContext(Dispatchers.Default) { monatsabschlussPdfRendern(m, zeit.heute()) }
    }

    private fun hinweis(a: TagesAuswertung): String = buildList {
        a.abwesenheit?.let { typ ->
            val name = r.getString(typ.bezeichnung)
            add(if (a.abwesenheitUmfang == Umfang.HALB) t(R.string.ber_hinweis_halb, name) else name)
        }
        a.feiertag?.let { add(r.getString(it.bezeichnung)) }
        if (a.homeoffice) add(t(R.string.ber_ort_homeoffice))
        addAll(a.notizen)
    }.joinToString(", ")

    fun monatsabschlussPdfRendern(m: Monatsabschluss, erstellt: LocalDate): ByteArray {
        val monatName = m.monat.format(MONAT).replaceFirstChar { it.uppercase() }
        val pdf = PdfBericht(t(R.string.ber_monat_pdf_titel, monatName), untertitel(m.stand, erstellt), t(R.string.ueber_hinweis_privat))
        fun mitVorzeichen(d: Duration) = Formatierung.dauer(d, vorzeichen = true)

        pdf.abschnitt(t(R.string.ber_abschnitt_saldo))
        pdf.kennzahl(t(R.string.ber_saldo_vormonat), mitVorzeichen(m.saldoVormonat))
        pdf.kennzahl(t(R.string.ber_soll), Formatierung.dauer(m.soll))
        pdf.kennzahl(t(R.string.ber_ist), Formatierung.dauer(m.ist))
        pdf.kennzahl(t(R.string.ber_differenz), mitVorzeichen(m.differenz))
        pdf.kennzahl(saldoBezeichnung(m), mitVorzeichen(m.saldoEnde), hervorheben = true)

        pdf.abschnitt(t(R.string.ber_abschnitt_abwesenheiten))
        if (m.abwesenheiten.isEmpty()) pdf.kennzahl(t(R.string.ber_keine_abwesenheiten), "")
        m.abwesenheiten.forEach { (typ, tage) -> pdf.kennzahl(r.getString(typ.bezeichnung), t(if (tage == 1.0) R.string.ber_tag else R.string.ber_tage, Formatierung.tage(tage))) }
        pdf.kennzahl(t(R.string.ber_homeofficetage), m.homeofficeTage.toString())

        pdf.abschnitt(t(R.string.ber_abschnitt_tagesliste))
        if (m.tage.isEmpty()) {
            pdf.hinweis(t(R.string.ber_keine_tage))
        } else {
            pdf.tabelle(
                listOf(R.string.exp_spalte_datum, R.string.ber_spalte_tag, R.string.exp_spalte_beginn, R.string.exp_spalte_ende,
                    R.string.exp_spalte_pause, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_soll, R.string.exp_spalte_ist,
                    R.string.exp_spalte_saldo, R.string.exp_spalte_hinweis).map { t(it) },
                floatArrayOf(0f, 58f, 88f, 122f, 156f, 192f, 240f, 276f, 312f, 352f),
            )
            m.tage.forEach { a ->
                pdf.zeile(
                    listOf(
                        Formatierung.datum(a.datum), wochentag(a.datum), uhr(a.beginn), uhr(a.ende),
                        if (a.pause > Duration.ZERO) Formatierung.dauer(a.pause) else "",
                        if (a.arbeitszeit > Duration.ZERO) Formatierung.dauer(a.arbeitszeit) else "",
                        Formatierung.dauer(a.soll), Formatierung.dauer(a.ist), mitVorzeichen(a.saldo), hinweis(a),
                    ),
                )
            }
            pdf.linie()
            pdf.zeile(
                listOf(t(R.string.exp_summe), "", "", "", "", "", Formatierung.dauer(m.soll), Formatierung.dauer(m.ist), mitVorzeichen(m.differenz), ""),
                hervorheben = true,
            )
        }
        pdf.unterschriften(listOf(t(R.string.ber_unterschrift_mitarbeiter), t(R.string.ber_unterschrift_vorgesetzt)))
        return pdf.fertig()
    }

    /** „Saldo Ende Monat“ für abgeschlossene Monate, sonst „Saldo am <Stand>“. */
    fun saldoBezeichnung(m: Monatsabschluss): String {
        val stand = m.stand
        return if (stand == null || stand == m.monat.atEndOfMonth()) t(R.string.ber_saldo_ende) else t(R.string.ber_saldo_stand, Formatierung.datum(stand))
    }

    /** Schreibt den Inhalt in eine vom Nutzer gewählte Datei (Storage Access Framework). */
    suspend fun schreiben(ziel: Uri, inhalt: ByteArray) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(ziel, "wt")?.use { it.write(inhalt) }
            ?: throw java.io.IOException("Datei konnte nicht geschrieben werden")
    }
}
