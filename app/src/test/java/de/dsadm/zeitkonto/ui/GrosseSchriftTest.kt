package de.dsadm.zeitkonto.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.ui.heute.HeuteScreen
import de.dsadm.zeitkonto.ui.kalender.KalenderScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bei 200 % Schrift wird auf Heute und im Kalender kein Text abgeschnitten. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w360dp-h800dp-xxhdpi")
class GrosseSchriftTest {
    @get:Rule
    val compose = createComposeRule()

    /** Alle Texte, deren Layout über ihren Platz hinausläuft (abgeschnitten oder ausgelassen). */
    private fun abgeschnitteneTexte(): List<String> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { knoten -> layout(knoten)?.takeIf(::abgeschnitten)?.layoutInput?.text?.text }

    /**
     * Höhe reicht nicht, eine Zeile ist ausgelassen („…“) oder breiter als der Text selbst.
     * (didOverflowWidth taugt unter Robolectric nicht: es vergleicht mit der vollen verfügbaren Breite.)
     */
    private fun abgeschnitten(l: TextLayoutResult): Boolean = l.didOverflowHeight ||
        (0 until l.lineCount).any { l.isLineEllipsized(it) || l.getLineRight(it) - l.getLineLeft(it) > l.size.width + 0.5f }

    private fun layout(knoten: SemanticsNode): TextLayoutResult? {
        val ergebnisse = mutableListOf<TextLayoutResult>()
        knoten.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(ergebnisse)
        return ergebnisse.firstOrNull()
    }

    @Test
    fun `Heute - Stempelknoepfe wachsen mit`() {
        compose.setContent { MitSchrift(2f) { HeuteScreen(Beispiele.heute, {}, {}, {}, {}) } }
        compose.onNodeWithTag("gehen").assertIsDisplayed()
        assertThat(abgeschnitteneTexte()).isEmpty()
    }

    @Test
    fun `Heute - Hinweis auf vergessene Buchung bricht um statt abzuschneiden`() {
        compose.setContent { MitSchrift(2f) { HeuteScreen(Beispiele.heuteVergessen, {}, {}, {}, {}) } }
        compose.onNodeWithTag("kommen").assertIsDisplayed()
        assertThat(abgeschnitteneTexte()).isEmpty()
    }

    @Test
    fun `Kalender - Zellen wachsen mit, Saldo wird ausgeblendet`() {
        compose.setContent { MitSchrift(2f) { KalenderScreen(Beispiele.kalender, {}, {}, {}, {}) } }
        assertThat(abgeschnitteneTexte()).isEmpty()
        compose.onAllNodesWithText("+1:15", useUnmergedTree = true).assertCountEquals(0)
        // Der Saldo bleibt für TalkBack in der Beschreibung der Zelle
        compose.onNodeWithTag("tag_2026-11-02").assertIsDisplayed()
    }

    @Test
    fun `Kalender - bei normaler Schrift steht der Saldo in der Zelle`() {
        compose.setContent { MitSchrift(1f) { KalenderScreen(Beispiele.kalender, {}, {}, {}, {}) } }
        assertThat(abgeschnitteneTexte()).isEmpty()
        compose.onAllNodesWithText("+1:15", useUnmergedTree = true).fetchSemanticsNodes().let { assertThat(it).isNotEmpty() }
    }
}
