package de.dsadm.zeitkonto.export

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/**
 * Einfacher A4-Bericht: Titel, Kennzahlen, Hinweistexte und Tabellen mit automatischem
 * Seitenumbruch (Tabellenkopf wird auf jeder Folgeseite wiederholt). Zu lange Zellen werden gekürzt.
 */
internal class PdfBericht private constructor(private val titel: String, private val untertitel: String, private val fusszeile: String) {
    private val dokument = PdfDocument()
    private val titelStift = Paint().apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
    private val text = Paint().apply { textSize = 9.5f; isAntiAlias = true }
    private val fett = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
    private val abschnittStift = Paint(fett).apply { textSize = 12f }
    private val klein = Paint(text).apply { textSize = 8.5f }
    private val linienStift = Paint().apply { strokeWidth = 0.6f }

    private var seite: PdfDocument.Page? = null
    private var seitenNr = 0
    private var y = 0f
    private var tabellenKopf: Pair<List<String>, FloatArray>? = null

    private val canvas get() = seite!!.canvas

    private fun neueSeite() {
        seite?.let(dokument::finishPage)
        seitenNr++
        seite = dokument.startPage(PdfDocument.PageInfo.Builder(BREITE, HOEHE, seitenNr).create())
        y = RAND
        if (seitenNr == 1) {
            canvas.drawText(titel, RAND, y + 10f, titelStift)
            y += 28f
            canvas.drawText(untertitel, RAND, y, klein)
            y += 20f
        }
        canvas.drawText(fusszeile, RAND, HOEHE - RAND / 2, klein)
        val nr = seitenNr.toString()
        canvas.drawText(nr, BREITE - RAND - klein.measureText(nr), HOEHE - RAND / 2, klein)
        tabellenKopf?.let { (spalten, x) -> kopfZeichnen(spalten, x) }
    }

    /** Sorgt dafür, dass noch [zeilen] Zeilen auf die aktuelle Seite passen. */
    private fun platz(zeilen: Int) {
        if (seite == null || y > HOEHE - RAND - zeilen * ZEILE) neueSeite()
    }

    fun abschnitt(ueberschrift: String) {
        tabellenKopf = null
        platz(4)
        y += 10f
        canvas.drawText(ueberschrift, RAND, y, abschnittStift)
        y += ZEILE + 2f
    }

    fun kennzahl(bezeichnung: String, wert: String, hervorheben: Boolean = false) {
        platz(1)
        canvas.drawText(bezeichnung, RAND, y, text)
        canvas.drawText(wert, RAND + 230f, y, if (hervorheben) fett else text)
        y += ZEILE
    }

    /** Fließtext mit Zeilenumbruch über die volle Breite. */
    fun hinweis(absatz: String) {
        var rest = absatz
        while (rest.isNotEmpty()) {
            platz(1)
            var n = klein.breakText(rest, true, INHALT, null)
            if (n < rest.length) rest.lastIndexOf(' ', n).takeIf { it > 0 }?.let { n = it }
            canvas.drawText(rest.substring(0, n).trim(), RAND, y, klein)
            rest = rest.substring(n).trimStart()
            y += ZEILE - 3f
        }
        y += 4f
    }

    /** Beginnt eine Tabelle; [x] sind die Spaltenanfänge relativ zum linken Rand. */
    fun tabelle(spalten: List<String>, x: FloatArray) {
        require(spalten.size == x.size)
        platz(3)
        tabellenKopf = spalten to x
        kopfZeichnen(spalten, x)
    }

    private fun kopfZeichnen(spalten: List<String>, x: FloatArray) {
        zellen(spalten, x, fett)
        y += 5f
        canvas.drawLine(RAND, y - ZEILE + 3f, BREITE - RAND, y - ZEILE + 3f, linienStift)
    }

    fun zeile(werte: List<String>, hervorheben: Boolean = false) {
        val (_, x) = checkNotNull(tabellenKopf) { "zeile() ohne tabelle()" }
        val stift = if (hervorheben) fett else text
        // Die letzte Spalte (Hinweis/Notiz) bricht um statt abgeschnitten zu werden
        val letzte = werte.lastIndex
        val folgezeilen = if (letzte >= 0 && letzte == x.lastIndex) {
            umbrechen(werte[letzte], INHALT - x[letzte] - 4f) { stift.measureText(it) }
        } else listOf(werte.lastOrNull().orEmpty())
        platz(folgezeilen.size)
        zellen(if (letzte >= 0) werte.dropLast(1) + folgezeilen.first() else werte, x, stift)
        folgezeilen.drop(1).forEach { rest ->
            canvas.drawText(rest, RAND + x[letzte], y, stift)
            y += ZEILE
        }
    }

    private fun zellen(werte: List<String>, x: FloatArray, stift: Paint) {
        werte.forEachIndexed { i, w ->
            val breite = (if (i + 1 < x.size) x[i + 1] else INHALT) - x[i] - 4f
            canvas.drawText(kuerzen(w, breite, stift), RAND + x[i], y, stift)
        }
        y += ZEILE
    }

    private fun kuerzen(w: String, breite: Float, stift: Paint): String {
        if (stift.measureText(w) <= breite) return w
        val n = stift.breakText(w, true, breite - stift.measureText("…"), null)
        return w.take(n) + "…"
    }

    fun linie() {
        platz(1)
        canvas.drawLine(RAND, y - ZEILE + 4f, BREITE - RAND, y - ZEILE + 4f, linienStift)
    }

    fun abstand(punkte: Float = ZEILE) {
        y += punkte
    }

    /** Unterschriftsfelder nebeneinander am Ende des Berichts. */
    fun unterschriften(felder: List<String>) {
        tabellenKopf = null
        platz(4)
        y += 2.5f * ZEILE
        val breite = (INHALT - (felder.size - 1) * 30f) / felder.size
        felder.forEachIndexed { i, f ->
            val x = RAND + i * (breite + 30f)
            canvas.drawLine(x, y, x + breite, y, linienStift)
            canvas.drawText(f, x, y + 11f, klein)
        }
        y += 2 * ZEILE
    }

    fun fertig(): ByteArray {
        if (seite == null) neueSeite()
        dokument.finishPage(seite)
        val aus = ByteArrayOutputStream()
        dokument.writeTo(aus)
        dokument.close()
        return aus.toByteArray()
    }

    companion object {
        /**
         * Bricht [text] an Leerzeichen in Zeilen bis [breite] um; ein einzelnes zu langes Wort wird hart getrennt.
         * [messen] liefert die Breite eines Textes (im PDF: Paint.measureText).
         */
        fun umbrechen(text: String, breite: Float, messen: (String) -> Float): List<String> {
            if (messen(text) <= breite) return listOf(text)
            val zeilen = mutableListOf<String>()
            var aktuell = ""
            fun langesWort(wort: String): String {
                var rest = wort
                while (messen(rest) > breite) {
                    var n = rest.length
                    while (n > 1 && messen(rest.take(n)) > breite) n--
                    zeilen += rest.take(n)
                    rest = rest.drop(n)
                }
                return rest
            }
            for (wort in text.split(' ').filter { it.isNotEmpty() }) {
                val kandidat = if (aktuell.isEmpty()) wort else "$aktuell $wort"
                aktuell = when {
                    messen(kandidat) <= breite -> kandidat
                    else -> {
                        if (aktuell.isNotEmpty()) zeilen += aktuell
                        langesWort(wort)
                    }
                }
            }
            if (aktuell.isNotEmpty()) zeilen += aktuell
            return zeilen
        }

        /** Zeichnet einen [Bericht] als A4-PDF. */
        fun zeichnen(bericht: Bericht): ByteArray {
            val pdf = PdfBericht(bericht.titel, bericht.untertitel, bericht.fusszeile)
            bericht.bausteine.forEach { b ->
                when (b) {
                    is Baustein.Abschnitt -> pdf.abschnitt(b.ueberschrift)
                    is Baustein.Kennzahl -> pdf.kennzahl(b.bezeichnung, b.wert, b.hervorheben)
                    is Baustein.Hinweis -> pdf.hinweis(b.text)
                    is Baustein.Tabelle -> pdf.tabelle(b.spalten, b.x.toFloatArray())
                    is Baustein.Zeile -> pdf.zeile(b.werte, b.hervorheben)
                    Baustein.Linie -> pdf.linie()
                    is Baustein.Abstand -> pdf.abstand(b.punkte)
                    is Baustein.Unterschriften -> pdf.unterschriften(b.felder)
                }
            }
            return pdf.fertig()
        }

        private const val BREITE = 595 // A4 in Punkt
        private const val HOEHE = 842
        private const val RAND = 48f
        private const val INHALT = BREITE - 2 * RAND
        private const val ZEILE = 13.5f
    }
}
