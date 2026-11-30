package de.dsadm.zeitkonto.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.dsadm.zeitkonto.R
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/*
 * Bilder für den Play-Store-Eintrag (docs/play-store), nur wenn ZK_VORSCHAU gesetzt ist. Der Pfad
 * muss absolut sein (Tests laufen in app/), und --rerun erzwingt den Lauf:
 *   ZK_VORSCHAU=$(pwd -W)/docs/play-store/de ./gradlew :app:testDebugUnitTest --tests '*PlayStoreBilderDe*' --rerun
 *   ZK_VORSCHAU=$(pwd -W)/docs/play-store/en ./gradlew :app:testDebugUnitTest --tests '*PlayStoreBilderEn*' --rerun
 *   ZK_VORSCHAU=$(pwd -W)/docs/play-store ./gradlew :app:testDebugUnitTest --tests '*PlayStoreGrafik*' --rerun
 * Screenshots sind die README-Bilder im Seitenverhältnis 1:2 (Play erlaubt höchstens 2:1).
 */

@Config(qualifiers = "+w411dp-h822dp-xxhdpi")
class PlayStoreBilderDe : ReadmeBilder()

@Config(qualifiers = "+en-rUS-w411dp-h822dp-xxhdpi")
class PlayStoreBilderEn : ReadmeBilder()

/** App-Icon 512 × 512 und Feature-Grafik 1024 × 500 (mdpi: 1 dp = 1 px). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayStoreGrafik {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)
    private val graphit = Color(0xFF1E1F23)
    private val orange = Color(0xFFF28A3C)

    private fun bild(name: String, inhalt: @Composable () -> Unit) {
        assumeTrue(ziel != null)
        compose.setContent(inhalt)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Wie der Launcher: Vordergrund des Adaptive Icons 1,5-fach, mittig beschnitten; Play rundet selbst ab. */
    @Composable
    private fun Logo(groesse: Int) {
        Box(Modifier.size(groesse.dp).background(graphit), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize((groesse * 1.5f).dp))
        }
    }

    @Test
    @Config(qualifiers = "w512dp-h512dp-mdpi")
    fun icon() = bild("icon-512") { Logo(512) }

    @Composable
    private fun Feature(unterzeile: String) {
        Row(
            Modifier.fillMaxSize().background(graphit).padding(horizontal = 72.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(48.dp),
        ) {
            Box(Modifier.size(260.dp).clip(RoundedCornerShape(64.dp))) { Logo(260) }
            Column {
                Text("Zeitkonto", color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Box(Modifier.width(96.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(orange))
                Spacer(Modifier.height(20.dp))
                Text(unterzeile, color = Color(0xFFD6D6DA), fontSize = 30.sp, lineHeight = 38.sp)
            }
        }
    }

    @Test
    @Config(qualifiers = "w1024dp-h500dp-mdpi")
    fun featureDe() = bild("de/feature-1024x500") { Feature("Arbeitszeit, Saldo und Urlaub\nimmer im Blick") }

    @Test
    @Config(qualifiers = "w1024dp-h500dp-mdpi")
    fun featureEn() = bild("en/feature-1024x500") { Feature("Working time, balance and\nvacation at a glance") }
}
