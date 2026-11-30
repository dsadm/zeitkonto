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
import de.dsadm.zeitkonto.domain.export.Arbeitsort
import de.dsadm.zeitkonto.domain.export.Monatsabschluss
import de.dsadm.zeitkonto.domain.export.SteuerTag
import de.dsadm.zeitkonto.domain.export.SteuerUebersicht
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.ui.export.ExportScreen
import de.dsadm.zeitkonto.ui.export.ExportStatus
import de.dsadm.zeitkonto.ui.export.ExportUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth

/** Vorschaubild der Export-Seite mit Beispielwerten (nur mit ZK_VORSCHAU, sonst übersprungen). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h1600dp-xxhdpi")
class ExportVorschau {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)

    private val state: ExportUiState = run {
        val start = LocalDate.of(2026, 1, 2)
        val orte = List(118) { Arbeitsort.BUERO } + List(64) { Arbeitsort.HOMEOFFICE } + List(6) { Arbeitsort.DIENSTREISE }
        val tage = orte.mapIndexed { i, ort -> SteuerTag(start.plusDays(i.toLong()), ort, Duration.ofHours(8), null, null, emptyList()) }
        ExportUiState(
            jahr = 2026,
            monat = YearMonth.of(2026, 11),
            status = ExportStatus.FERTIG,
            steuer = SteuerUebersicht(2026, LocalDate.of(2026, 11, 25), tage),
            abschluss = Monatsabschluss(
                YearMonth.of(2026, 11), LocalDate.of(2026, 11, 25), Duration.ofMinutes(840), Duration.ofHours(136),
                Duration.ofMinutes(136 * 60 + 265), mapOf(AbwesenheitsTyp.URLAUB to 3.0, AbwesenheitsTyp.KRANK to 1.0), 5, emptyList(),
            ),
        )
    }

    private fun bild(name: String, dunkel: Boolean) {
        assumeTrue(ziel != null)
        compose.setContent {
            ZeitkontoTheme(dunkel = dunkel) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { ExportScreen(state, {}, {}, {}) }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun hell() = bild("export-hell", false)

    @Test
    fun dunkel() = bild("export-dunkel", true)
}
