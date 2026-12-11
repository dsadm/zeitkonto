package de.dsadm.zeitkonto.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.ui.sperre.Authentifizierer
import de.dsadm.zeitkonto.ui.sperre.LocalAuthentifizierer
import de.dsadm.zeitkonto.ui.sperre.SperrBildschirm
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Telefon im Querformat mit 200 % Schrift. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h360dp-land")
class QuerformatTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Sperrbildschirm bleibt bei grosser Schrift bedienbar`() {
        val ohneSperre = object : Authentifizierer {
            override suspend fun authentifizieren(titel: String, untertitel: String?) = false
            override fun anmeldungEingerichtet() = false
        }
        var aus = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = 2f), LocalAuthentifizierer provides ohneSperre) {
                ZeitkontoTheme { SperrBildschirm(onEntsperrt = {}, onSperreAusschalten = { aus = true }) }
            }
        }
        compose.onNodeWithTag("sperre_ausschalten").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("sperre_ausschalten").performClick()
        assertThat(aus).isTrue()
    }
}
