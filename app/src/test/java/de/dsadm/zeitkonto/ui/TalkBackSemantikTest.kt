package de.dsadm.zeitkonto.ui

import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performImeAction
import java.time.DayOfWeek
import de.dsadm.zeitkonto.ui.common.vorgelesenAls
import de.dsadm.zeitkonto.ui.common.mitGesprochenemFolgetag
import de.dsadm.zeitkonto.ui.common.WochentagAuswahl
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.AuswahlDialog
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.Schalter
import de.dsadm.zeitkonto.ui.common.SchalterZeile
import de.dsadm.zeitkonto.ui.common.TextDialog
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import de.dsadm.zeitkonto.ui.urlaub.AbwesenheitsBlock
import de.dsadm.zeitkonto.ui.urlaub.UrlaubAktionen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubScreen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Was TalkBack sieht: Zeilen als Einheit mit Zustand, Überschriften, eindeutige Beschriftungen, angesagte Fehler. */
@RunWith(RobolectricTestRunner::class)
class TalkBackSemantikTest {
    @get:Rule
    val compose = createComposeRule()

    private fun hatRolle(rolle: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, rolle)

    @Test
    fun `Schalterzeile ist ein einziges Ziel mit Rolle, Titel und Zustand`() {
        var an by mutableStateOf(false)
        compose.setContent { ZeitkontoTheme { Schalter(R.string.einst_app_sperre, "Aus", an) { an = it } } }
        // Nur ein Tippziel (früher Zeile und Schalter getrennt)
        compose.onAllNodes(hasClickAction()).assertCountEquals(1)
        val zeile = compose.onNode(hasClickAction())
        zeile.assert(isToggleable()).assert(hatRolle(Role.Switch)).assert(hasText("Aus")).assertIsOff()
        zeile.performClick()
        zeile.assertIsOn()
        assertThat(an).isTrue()
    }

    @Test
    fun `Schalter einer Zeile mit Details traegt den Titel`() {
        compose.setContent {
            ZeitkontoTheme { SchalterZeile(R.string.einst_erinnerung, "Täglich um 20:00", true, onAendern = {}, onClick = {}) }
        }
        compose.onNode(isToggleable()).assert(hasContentDescription("Erinnerung", substring = true)).assertIsOn()
    }

    @Test
    fun `Auswahlzeilen sind Einheiten mit Auswahlzustand`() {
        compose.setContent {
            ZeitkontoTheme { AuswahlDialog("Bundesland", listOf("Bayern", "Berlin"), "Berlin", { it }, {}, {}) }
        }
        compose.onNodeWithText("Berlin").assertIsSelected().assert(hatRolle(Role.RadioButton)).assert(hasClickAction())
        compose.onNodeWithText("Bayern").assertIsNotSelected().assert(hatRolle(Role.RadioButton))
        // Zwei Optionen plus „Abbrechen“ – der Radioknopf ist kein eigenes Ziel
        compose.onAllNodes(hasClickAction()).assertCountEquals(3)
    }

    @Test
    fun `Abschnittsueberschriften sind als Ueberschrift markiert`() {
        compose.setContent { ZeitkontoTheme { Column { Abschnitt("Buchungen") } } }
        compose.onNodeWithTag("abschnitt").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun `Loeschen und Eintragen nennen, worum es geht`() {
        val von = LocalDate.of(2026, 11, 16)
        val bis = LocalDate.of(2026, 11, 18)
        val block = AbwesenheitsBlock(
            schluessel = "b1", istBlock = true, typ = AbwesenheitsTyp.URLAUB, umfang = Umfang.GANZ, von = von, bis = bis,
            anzahlTage = 3, urlaubstage = 3.0, notiz = null, inZukunft = false,
        )
        val konto = UrlaubsKonto(
            jahr = 2026, anspruch = 30.0, uebertrag = 0.0, verfallsdatum = LocalDate.of(2026, 3, 31),
            verfallen = 0.0, genommen = 3.0, geplant = 0.0, verfallDroht = false,
        )
        compose.setContent {
            ZeitkontoTheme { UrlaubScreen(UrlaubUiState(laden = false, jahr = 2026, konto = konto, bloecke = listOf(block)), UrlaubAktionen()) }
        }
        val loeschen = hasContentDescription("Urlaub ${Formatierung.zeitraum(von, bis)} löschen")
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(loeschen)
        compose.onNode(loeschen).assertExists()
        compose.onNodeWithTag("eintragen").assert(hasContentDescription("Abwesenheit eintragen"))
    }

    @Test
    fun `Fehler im Eingabedialog wird angesagt`() {
        compose.setContent {
            ZeitkontoTheme { TextDialog("Anspruch", "", fehlertext = "Bitte eine Zahl eingeben", onSpeichern = { false }, onSchliessen = {}) }
        }
        compose.onAllNodesWithText("Bitte eine Zahl eingeben", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithTag("texteingabe").performTextInput("x")
        compose.onNodeWithTag("text_ok").performClick()
        compose.onNode(hasText("Bitte eine Zahl eingeben"), useUnmergedTree = true)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
    }

    @Test
    fun `Wochentag-Chips nennen den vollen Namen`() {
        compose.setContent { ZeitkontoTheme { WochentagAuswahl(setOf(DayOfWeek.MONDAY), {}) } }
        compose.onNodeWithTag("tag_MONDAY").assert(hasContentDescription("Montag")).assertIsSelected()
    }

    @Test
    fun `Folgetag wird als Wort vorgelesen, ein Saldo nicht veraendert`() {
        compose.setContent {
            ZeitkontoTheme {
                val zeitraum = "22:00 – 06:00 (+1)"
                Column {
                    Text(zeitraum, Modifier.vorgelesenAls(zeitraum, mitGesprochenemFolgetag(zeitraum)))
                    Text(mitGesprochenemFolgetag("+1:00"))
                }
            }
        }
        compose.onNodeWithText("22:00 – 06:00 (Folgetag)").assertExists()
        compose.onAllNodesWithText("(+1)", substring = true).assertCountEquals(0)
        compose.onNodeWithText("+1:00").assertExists()
    }

    @Test
    fun `Fertig auf der Tastatur speichert den Eingabedialog`() {
        var gespeichert: String? = null
        // Wie in der App: Schließen entfernt den Dialog (sonst blinkt der Cursor endlos und Compose wird nie idle)
        var offen by mutableStateOf(true)
        compose.setContent {
            ZeitkontoTheme {
                if (offen) TextDialog("Anspruch", "30", fehlertext = "Fehler", onSpeichern = { gespeichert = it; true }, onSchliessen = { offen = false })
            }
        }
        compose.onNodeWithTag("texteingabe").performTextReplacement("28")
        compose.onNodeWithTag("texteingabe").performImeAction()
        compose.waitForIdle()
        assertThat(gespeichert).isEqualTo("28")
        assertThat(offen).isFalse()
    }
}
