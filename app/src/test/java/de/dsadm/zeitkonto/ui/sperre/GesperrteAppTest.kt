package de.dsadm.zeitkonto.ui.sperre

import androidx.activity.ComponentDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/** Die Sperre liegt über der App: Seite und Eingaben bleiben erhalten, darunter ist nichts erreichbar. */
@RunWith(RobolectricTestRunner::class)
class GesperrteAppTest {
    @get:Rule
    val compose = createComposeRule()

    private var gesperrt by mutableStateOf<Boolean?>(false)
    private var zurueck = 0

    private fun zeigen() = compose.setContent {
        ZeitkontoTheme {
            GesperrteApp(gesperrt, sperre = { Text("Gesperrt", Modifier.testTag("sperre")) }, onZurueck = { zurueck++ }) {
                // Wie die echte App: Navigation mit Unterseite, Eingabe in gesichertem Zustand
                val nav = rememberNavController()
                NavHost(nav, startDestination = "start") {
                    composable("start") {
                        Button(onClick = { nav.navigate("unterseite") }, modifier = Modifier.testTag("weiter")) { Text("Weiter") }
                    }
                    composable("unterseite") {
                        var text by rememberSaveable { mutableStateOf("") }
                        TextField(text, { text = it }, modifier = Modifier.testTag("eingabe"))
                    }
                }
            }
        }
    }

    @Test
    fun `Nach Sperren und Entsperren bleiben Unterseite und Eingabe erhalten`() {
        zeigen()
        compose.onNodeWithTag("weiter").performClick()
        compose.onNodeWithTag("eingabe").performTextInput("Kundentermin")

        gesperrt = true
        compose.onNodeWithTag("sperre").assertIsDisplayed()
        // Unter der Sperre: nichts sichtbar und für TalkBack nichts erreichbar
        compose.onNodeWithTag("eingabe").assertDoesNotExist()
        compose.onNodeWithText("Kundentermin").assertDoesNotExist()

        gesperrt = false
        compose.onNodeWithTag("sperre").assertDoesNotExist()
        compose.onNodeWithTag("eingabe").assertIsDisplayed().assertTextContains("Kundentermin")
    }

    @Test
    fun `Solange die Einstellung laedt, ist nichts zu sehen`() {
        gesperrt = null
        zeigen()
        compose.onNodeWithTag("app_inhalt").assertDoesNotExist()
        compose.onNodeWithTag("sperre").assertDoesNotExist()
    }

    @Test
    fun `Zurueck auf der Sperre verlaesst die App, die Sperre bleibt`() {
        gesperrt = true
        zeigen()
        compose.onNodeWithTag("sperre").assertIsDisplayed()
        compose.runOnUiThread {
            (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        compose.runOnIdle { assertThat(zurueck).isEqualTo(1) }
        compose.onNodeWithTag("sperre").assertIsDisplayed()
    }
}
