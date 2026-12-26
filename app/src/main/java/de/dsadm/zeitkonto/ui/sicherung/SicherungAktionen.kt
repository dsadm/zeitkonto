package de.dsadm.zeitkonto.ui.sicherung

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import de.dsadm.zeitkonto.data.backup.BackupEintrag

/**
 * Passwort-Eingaben nur im Arbeitsspeicher des ViewModels: Sie überstehen das Drehen, landen aber nie
 * im gesicherten Zustand der Activity und sind nach dem Ende des Prozesses weg.
 */
class PasswortFelder {
    val webDav = TextFieldState()
    val neu = TextFieldState()
    val wiederholung = TextFieldState()
    val wiederherstellung = TextFieldState()

    fun neuesPasswortLeeren() {
        neu.clearText()
        wiederholung.clearText()
    }
}

/**
 * Was der Sicherungs-Screen auslösen kann. Der Screen kennt nur [SicherungUiState] und diese
 * Aktionen – nicht das ViewModel –, sodass er sich mit festem Zustand und einer aufzeichnenden
 * Attrappe testen lässt. Datei- und Ordnerwahl laufen über die Route (Activity-Result-Launcher).
 */
interface SicherungAktionen {
    /** Eingaben der Passwort-Dialoge; siehe [PasswortFelder]. */
    val passwortFelder: PasswortFelder

    fun meldungGelesen()

    // Ziel
    fun webDavOeffnen()
    fun webDavAendern(aenderung: (WebDavFormular) -> WebDavFormular)
    fun webDavSchliessen()
    fun webDavSpeichern(passwort: String)
    fun zielEntfernen()

    // Optionen; Texteingabe meldet `false` bei ungültigem Wert
    fun setzeAutomatisch(an: Boolean)
    fun setzeVersionen(text: String): Boolean
    fun setzeAndroidAutoBackup(an: Boolean)
    fun verschluesselungDialog(offen: Boolean)
    fun verschluesselungEinrichten(passwort: String, wiederholung: String)
    fun verschluesselungEntfernen()

    // Sichern und Wiederherstellen
    fun jetztSichern()
    fun wiederherstellungOeffnen()
    fun wiederherstellungSchliessen()
    fun auswaehlen(e: BackupEintrag)
    fun passwortEingeben(passwort: String)
    fun auswahlZurueck()
    fun wiederherstellen()

    // Import aus einer anderen App
    fun fremdImportSchliessen()
    fun fremdImportBestaetigen()
}
