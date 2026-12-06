package de.dsadm.zeitkonto.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.dsadm.zeitkonto.ui.anleitung.AnleitungScreen
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenAktionen
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenScreen
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenUiState
import de.dsadm.zeitkonto.ui.einstellungen.ModellFormular
import de.dsadm.zeitkonto.ui.einstellungen.ModellZeile
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** Zeichnet auf, welche Aktion der Screen auslöst. */
class AufzeichnendeEinstellungen : EinstellungenAktionen {
    val aufrufe = mutableListOf<String>()
    private fun merke(aufruf: String) = aufrufe.add(aufruf)

    override fun setzeBundesland(b: Bundesland) { merke("bundesland $b") }
    override fun setzeRegional(r: RegionaleFeiertage) { merke("regional") }
    override fun setzeSondertagregel(r: Sondertagregel) { merke("sondertage $r") }
    override fun setzePausenautomatik(an: Boolean) { merke("pausenautomatik $an") }
    override fun setzePausenstufen(ab1: String, pause1: String, ab2: String, pause2: String) = merke("pausenstufen")
    override fun setzeMaxArbeitszeit(text: String) = merke("max $text")
    override fun setzeStartsaldo(text: String) = merke("startsaldo $text")
    override fun setzeObergrenze(text: String) = merke("obergrenze $text")
    override fun setzeStichtag(datum: LocalDate) { merke("stichtag $datum") }
    override fun setzeUrlaubsanspruch(text: String) = merke("anspruch $text")
    override fun setzeEintritt(datum: LocalDate?) { merke("eintritt $datum") }
    override fun setzeVerfall(datum: LocalDate) { merke("verfall $datum") }
    override fun setzeVorlauf(text: String) = merke("vorlauf $text")
    override fun vorjahr() { merke("vorjahr") }
    override fun folgejahr() { merke("folgejahr") }
    override fun setzeJahresanspruch(text: String) = merke("jahresanspruch $text")
    override fun setzeJahresuebertrag(text: String) = merke("uebertrag $text")
    override fun setzeBereitsGenommen(text: String) = merke("genommen $text")
    override fun setzeErinnerungAktiv(an: Boolean) { merke("erinnerung $an") }
    override fun setzeEintragErinnerungAktiv(an: Boolean) { merke("eintragErinnerung $an") }
    override fun setzeAppSperre(an: Boolean) { merke("sperre $an") }
    override fun setzeErinnerungUhrzeit(uhrzeit: LocalTime) { merke("uhrzeit $uhrzeit") }
    override fun neuesModell() { merke("neuesModell") }
    override fun modellFormularAendern(aenderung: (ModellFormular) -> ModellFormular) { merke("modellAendern") }
    override fun modellFormularSchliessen() { merke("modellSchliessen") }
    override fun modellSpeichern() { merke("modellSpeichern") }
    override fun modellLoeschen(id: String) { merke("modellLoeschen $id") }
}

/** Der Einstellungen-Screen mit festem Zustand – ohne Datenbank, DataStore und ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "+w411dp-h3000dp")
class EinstellungenAktionenTest {
    @get:Rule
    val compose = createComposeRule()

    private val modell = Arbeitszeitmodell.gleichverteilt(
        "m", LocalDate.of(2026, 1, 1), Duration.ofHours(40),
        setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
    )
    private val state = EinstellungenUiState(
        laden = false,
        einstellungen = Einstellungen(stichtag = LocalDate.of(2026, 1, 1)),
        modelle = listOf(ModellZeile(modell, aktuell = true)),
        jahr = 2026,
    )

    @Test
    fun `Schalter und Knoepfe loesen die passende Aktion aus`() {
        val aktionen = AufzeichnendeEinstellungen()
        compose.setContent { ZeitkontoTheme { Surface { EinstellungenScreen(state, aktionen, onErinnerungAn = {}) } } }

        compose.onNodeWithTag("grundeinrichtung").performClick()
        compose.onNodeWithText("Pausen automatisch abziehen").performClick()
        compose.onNodeWithTag("neues_modell").performClick()
        compose.runOnIdle {
            assertThat(aktionen.aufrufe).containsExactly("pausenautomatik false", "neuesModell").inOrder()
        }
    }

    @Test
    fun `Ueber zeigt Spruch und Entwickler, Anleitung oeffnet sich`() {
        var anleitung = 0
        compose.setContent {
            ZeitkontoTheme { Surface { EinstellungenScreen(state, AufzeichnendeEinstellungen(), onErinnerungAn = {}, onAnleitung = { anleitung++ }) } }
        }
        compose.onNodeWithText("Wer hat an der Uhr gedreht?", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Entwickelt von dsadm").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("zur_anleitung").performScrollTo().performClick()
        compose.runOnIdle { assertThat(anleitung).isEqualTo(1) }
    }

    @Test
    fun `Anleitung zeigt alle Kapitel`() {
        compose.setContent { ZeitkontoTheme { Surface { AnleitungScreen() } } }
        listOf("Stempeln", "Pausen", "Zeitkonto und Gleittage", "Urlaub und Abwesenheiten", "Korrigieren", "Sicherung und Export", "Deine Daten")
            .forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }
}
