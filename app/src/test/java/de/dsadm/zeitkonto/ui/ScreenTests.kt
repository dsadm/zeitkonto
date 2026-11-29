package de.dsadm.zeitkonto.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.ui.heute.HeuteScreen
import de.dsadm.zeitkonto.ui.heute.HeuteUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import de.dsadm.zeitkonto.ui.urlaub.AbwesenheitsBlock
import de.dsadm.zeitkonto.ui.urlaub.UrlaubAktionen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubScreen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubUiState
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoScreen
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** Render-Tests der zustandslosen Screens mit festem UiState. */
@RunWith(RobolectricTestRunner::class)
class ScreenTests {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Heute zeigt Zeit, Gehen-Zeit und passende Knoepfe`() {
        var gekommen = false
        var gegangen = false
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 25),
                        ist = Duration.ofMinutes(250),
                        soll = Duration.ofHours(8),
                        fortschritt = 0.52f,
                        status = StempelStatus.ARBEITET,
                        gehenUm = LocalTime.of(16, 30),
                        warnungen = setOf(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN),
                    ),
                    onKommen = { gekommen = true },
                    onPause = {},
                    onGehen = { gegangen = true },
                    onHomeoffice = {},
                )
            }
        }
        compose.onNodeWithTag("ist").assertTextEquals("4:10")
        compose.onNodeWithText("Tagessoll erreicht um 16:30").assertIsDisplayed()
        compose.onNodeWithText("Mehr als 10:00 Arbeitszeit heute").assertIsDisplayed()
        compose.onNodeWithTag("kommen").assertIsNotEnabled()
        compose.onNodeWithTag("gehen").assertIsEnabled().performClick()
        assertTrue(gegangen)
        assertTrue(!gekommen)
    }

    @Test
    fun `Zeitkonto zeigt Saldo und Gleittage`() {
        var geplant = false
        compose.setContent {
            ZeitkontoTheme {
                ZeitkontoScreen(
                    state = ZeitkontoUiState(laden = false, saldo = Duration.ofMinutes(750), gleittage = 1.5625),
                    onGleittagPlanen = { geplant = true },
                    onFormularAendern = {},
                    onFormularSpeichern = {},
                    onFormularSchliessen = {},
                )
            }
        }
        compose.onNodeWithTag("saldo").assertTextEquals("+12:30")
        compose.onNodeWithText("≈ 1,56 Gleittage").assertIsDisplayed()
        compose.onNodeWithTag("gleittag").performClick()
        assertTrue(geplant)
    }

    @Test
    fun `Urlaub zeigt Rest, Verfallshinweis und Bloecke`() {
        val konto = UrlaubsKonto(
            jahr = 2027, anspruch = 30.0, uebertrag = 5.0, verfallsdatum = LocalDate.of(2027, 3, 31),
            verfallen = 2.0, genommen = 3.0, geplant = 5.0, verfallDroht = true,
        )
        val block = AbwesenheitsBlock(
            "b", true, AbwesenheitsTyp.URLAUB, Umfang.GANZ,
            LocalDate.of(2027, 7, 5), LocalDate.of(2027, 7, 9), 5, 5.0, null, true,
        )
        compose.setContent {
            ZeitkontoTheme {
                UrlaubScreen(UrlaubUiState(laden = false, jahr = 2027, konto = konto, bloecke = listOf(block)), UrlaubAktionen())
            }
        }
        compose.onNodeWithTag("rest").assertTextEquals("25")
        compose.onNodeWithText("2 Tage Übertrag verfallen am 31.03.2027, wenn sie nicht vorher genommen werden.").assertIsDisplayed()
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(hasText("Urlaub: 05.07. – 09.07.2027"))
        compose.onNodeWithText("Urlaub: 05.07. – 09.07.2027").assertIsDisplayed()
    }
}
