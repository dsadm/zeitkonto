package de.dsadm.zeitkonto.ui

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import de.dsadm.zeitkonto.R
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import de.dsadm.zeitkonto.ui.anleitung.AnleitungScreen
import de.dsadm.zeitkonto.ui.common.ModellEingabe
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.ZielTyp
import java.time.Instant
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
        compose.onNodeWithText("Automatischer Abzug").performClick()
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
    fun `Untertitel zeigen den Zustand, Erinnerungszeile oeffnet die Uhrzeit`() {
        val aktionen = AufzeichnendeEinstellungen()
        compose.setContent { ZeitkontoTheme { Surface { EinstellungenScreen(state, aktionen, onErinnerungAn = {}) } } }

        // ohne Sicherungsziel steht der Hinweis darauf, Export hat keinen Untertitel
        compose.onNodeWithText("Kein Sicherungsziel eingerichtet").assertIsDisplayed()
        compose.onNodeWithText("Homeoffice", substring = true).assertDoesNotExist()
        // Schalter aus → „Aus“ statt Beschreibung; Erklärung im Footer
        compose.onNodeWithText("Ausstempel-Erinnerung").assertIsDisplayed()
        compose.onNodeWithText("stempeln Widget und Kachel weiter", substring = true).assertIsDisplayed()
        // links tippen öffnet die Uhrzeit, ohne den Schalter umzulegen
        compose.onNodeWithTag("erinnerung").performClick()
        compose.onNodeWithText("Uhrzeit der Erinnerung").assertIsDisplayed()
        compose.runOnIdle { assertThat(aktionen.aufrufe).isEmpty() }
    }

    @Test
    fun `Sicherung zeigt Ziel und letzte Sicherung, Fehler hat Vorrang`() {
        val gesichert = state.copy(
            sicherung = SicherungKonfig(zielTyp = ZielTyp.WEBDAV, webdavUrl = "https://dav.example", letzteSicherung = Instant.parse("2026-12-01T08:00:00Z")),
        )
        var aktuell by mutableStateOf(gesichert)
        compose.setContent { ZeitkontoTheme { Surface { EinstellungenScreen(aktuell, AufzeichnendeEinstellungen(), onErinnerungAn = {}) } } }
        compose.onNodeWithText("WebDAV · zuletzt 01.12.2026", substring = true).assertIsDisplayed()

        aktuell = gesichert.copy(sicherung = gesichert.sicherung.copy(letzterFehler = "Zeitüberschreitung"))
        compose.onNodeWithText("Letzte Sicherung fehlgeschlagen").assertIsDisplayed()
    }

    private fun t(id: Int) = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

    @Test
    fun `Pausenabzug und regionale Feiertage zeigen ihren Zustand, die Erklaerung steht darunter`() {
        val bayern = state.copy(
            einstellungen = state.einstellungen!!.copy(
                bundesland = Bundesland.BAYERN,
                regionaleFeiertage = RegionaleFeiertage(mariaeHimmelfahrtBayern = true, augsburgerFriedensfest = false),
            ),
        )
        compose.setContent { ZeitkontoTheme { Surface { EinstellungenScreen(bayern, AufzeichnendeEinstellungen(), onErinnerungAn = {}) } } }
        compose.onNodeWithTag("grundeinrichtung").performClick()
        compose.onNodeWithText(t(R.string.zustand_an)).assertIsDisplayed()
        compose.onNodeWithText(t(R.string.einst_fuss_pausen)).assertIsDisplayed()
        compose.onNodeWithText(t(R.string.regional_arbeitsfrei)).assertIsDisplayed()
        compose.onNodeWithText(t(R.string.regional_arbeitstag)).assertIsDisplayed()
        compose.onNodeWithText(t(R.string.regional_fuss_bayern)).assertIsDisplayed()
    }

    @Test
    fun `Blockierte Benachrichtigungen - Hinweis statt Uhrzeit, Tippen fuehrt zu den Einstellungen`() {
        val aktionen = AufzeichnendeEinstellungen()
        var erlauben = 0
        var blockiert by mutableStateOf(true)
        val an = state.copy(app = state.app.copy(erinnerungAktiv = true, eintragErinnerungAktiv = true))
        compose.setContent {
            ZeitkontoTheme {
                Surface {
                    EinstellungenScreen(an, aktionen, onErinnerungAn = {}, benachrichtigungenBlockiert = blockiert, onBenachrichtigungenErlauben = { erlauben++ })
                }
            }
        }
        val hinweis = t(R.string.einst_benachrichtigungen_blockiert)
        compose.onAllNodesWithText(hinweis).assertCountEquals(2)
        compose.onNodeWithText("20:00", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("erinnerung").performClick()
        compose.onNodeWithTag("eintrag_erinnerung").performClick()
        compose.runOnIdle {
            assertThat(erlauben).isEqualTo(2)
            assertThat(aktionen.aufrufe).isEmpty()
        }

        // Nach dem Erlauben (Rückkehr in die App) verschwindet der Hinweis
        blockiert = false
        compose.onNodeWithText(hinweis).assertDoesNotExist()
        compose.onNodeWithText("20:00", substring = true).assertIsDisplayed()
    }

    @Test
    fun `Ausgeschaltete Erinnerungen zeigen keinen Hinweis, auch wenn blockiert`() {
        compose.setContent {
            val aus = state.copy(app = state.app.copy(erinnerungAktiv = false, eintragErinnerungAktiv = false))
            ZeitkontoTheme { Surface { EinstellungenScreen(aus, AufzeichnendeEinstellungen(), onErinnerungAn = {}, benachrichtigungenBlockiert = true) } }
        }
        compose.onNodeWithText(t(R.string.einst_benachrichtigungen_blockiert)).assertDoesNotExist()
    }

    @Test
    fun `Pausenregel bearbeitet man im Vollbild-Dialog`() {
        val aktionen = AufzeichnendeEinstellungen()
        compose.setContent { ZeitkontoTheme { Surface { EinstellungenScreen(state, aktionen, onErinnerungAn = {}) } } }
        compose.onNodeWithTag("grundeinrichtung").performClick()
        compose.onNodeWithText("Pausenregel").performClick()

        compose.onNodeWithTag("vollbild_dialog").assertIsDisplayed()
        compose.onNodeWithTag("pausenstufen_speichern").performClick()
        compose.onNodeWithTag("vollbild_dialog").assertDoesNotExist()
        compose.runOnIdle { assertThat(aktionen.aufrufe).contains("pausenstufen") }
    }

    @Test
    fun `Pausenregel - ohne Aenderung sofort zu, nach Aenderung erst nach Rueckfrage`() {
        val aktionen = AufzeichnendeEinstellungen()
        compose.setContent { ZeitkontoTheme { Surface { EinstellungenScreen(state, aktionen, onErinnerungAn = {}) } } }
        compose.onNodeWithTag("grundeinrichtung").performClick()
        compose.onNodeWithText("Pausenregel").performClick()
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        compose.onNodeWithTag("vollbild_dialog").assertDoesNotExist()

        compose.onNodeWithText("Pausenregel").performClick()
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("45")
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        compose.onNodeWithTag("verwerfen").assertIsDisplayed()
        compose.onNodeWithTag("weiter_bearbeiten").performClick()
        compose.onNodeWithTag("vollbild_dialog").assertIsDisplayed()
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        compose.onNodeWithTag("verwerfen").performClick()
        compose.onNodeWithTag("vollbild_dialog").assertDoesNotExist()
        compose.runOnIdle { assertThat(aktionen.aufrufe).doesNotContain("pausenstufen") }
    }

    @Test
    fun `Neues Modell im Vollbild-Dialog schliessen und speichern`() {
        val aktionen = AufzeichnendeEinstellungen()
        val mitFormular = state.copy(modellFormular = ModellFormular(LocalDate.of(2027, 1, 1), ModellEingabe()))
        compose.setContent { ZeitkontoTheme { Surface { EinstellungenScreen(mitFormular, aktionen, onErinnerungAn = {}) } } }

        compose.onNodeWithTag("vollbild_dialog").assertIsDisplayed()
        compose.onNodeWithText("Wochenstunden", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        compose.onNodeWithTag("modell_speichern").performClick()
        compose.runOnIdle { assertThat(aktionen.aufrufe).containsExactly("modellSchliessen", "modellSpeichern").inOrder() }
    }

    @Test
    fun `Anleitung zeigt alle Kapitel`() {
        compose.setContent { ZeitkontoTheme { Surface { AnleitungScreen() } } }
        listOf("Stempeln", "Pausen", "Zeitkonto und Gleittage", "Urlaub und Abwesenheiten", "Korrigieren", "Sicherung und Export", "Deine Daten")
            .forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }
}
