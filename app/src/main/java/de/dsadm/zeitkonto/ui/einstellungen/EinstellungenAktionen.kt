package de.dsadm.zeitkonto.ui.einstellungen

import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import java.time.LocalDate
import java.time.LocalTime

/**
 * Was der Einstellungen-Screen auslösen kann. Der Screen kennt nur [EinstellungenUiState] und
 * diese Aktionen – nicht das ViewModel –, sodass er sich mit festem Zustand und einer
 * aufzeichnenden Attrappe testen lässt. Aktionen mit Texteingabe melden `false` bei
 * ungültiger Eingabe (der Dialog bleibt dann offen).
 */
interface EinstellungenAktionen {
    // Feiertage
    fun setzeBundesland(b: Bundesland)
    fun setzeRegional(r: RegionaleFeiertage)
    fun setzeSondertagregel(r: Sondertagregel)

    // Arbeitszeit und Pausen
    fun setzePausenautomatik(an: Boolean)
    fun setzePausenstufen(ab1: String, pause1: String, ab2: String, pause2: String): Boolean
    fun setzeMaxArbeitszeit(text: String): Boolean

    // Zeitkonto
    fun setzeStartsaldo(text: String): Boolean
    fun setzeObergrenze(text: String): Boolean
    fun setzeStichtag(datum: LocalDate)

    // Urlaub
    fun setzeUrlaubsanspruch(text: String): Boolean
    fun setzeEintritt(datum: LocalDate?)
    fun setzeVerfall(datum: LocalDate)
    fun setzeVorlauf(text: String): Boolean
    fun vorjahr()
    fun folgejahr()
    fun setzeJahresanspruch(text: String): Boolean
    fun setzeJahresuebertrag(text: String): Boolean
    fun setzeBereitsGenommen(text: String): Boolean

    // Erinnerung und Sperre
    fun setzeErinnerungAktiv(an: Boolean)
    fun setzeEintragErinnerungAktiv(an: Boolean)
    fun setzeAppSperre(an: Boolean)
    fun setzeErinnerungUhrzeit(uhrzeit: LocalTime)

    // Arbeitszeitmodelle
    fun neuesModell()
    fun modellFormularAendern(aenderung: (ModellFormular) -> ModellFormular)
    fun modellFormularSchliessen()
    fun modellSpeichern()
    fun modellLoeschen(id: String)
}
