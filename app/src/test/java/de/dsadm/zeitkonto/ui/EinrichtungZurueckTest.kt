package de.dsadm.zeitkonto.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungAktionen
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungScreen
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungSchritt
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Die Zurück-Geste im Assistenten geht einen Schritt zurück; nur im ersten Schritt verlässt sie die App. */
@RunWith(RobolectricTestRunner::class)
class EinrichtungZurueckTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun zurueckGeste(schritt: EinrichtungSchritt): Int {
        var zurueck = 0
        compose.setContent {
            ZeitkontoTheme {
                EinrichtungScreen(EinrichtungUiState(laden = false, schritt = schritt), EinrichtungAktionen(zurueck = { zurueck++ }))
            }
        }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        return zurueck
    }

    @Test
    fun `Zurueck-Geste in Schritt 2 bis 6 geht einen Schritt zurueck`() {
        assertThat(zurueckGeste(EinrichtungSchritt.URLAUB)).isEqualTo(1)
        assertThat(compose.activity.isFinishing).isFalse()
    }

    @Test
    fun `Zurueck-Geste im ersten Schritt verlaesst die App`() {
        assertThat(zurueckGeste(EinrichtungSchritt.WILLKOMMEN)).isEqualTo(0)
        assertThat(compose.activity.isFinishing).isTrue()
    }
}
