package de.dsadm.zeitkonto.ui

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextEquals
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
    }
}
