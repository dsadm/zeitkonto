package de.dsadm.zeitkonto.ui

import androidx.lifecycle.SavedStateHandle
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.text.LinkAnnotation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenScreen
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenViewModel
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "+w411dp-h3000dp")
class EinstellungenScreenTest : ViewModelTestBasis() {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Modelle zeigen Verteilung und Status, Loeschen fragt nach`() {
        // geplantes Teilzeitmodell: Mo–Do 8:30, Fr 4:00
        val stunden: Map<DayOfWeek, Duration> =
            DayOfWeek.entries.filter { it <= DayOfWeek.THURSDAY }.associateWith { Duration.ofMinutes(510) } +
                (DayOfWeek.FRIDAY to Duration.ofHours(4))
        blockierend { konfig.speichereModell(Arbeitszeitmodell("teilzeit", LocalDate.of(2027, 1, 1), stunden)) }
        val vm = EinstellungenViewModel(SavedStateHandle(), konto, konfig, prefs, SicherungPreferences(dataStore), zeit, ids).verwaltet()
        vm.uiState.warteAuf { it.modelle.size == 2 }
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { Surface { EinstellungenScreen(state, vm, onErinnerungAn = {}) } }
        }
        compose.onNodeWithTag("grundeinrichtung").performClick()

        compose.onNodeWithText("Mo–Fr je 8:00").assertIsDisplayed()
        compose.onNodeWithText("Mo–Do je 8:30 · Fr 4:00").assertIsDisplayed()
        compose.onNodeWithText("Aktuell · seit 25.11.2026").assertIsDisplayed()
        compose.onNodeWithText("Geplant · ab 01.01.2027").assertIsDisplayed()
        compose.onNodeWithText("40:00 Std. pro Woche").assertIsDisplayed()
        compose.onNodeWithText("38:00 Std. pro Woche").assertIsDisplayed()

        // Löschen erst nach Rückfrage
        compose.onNodeWithContentDescription("Modell ab 01.01.2027 löschen").performClick()
        compose.onNode(hasText("Arbeitszeitmodell löschen?")).assertIsDisplayed()
        compose.onNodeWithTag("modell_loeschen_ok").performClick()
        assertEquals(1, vm.uiState.warteAuf { it.modelle.size == 1 }.modelle.size)
    }

    @Test
    fun `Profilsatz zeigt Werte und oeffnet beim Tippen den passenden Dialog`() {
        val vm = EinstellungenViewModel(SavedStateHandle(), konto, konfig, prefs, SicherungPreferences(dataStore), zeit, ids).verwaltet()
        vm.uiState.warteAuf { !it.laden && it.urlaub != null }
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { Surface { EinstellungenScreen(state, vm, onErinnerungAn = {}) } }
        }
        // Grundeinrichtung ist zugeklappt: Modelle und Pausenregel noch nicht sichtbar
        compose.onNodeWithText("Pausenregel").assertDoesNotExist()
        compose.onNodeWithText("Urlaub im Jahr", substring = true).assertIsDisplayed()
        // Der Link ohne Ziffern im ersten Satz ist das Bundesland → Auswahldialog
        compose.onNodeWithText("pro Woche", substring = true)
            .performFirstLinkClick { r -> (r.item as? LinkAnnotation.Clickable)?.tag?.none(Char::isDigit) == true }
        compose.onNode(hasText("Bundesland")).assertIsDisplayed()
    }

    @Test
    fun `Pausenregel nur bei aktiver Automatik`() {
        val vm = EinstellungenViewModel(SavedStateHandle(), konto, konfig, prefs, SicherungPreferences(dataStore), zeit, ids).verwaltet()
        vm.uiState.warteAuf { !it.laden && it.urlaub != null }
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { Surface { EinstellungenScreen(state, vm, onErinnerungAn = {}) } }
        }
        compose.onNodeWithTag("grundeinrichtung").performClick()
        compose.onNodeWithText("Pausenregel").assertIsDisplayed()
        compose.onNodeWithText("Automatischer Abzug").performClick()
        vm.uiState.warteAuf { it.einstellungen?.pausenRegel?.aktiv == false }
        compose.waitForIdle()
        compose.onNodeWithText("Pausenregel").assertDoesNotExist()
    }
}
