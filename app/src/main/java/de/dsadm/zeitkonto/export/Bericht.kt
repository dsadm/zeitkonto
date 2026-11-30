package de.dsadm.zeitkonto.export

import android.content.Context
import androidx.annotation.StringRes

/**
 * Inhalt eines PDF-Berichts, unabhängig vom Zeichnen: Titel, Untertitel, Fußzeile und eine Folge
 * von Bausteinen. [Berichte] baut ihn, [PdfBericht.zeichnen] macht daraus ein A4-PDF.
 */
data class Bericht(
    val titel: String,
    val untertitel: String,
    val fusszeile: String,
    val bausteine: List<Baustein>,
)

sealed interface Baustein {
    data class Abschnitt(val ueberschrift: String) : Baustein
    data class Kennzahl(val bezeichnung: String, val wert: String, val hervorheben: Boolean = false) : Baustein
    data class Hinweis(val text: String) : Baustein

    /** Beginnt eine Tabelle; [x] sind die Spaltenanfänge relativ zum linken Rand. Es folgen [Zeile]n. */
    data class Tabelle(val spalten: List<String>, val x: List<Float>) : Baustein {
        init {
            require(spalten.size == x.size)
        }
    }

    data class Zeile(val werte: List<String>, val hervorheben: Boolean = false) : Baustein
    data object Linie : Baustein
    data class Abstand(val punkte: Float) : Baustein
    data class Unterschriften(val felder: List<String>) : Baustein
}

/** Texte aus den App-Ressourcen; in Tests ersetzbar. */
fun interface Texte {
    fun text(@StringRes id: Int, vararg args: Any): String
}

class AndroidTexte(private val context: Context) : Texte {
    override fun text(id: Int, vararg args: Any): String = context.resources.getString(id, *args)
}
