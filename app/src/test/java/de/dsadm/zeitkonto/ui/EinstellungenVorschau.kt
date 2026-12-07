package de.dsadm.zeitkonto.ui

import androidx.lifecycle.SavedStateHandle
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenScreen
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenViewModel
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Vorschaubild des kompletten Einstellungen-Screens (nur mit ZK_VORSCHAU, sonst übersprungen). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h2400dp-xxhdpi")
class EinstellungenVorschau : ViewModelTestBasis() {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)

    private fun bild(name: String, dunkel: Boolean) {
        assumeTrue(ziel != null)
        val vm = EinstellungenViewModel(SavedStateHandle(), konto, konfig, prefs, SicherungPreferences(dataStore), zeit, ids).verwaltet()
        val state = vm.uiState.warteAuf { !it.laden && it.urlaub != null }
        compose.setContent {
            ZeitkontoTheme(dunkel = dunkel) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    EinstellungenScreen(state, vm, onErinnerungAn = {})
                }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun hell() = bild("einstellungen-hell", false)

    @Test
    fun dunkel() = bild("einstellungen-dunkel", true)
}
