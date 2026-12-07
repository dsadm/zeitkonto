package de.dsadm.zeitkonto.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Zurück-Pfeil: ein Doppeltipp darf nicht auch die Startseite entfernen (leere Seite). */
@RunWith(RobolectricTestRunner::class)
class SicherZurueckTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController

    private fun zeigen() = compose.setContent {
        nav = rememberNavController()
        NavHost(nav, startDestination = "heute") {
            composable("heute") { Text("Heute") }
            composable("einstellungen") { Text("Einstellungen") }
            composable("sicherung") { Text("Sicherung") }
        }
    }

    private fun route() = nav.currentBackStackEntry?.destination?.route

    @Test
    fun `Doppeltipp auf Zurueck laesst die Startseite stehen`() {
        zeigen()
        compose.runOnUiThread { nav.navigate("einstellungen") }
        compose.waitForIdle()
        compose.runOnUiThread {
            assertThat(nav.sicherZurueck()).isTrue()
            assertThat(nav.sicherZurueck()).isFalse()
        }
        compose.waitForIdle()
        assertThat(route()).isEqualTo("heute")
    }

    @Test
    fun `Doppeltipp auf einer tiefen Seite geht nur eine Ebene zurueck`() {
        zeigen()
        compose.runOnUiThread { nav.navigate("einstellungen") }
        compose.waitForIdle()
        compose.runOnUiThread { nav.navigate("sicherung") }
        compose.waitForIdle()
        compose.runOnUiThread {
            nav.sicherZurueck()
            nav.sicherZurueck()
        }
        compose.waitForIdle()
        assertThat(route()).isEqualTo("einstellungen")
        // Danach – Seite vollständig angezeigt – geht es normal weiter zurück
        compose.runOnUiThread { assertThat(nav.sicherZurueck()).isTrue() }
        compose.waitForIdle()
        assertThat(route()).isEqualTo("heute")
    }

    @Test
    fun `Auf der Startseite passiert nichts`() {
        zeigen()
        compose.waitForIdle()
        compose.runOnUiThread { assertThat(nav.sicherZurueck()).isFalse() }
        assertThat(route()).isEqualTo("heute")
    }
}
