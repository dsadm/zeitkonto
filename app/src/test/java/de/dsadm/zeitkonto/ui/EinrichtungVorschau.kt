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
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungAktionen
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungFormular
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungScreen
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungSchritt
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungUiState
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungVorschau
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate

/** Vorschaubilder aller Einrichtungsschritte (nur mit ZK_VORSCHAU, sonst übersprungen). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h891dp-xxhdpi")
class EinrichtungVorschau {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)

    private val vorschau = EinrichtungVorschau(
        DayOfWeek.entries.filter { it < DayOfWeek.SATURDAY }.associateWith { Duration.ofHours(8) }, Duration.ofHours(40), 30.0,
    )

    private fun bild(schritt: EinrichtungSchritt) {
        assumeTrue(ziel != null)
        val state = EinrichtungUiState(
            laden = false,
            schritt = schritt,
            formular = EinrichtungFormular(stichtag = LocalDate.of(2026, 11, 30)),
            vorschau = vorschau,
        )
        compose.setContent {
            ZeitkontoTheme(dunkel = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { EinrichtungScreen(state, EinrichtungAktionen()) }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "einrichtung-${schritt.ordinal + 1}-${schritt.name.lowercase()}.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun willkommen() = bild(EinrichtungSchritt.WILLKOMMEN)
    @Test fun arbeitszeit() = bild(EinrichtungSchritt.ARBEITSZEIT)
    @Test fun bundesland() = bild(EinrichtungSchritt.BUNDESLAND)
    @Test fun urlaub() = bild(EinrichtungSchritt.URLAUB)
    @Test fun zeitkonto() = bild(EinrichtungSchritt.ZEITKONTO)
    @Test fun zusammenfassung() = bild(EinrichtungSchritt.ZUSAMMENFASSUNG)
}
