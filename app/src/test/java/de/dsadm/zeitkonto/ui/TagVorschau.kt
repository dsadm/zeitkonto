package de.dsadm.zeitkonto.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.SavedStateHandle
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.tag.TagScreen
import de.dsadm.zeitkonto.ui.tag.TagViewModel
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Vorschaubild der Tagesansicht mit Beispielbuchungen (nur mit ZK_VORSCHAU, sonst übersprungen). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h891dp-xxhdpi")
class TagVorschau : ViewModelTestBasis() {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)

    private fun bild(name: String, dunkel: Boolean) {
        assumeTrue(ziel != null)
        zeit.aktuell = um(26, 9) // 25.11. = Stichtag, also vergangen und gewertet
        blockierend {
            buchungen.speichern(Zeitbuchung("a1", um(25, 7, 35), um(25, 11, 50), BERLIN, BuchungsTyp.ARBEIT))
            buchungen.speichern(Zeitbuchung("p1", um(25, 11, 50), um(25, 12, 20), BERLIN, BuchungsTyp.PAUSE))
            buchungen.speichern(Zeitbuchung("a2", um(25, 12, 20), um(25, 16, 45), BERLIN, BuchungsTyp.ARBEIT, "Kundentermin"))
        }
        val vm = TagViewModel(SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-25")), konto, buchungen, abwesenheiten, konfig, zeit, ids)
            .verwaltet()
        val state = vm.uiState.warteAuf { !it.laden && it.buchungen.size == 3 }
        compose.setContent {
            ZeitkontoTheme(dunkel = dunkel) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { TagScreen(state, vm) }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun hell() = bild("tag-hell", false)

    @Test
    fun dunkel() = bild("tag-dunkel", true)
}
