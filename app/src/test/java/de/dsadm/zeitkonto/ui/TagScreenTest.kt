package de.dsadm.zeitkonto.ui

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.tag.TagScreen
import de.dsadm.zeitkonto.ui.tag.TagViewModel
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TagScreenTest : ViewModelTestBasis() {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Buchung wird ueber den Editor geloescht, mit Rueckfrage`() {
        zeit.aktuell = um(26, 9)
        blockierend { buchungen.speichern(Zeitbuchung("a1", um(25, 8), um(25, 16, 30), BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = TagViewModel(SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-25")), konto, buchungen, abwesenheiten, konfig, zeit, ids)
            .verwaltet()
        vm.uiState.warteAuf { !it.laden && it.buchungen.size == 1 }
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { TagScreen(state, vm) }
        }
        compose.onNodeWithTag("ist").assertTextEquals("8:00")
        compose.onNodeWithTag("saldo").assertExists()
        compose.onNodeWithTag("buchung_a1").performClick()
        compose.onNodeWithTag("editor_loeschen").performClick()
        compose.onNodeWithTag("loeschen_ok").performClick()
        assertThat(vm.uiState.warteAuf { it.buchungen.isEmpty() }.buchungen).isEmpty()
        compose.onNodeWithTag("editor_loeschen").assertDoesNotExist()
    }

    @Test
    fun `Abbrechen der Loeschrueckfrage behaelt den Editor mit den Eingaben`() {
        zeit.aktuell = um(26, 9)
        blockierend { buchungen.speichern(Zeitbuchung("a1", um(25, 8), um(25, 16, 30), BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = TagViewModel(SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-25")), konto, buchungen, abwesenheiten, konfig, zeit, ids)
            .verwaltet()
        vm.uiState.warteAuf { !it.laden && it.buchungen.size == 1 }
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { TagScreen(state, vm) }
        }
        compose.onNodeWithTag("buchung_a1").performClick()
        compose.runOnIdle { vm.editorAendern { it.copy(notiz = "Kunde") } }
        compose.onNodeWithTag("editor_loeschen").performClick()
        compose.onNodeWithTag("loeschen_abbrechen").performClick()
        compose.onNodeWithTag("editor_loeschen").assertExists()
        val s = vm.uiState.warteAuf { it.loeschen == null }
        assertThat(s.editor?.notiz).isEqualTo("Kunde")
        assertThat(s.buchungen).hasSize(1)
    }

    @Test
    fun `Hinzufuegen-Knoepfe nennen fuer TalkBack die Handlung`() {
        val vm = TagViewModel(SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-25")), konto, buchungen, abwesenheiten, konfig, zeit, ids)
            .verwaltet()
        val state = vm.uiState.warteAuf { !it.laden }
        compose.setContent { ZeitkontoTheme { TagScreen(state, vm) } }
        compose.onNodeWithTag("neu_arbeit").assert(hasContentDescription("Arbeitszeit hinzufügen"))
        compose.onNodeWithTag("neu_pause").assert(hasContentDescription("Pause hinzufügen"))
        compose.onNodeWithTag("neu_abwesenheit").assert(hasContentDescription("Abwesenheit eintragen"))
    }

    @Test
    fun `Heute zeigt die Tagesansicht waehrend der Arbeit die Restzeit statt eines roten Minus`() {
        zeit.aktuell = um(25, 11, 30)
        blockierend { buchungen.speichern(Zeitbuchung("a1", um(25, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = TagViewModel(SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-25")), konto, buchungen, abwesenheiten, konfig, zeit, ids)
            .verwaltet()
        val s = vm.uiState.warteAuf { !it.laden && it.buchungen.size == 1 }
        assertThat(s.laeuftNoch).isTrue()
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { TagScreen(state, vm) }
        }
        compose.onNode(hasText("4:30") and hasAnyAncestor(hasTestTag("noch_offen")), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("saldo").assertDoesNotExist()
    }

    @Test
    fun `Nach dem Gehen wertet die Tagesansicht das Minus`() {
        zeit.aktuell = um(25, 13)
        blockierend { buchungen.speichern(Zeitbuchung("a1", um(25, 8), um(25, 12), BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = TagViewModel(SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-25")), konto, buchungen, abwesenheiten, konfig, zeit, ids)
            .verwaltet()
        assertThat(vm.uiState.warteAuf { !it.laden && it.buchungen.size == 1 }.laeuftNoch).isFalse()
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { TagScreen(state, vm) }
        }
        compose.onNode(hasText("−4:00") and hasAnyAncestor(hasTestTag("saldo")), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("noch_offen").assertDoesNotExist()
    }
}
