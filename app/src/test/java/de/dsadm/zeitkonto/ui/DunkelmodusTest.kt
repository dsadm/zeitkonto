package de.dsadm.zeitkonto.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungAktionen
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungScreen
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungUiState
import de.dsadm.zeitkonto.ui.navigation.ZeitkontoApp
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Dunkles Design auf den Seiten ohne eigenes Scaffold (Einrichtung, Lesefehler): Die App wird so
 * gezeigt wie in der MainActivity, ohne zusätzliche Surface im Test.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h891dp-xxhdpi")
class DunkelmodusTest {
    @get:Rule
    val compose = createComposeRule()

    private fun zeige(zustand: AppZustand) {
        compose.setContent {
            ZeitkontoTheme(dunkel = true) {
                ZeitkontoApp(
                    zustand, vergessen = null, onVergessenBeenden = {}, onVergessenSpaeter = {},
                    // Ohne Hilt: der Screen mit festem Zustand statt der Route
                    einrichtung = { EinrichtungScreen(EinrichtungUiState(laden = false), EinrichtungAktionen()) },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun pruefeHellAufDunkel(titel: String, datei: String) {
        val seite = compose.onRoot().captureToImage().asAndroidBitmap()
        System.getenv("ZK_VORSCHAU")?.let { ziel ->
            File(ziel).mkdirs()
            File(ziel, datei).outputStream().use { seite.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertThat(Color(seite.getPixel(2, 2)).luminance()).isLessThan(0.2f)
        val text = compose.onNodeWithText(titel).captureToImage().asAndroidBitmap()
        val pixel = IntArray(text.width * text.height)
        text.getPixels(pixel, 0, text.width, 0, 0, text.width, text.height)
        assertThat(pixel.maxOf { Color(it).luminance() }).isGreaterThan(0.5f)
    }

    @Test
    fun `Einrichtung ist im dunklen Design lesbar`() {
        zeige(AppZustand.EINRICHTUNG)
        pruefeHellAufDunkel("Willkommen bei Zeitkonto", "einrichtung-dunkel.png")
    }

    @Test
    fun `Lesefehler ist im dunklen Design lesbar`() {
        zeige(AppZustand.LESEFEHLER)
        pruefeHellAufDunkel("Die Daten lassen sich nicht lesen.", "lesefehler-dunkel.png")
    }
}
