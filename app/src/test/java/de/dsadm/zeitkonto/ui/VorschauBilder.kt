package de.dsadm.zeitkonto.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.ui.heute.BuchungZeile
import de.dsadm.zeitkonto.ui.heute.HeuteScreen
import de.dsadm.zeitkonto.ui.heute.HeuteUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoScreen
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoUiState
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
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
import java.time.LocalTime

/**
 * Erzeugt Vorschaubilder für die Design-Abstimmung, nur wenn die Umgebungsvariable
 * ZK_VORSCHAU auf ein Verzeichnis zeigt (sonst übersprungen).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h891dp-xxhdpi")
class VorschauBilder {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)

    private fun bild(name: String, inhalt: @Composable () -> Unit) {
        assumeTrue(ziel != null)
        compose.setContent(inhalt)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val heute = HeuteUiState(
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

    @Composable
    private fun Rahmen(dunkel: Boolean, inhalt: @Composable () -> Unit) {
        ZeitkontoTheme(dunkel = dunkel) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { inhalt() }
        }
    }

    @Test
    fun heuteHell() = bild("heute-hell") { Rahmen(false) { HeuteScreen(heute, {}, {}, {}, {}) } }

    @Test
    fun heuteDunkel() = bild("heute-dunkel") { Rahmen(true) { HeuteScreen(heute, {}, {}, {}, {}) } }

    @Test
    fun zeitkontoHell() = bild("zeitkonto-hell") {
        Rahmen(false) {
            ZeitkontoScreen(
                ZeitkontoUiState(laden = false, saldo = Duration.ofMinutes(750), saldoVortag = Duration.ofMinutes(690), gleittage = 1.56),
                {}, {}, {}, {},
            )
        }
    }

    private val zeitkontoVoll = ZeitkontoUiState(
        laden = false, saldo = Duration.ofMinutes(750), saldoVortag = Duration.ofMinutes(690), gleittage = 1.56,
        geplanteGleittage = 1.0, saldoNachPlanung = Duration.ofMinutes(750 - 468), obergrenze = Duration.ofHours(40),
        wochen = listOf(60, -40, 130, 0, 210, -95, 75, 145).mapIndexed { i, s ->
            val montag = LocalDate.of(2026, 11, 23).minusWeeks(i.toLong())
            de.dsadm.zeitkonto.ui.zeitkonto.WocheZeile(
                2026, 48 - i, montag, montag.plusDays(4), Duration.ofHours(40), Duration.ofHours(40).plusMinutes(s.toLong()),
                Duration.ofMinutes(s.toLong()), emptyList(), aktuell = i == 0,
            )
        },
    )

    @Test
    @Config(qualifiers = "+w411dp-h400dp-xxhdpi")
    fun saldoVollHell() = bild("saldo-voll-hell") { Rahmen(false) { ZeitkontoScreen(zeitkontoVoll, {}, {}, {}, {}) } }

    @Test
    @Config(qualifiers = "+w411dp-h400dp-xxhdpi")
    fun saldoVollDunkel() = bild("saldo-voll-dunkel") { Rahmen(true) { ZeitkontoScreen(zeitkontoVoll, {}, {}, {}, {}) } }

    @Test
    @Config(qualifiers = "+w411dp-h400dp-xxhdpi")
    fun saldoNegativ() = bild("saldo-negativ") {
        Rahmen(false) {
            ZeitkontoScreen(
                zeitkontoVoll.copy(
                    saldo = Duration.ofMinutes(-95), saldoVortag = Duration.ofMinutes(-20), gleittage = -0.2,
                    geplanteGleittage = 2.0, saldoNachPlanung = Duration.ofMinutes(-95 - 936),
                ),
                {}, {}, {}, {},
            )
        }
    }

    @Test
    @Config(qualifiers = "+w411dp-h700dp-xxhdpi")
    fun saldoUeberGrenze() = bild("saldo-ueber-grenze") {
        Rahmen(false) {
            ZeitkontoScreen(
                zeitkontoVoll.copy(
                    saldo = Duration.ofMinutes(44 * 60 + 30), saldoVortag = Duration.ofMinutes(43 * 60), gleittage = 5.6,
                    geplanteGleittage = 0.0, saldoNachPlanung = Duration.ofMinutes(44 * 60 + 30), obergrenzeUeberschritten = true,
                ),
                {}, {}, {}, {},
            )
        }
    }

    // Englische Oberfläche (Standardsprache in values/) – prüft Textlängen und Formate.
    @Test
    @Config(qualifiers = "+en-rUS")
    fun heuteEnglisch() = bild("heute-en") { Rahmen(false) { HeuteScreen(heute, {}, {}, {}, {}) } }

    @Test
    @Config(qualifiers = "+en-rUS-w411dp-h400dp-xxhdpi")
    fun saldoEnglisch() = bild("saldo-en") { Rahmen(false) { ZeitkontoScreen(zeitkontoVoll, {}, {}, {}, {}) } }

    @Test
    @Config(qualifiers = "+w720dp-h400dp-xxhdpi")
    fun logo() = bild("logo") {
        Row(Modifier.background(Color(0xFFF4F8FC)).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(CircleShape, RoundedCornerShape(28.dp)).forEach { form ->
                // Launcher zeigen 72 von 108 dp des Adaptive Icons -> Vordergrund 1,5-fach, mittig beschnitten
                Box(Modifier.size(192.dp).clip(form).background(Color(0xFF0F3B66)), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(288.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(90.dp).clip(CircleShape).background(Color(0xFFD9ECFB))) {
                    Image(
                        painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.fillMaxSize(),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color(0xFF0F4A80)),
                    )
                }
                Box(Modifier.size(90.dp).background(Color(0xFF0F3B66)).padding(25.dp)) {
                    Image(painterResource(R.drawable.ic_stat_zeitkonto), null, Modifier.fillMaxSize())
                }
            }
        }
    }
}
