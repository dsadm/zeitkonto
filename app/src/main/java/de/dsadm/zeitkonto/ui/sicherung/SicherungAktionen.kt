package de.dsadm.zeitkonto.ui.sicherung

import de.dsadm.zeitkonto.data.backup.BackupEintrag

/**
 * Was der Sicherungs-Screen auslösen kann. Der Screen kennt nur [SicherungUiState] und diese
 * Aktionen – nicht das ViewModel –, sodass er sich mit festem Zustand und einer aufzeichnenden
 * Attrappe testen lässt. Datei- und Ordnerwahl laufen über die Route (Activity-Result-Launcher).
 */
interface SicherungAktionen {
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
