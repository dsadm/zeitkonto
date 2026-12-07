package de.dsadm.zeitkonto.ui

import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.sicherung.SicherungScreen
import de.dsadm.zeitkonto.ui.sicherung.SicherungViewModel
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Sicherungs-Screen mit echtem ViewModel: Status, Ziele, Dialoge und der Wiederherstellungsablauf.
 * Der WebDAV-Dialog fehlt hier: Ein wertbasiertes OutlinedTextField in einem AlertDialog wird unter Robolectric
 * nie „idle“ (auch ein minimales Beispiel ohne App-Code). Sein Verhalten prüft [SicherungViewModelTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "+w411dp-h3000dp")
class SicherungScreenTest : SicherungTestBasis() {
    @get:Rule
    val compose = createComposeRule()

    private fun t(@StringRes id: Int, vararg args: Any) = context.getString(id, *args)

    private fun zeigen(vm: SicherungViewModel, onOrdner: () -> Unit = {}) {
        vm.uiState.warteAuf { !it.laden }
        compose.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            ZeitkontoTheme { Surface { SicherungScreen(state, vm, onOrdnerWaehlen = onOrdner) } }
        }
    }

    @Test
    fun `Ohne Ziel - Hinweis, Sichern gesperrt, Ordnerwahl wird ausgeloest`() {
        var ordnerGewaehlt = false
        zeigen(vm(), onOrdner = { ordnerGewaehlt = true })
        compose.onNodeWithText(t(R.string.sich_noch_keine_lang)).assertIsDisplayed()
        compose.onNodeWithText(t(R.string.sich_kein_ziel)).assertIsDisplayed()
        compose.onNodeWithTag("jetzt_sichern").assertIsNotEnabled()
        compose.onNodeWithTag("ordner").performClick()
        assertThat(ordnerGewaehlt).isTrue()
    }

    @Test
    fun `Mit Ziel sichern zeigt Erfolg und den Zeitpunkt`() {
        zielEinrichten()
        buchung("a")
        val vm = vm()
        zeigen(vm)
        compose.onNodeWithText(t(R.string.sich_ziel_ordner, "Test")).assertIsDisplayed()
        compose.onNodeWithTag("jetzt_sichern").performClick()
        compose.waitUntil(10_000) { vm.uiState.value.konfig.letzteSicherung != null && vm.uiState.value.meldung != null }
        compose.onNodeWithTag("meldung").assertIsDisplayed()
        compose.onNodeWithText(t(R.string.sich_noch_keine_lang)).assertDoesNotExist()
    }

    @Test
    fun `Ziel entfernen - Bestaetigung heisst Entfernen`() {
        zielEinrichten()
        zeigen(vm())
        compose.onNodeWithText(t(R.string.sich_ziel_entfernen)).performClick()
        compose.onNodeWithText(t(R.string.ok)).assertDoesNotExist()
        compose.onNodeWithText(t(R.string.sich_ziel_entfernen_ok)).performClick()
        // Entfernen läuft asynchron über den Speicher – erst auf den neuen Zustand warten
        compose.waitUntil(10_000) { compose.onAllNodesWithText(t(R.string.sich_kein_ziel)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(t(R.string.sich_kein_ziel)).assertIsDisplayed()
    }

    @Test
    fun `Verschluesselung - zu kurzes Passwort wird im Dialog gemeldet`() {
        zeigen(vm())
        compose.onNodeWithText(t(R.string.sich_verschluesseln)).performClick()
        compose.onNodeWithTag("passwort_${R.string.sich_passwort}").performTextInput("kurz")
        compose.onNodeWithTag("passwort_${R.string.sich_passwort_wiederholen}").performTextInput("kurz")
        compose.onNodeWithText(t(R.string.speichern)).performClick()
        compose.onNodeWithText(t(R.string.sich_fehler_passwort_kurz)).assertIsDisplayed()
    }

    @Test
    fun `Wiederherstellen mit Passwort - falsch, richtig, Vorschau, bestaetigen`() {
        zielEinrichten()
        buchung("x")
        val name = fremdeVerschluesselteSicherung("anderes-geraet")
        blockierend { buchungen.loeschen("x") }
        val vm = vm()
        zeigen(vm)

        compose.onNodeWithTag("wiederherstellen").performClick()
        compose.waitUntil(10_000) { vm.uiState.value.wiederherstellung?.liste != null }
        compose.onNodeWithTag("backup_$name").performClick()
        compose.waitUntil(10_000) { vm.uiState.value.wiederherstellung?.passwortNoetig == true }
        compose.onNodeWithText(t(R.string.sich_passwort_noetig)).assertIsDisplayed()

        compose.onNodeWithTag("passwort_${R.string.sich_passwort}").performTextInput("falsch")
        compose.onNodeWithText(t(R.string.ok)).performClick()
        compose.waitUntil(10_000) { vm.uiState.value.wiederherstellung?.fehler != null }
        compose.onNodeWithText(t(R.string.sich_fehler_falsches_passwort)).assertIsDisplayed()

        compose.onNodeWithTag("passwort_${R.string.sich_passwort}").performTextReplacement("anderes-geraet")
        compose.onNodeWithText(t(R.string.ok)).performClick()
        compose.waitUntil(10_000) { vm.uiState.value.wiederherstellung?.vorschau != null }
        compose.onNodeWithText(t(R.string.sich_vorschau_warnung)).assertIsDisplayed()
        compose.onNodeWithTag("bestaetigen").performClick()
        compose.waitUntil(10_000) { vm.uiState.value.meldung != null }
        compose.onNodeWithText(t(R.string.sich_meldung_wiederhergestellt)).assertIsDisplayed()
        assertThat(runBlocking { db.zeitbuchungDao().alleRoh() }.single { it.id == "x" }.deletedAt).isNull()
    }
}
