package de.dsadm.zeitkonto.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.ui.heute.BuchungZeile
import de.dsadm.zeitkonto.ui.heute.HeuteScreen
import de.dsadm.zeitkonto.ui.heute.HeuteUiState
import de.dsadm.zeitkonto.ui.kalender.KalenderScreen
import de.dsadm.zeitkonto.ui.kalender.KalenderTag
import de.dsadm.zeitkonto.ui.kalender.KalenderUiState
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
import java.time.LocalTime
import java.time.YearMonth

/** Beispielzustände für Heute und Kalender – geteilt von Vorschaubildern und Schriftgrößen-Tests. */
internal object Beispiele {
    val heute = HeuteUiState(
        laden = false,
        datum = LocalDate.of(2026, 11, 25),
        ist = Duration.ofMinutes(4 * 60 + 12),
        soll = Duration.ofHours(8),
        fortschritt = 0.525f,
        tagessaldo = Duration.ofMinutes(-228),
        status = StempelStatus.ARBEITET,
        seit = LocalTime.of(7, 48),
        gehenUm = LocalTime.of(16, 42),
        saldoGesamt = Duration.ofMinutes(12 * 60 + 30),
        uhrzeit = LocalTime.of(12, 0),
        buchungen = listOf(
            BuchungZeile("1", BuchungsTyp.ARBEIT, LocalTime.of(7, 48), null, Duration.ofMinutes(252), laeuft = true),
        ),
    )

    // Vergessene Buchung zählt nicht als Anwesenheit: Kommen fragt erst nach deren Ende
    val heuteVergessen = heute.copy(vergesseneTage = listOf(LocalDate.of(2026, 12, 3)), status = StempelStatus.NICHT_ANWESEND, seit = null)

    val kalender: KalenderUiState = run {
        val monat = YearMonth.of(2026, 11)
        val start = monat.atDay(1).with(DayOfWeek.MONDAY)
        val salden = listOf(35, -20, 0, 75, -105, 12, 48)
        val wochen = (0 until 6).map { w ->
            (0 until 7).map { t ->
                val datum = start.plusDays((w * 7 + t).toLong())
                val imMonat = YearMonth.from(datum) == monat
                val arbeitstag = datum.dayOfWeek.value <= 5
                val abwesenheit = when (datum.dayOfMonth) {
                    in 16..18 -> AbwesenheitsTyp.URLAUB
                    10 -> AbwesenheitsTyp.KRANK
                    else -> null
                }.takeIf { imMonat }
                val gewertet = imMonat && arbeitstag && datum.dayOfMonth <= 25 && abwesenheit == null
                KalenderTag(
                    datum = datum, imMonat = imMonat, heute = datum == LocalDate.of(2026, 11, 25), feiertag = null,
                    abwesenheit = abwesenheit, abwesenheitHalb = false, homeoffice = imMonat && datum.dayOfMonth in setOf(4, 12, 19),
                    hatBuchungen = gewertet, offeneBuchung = datum.dayOfMonth == 25 && imMonat,
                    saldo = if (gewertet) Duration.ofMinutes(salden[datum.dayOfMonth % salden.size].toLong()) else null,
                    arbeitstag = arbeitstag, laeuft = datum.dayOfMonth == 25 && imMonat,
                )
            }
        }
        KalenderUiState(laden = false, monat = monat, wochen = wochen, sollMonat = Duration.ofHours(136), istMonat = Duration.ofHours(137))
    }
}

/** Setzt Heute/Kalender in eine Umgebung mit der gegebenen Schriftskalierung. */
@Composable
internal fun MitSchrift(skala: Float, dunkel: Boolean = false, inhalt: @Composable () -> Unit) {
    val dichte = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(dichte.density, skala)) {
        ZeitkontoTheme(dunkel = dunkel) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { inhalt() }
        }
    }
}

/** Vorschaubilder bei 200 % Schrift (nur mit ZK_VORSCHAU, sonst übersprungen). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h891dp-xxhdpi")
class GrosseSchriftVorschau {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)

    private fun bild(name: String, inhalt: @Composable () -> Unit) {
        assumeTrue(ziel != null)
        compose.setContent { MitSchrift(2f) { inhalt() } }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun heute() = bild("schrift200-heute") { HeuteScreen(Beispiele.heute, {}, {}, {}, {}) }

    @Test
    fun heuteVergessen() = bild("schrift200-heute-vergessen") { HeuteScreen(Beispiele.heuteVergessen, {}, {}, {}, {}) }

    @Test
    fun kalender() = bild("schrift200-kalender") { KalenderScreen(Beispiele.kalender, {}, {}, {}, {}) }

    @Test
    fun kalenderNormal() = bild("schrift100-kalender") { MitSchrift(1f) { KalenderScreen(Beispiele.kalender, {}, {}, {}, {}) } }
}
