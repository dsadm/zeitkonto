package de.dsadm.zeitkonto.ui

import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.abwesenheit.FormularFehler
import de.dsadm.zeitkonto.ui.tag.BuchungEditor
import de.dsadm.zeitkonto.ui.tag.Loeschanfrage
import de.dsadm.zeitkonto.ui.tag.TagAktionen
import de.dsadm.zeitkonto.ui.tag.TagBuchung
import de.dsadm.zeitkonto.ui.tag.TagScreen
import de.dsadm.zeitkonto.ui.tag.TagUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** Zeichnet auf, welche Aktion der Tag-Screen auslöst. */
class AufzeichnenderTag : TagAktionen {
    val aufrufe = mutableListOf<String>()
    private fun merke(aufruf: String) { aufrufe.add(aufruf) }

    override fun setzeHomeoffice(an: Boolean) = merke("homeoffice $an")
    override fun buchungNeu(typ: BuchungsTyp) = merke("neu $typ")
    override fun buchungBearbeiten(id: String) = merke("bearbeiten $id")
    override fun editorAendern(aenderung: (BuchungEditor) -> BuchungEditor) = merke("editorAendern")
    override fun editorSchliessen() = merke("editorSchliessen")
    override fun editorSpeichern() = merke("editorSpeichern")
    override fun buchungLoeschenAnfragen(id: String) = merke("loeschenAnfragen $id")
    override fun abwesenheitNeu() = merke("abwesenheitNeu")
    override fun formularAendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular) = merke("formularAendern")
    override fun formularSchliessen() = merke("formularSchliessen")
    override fun formularSpeichern() = merke("formularSpeichern")
    override fun abwesenheitLoeschenAnfragen(a: Abwesenheit) = merke("abwesenheitLoeschen ${a.id}")
    override fun loeschenAbbrechen() = merke("loeschenAbbrechen")
    override fun loeschenBestaetigen() = merke("loeschenBestaetigen")
}

/** Der Tag-Screen mit festem Zustand – ohne Datenbank und ViewModel. */
@RunWith(RobolectricTestRunner::class)
class TagAktionenTest {
    @get:Rule
    val compose = createComposeRule()

    private val buchung = TagBuchung(
        "a1", BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(16, 30), endeFolgetag = false,
        dauer = Duration.ofHours(8), notiz = null,
    )
    private val state = TagUiState(
        laden = false, datum = LocalDate.of(2026, 11, 25), soll = Duration.ofHours(8), ist = Duration.ofHours(8),
        buchungen = listOf(buchung),
    )

    private fun zeigen(s: TagUiState): AufzeichnenderTag {
        val aktionen = AufzeichnenderTag()
        compose.setContent { ZeitkontoTheme { TagScreen(s, aktionen) } }
        return aktionen
    }

    @Test
    fun `Tippen auf Liste und Kopf loest die passenden Aktionen aus`() {
        val aktionen = zeigen(state)
        compose.onNodeWithTag("ist").assertTextEquals("8:00")
        compose.onNodeWithTag("homeoffice").performClick()
        compose.onNodeWithTag("neu_pause").performClick()
        compose.onNodeWithTag("buchung_a1").performClick()
        compose.onNodeWithTag("neu_abwesenheit").performClick()
        assertThat(aktionen.aufrufe).containsExactly("homeoffice true", "neu PAUSE", "bearbeiten a1", "abwesenheitNeu").inOrder()
    }

    @Test
    fun `Loeschen im Editor fragt nach und laesst ihn offen`() {
        val editor = BuchungEditor("a1", BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(16, 30), zone = BERLIN, offenErlaubt = false)
        val aktionen = zeigen(state.copy(editor = editor))
        compose.onNodeWithTag("editor_loeschen").performClick()
        assertThat(aktionen.aufrufe).containsExactly("loeschenAnfragen a1")
    }

    @Test
    fun `Bestaetigtes Loeschen einer Buchung schliesst den Editor`() {
        val editor = BuchungEditor("a1", BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(16, 30), zone = BERLIN, offenErlaubt = false)
        val aktionen = zeigen(state.copy(editor = editor, loeschen = Loeschanfrage.Buchung("a1")))
        compose.onNodeWithTag("loeschen_ok").performClick()
        assertThat(aktionen.aufrufe).containsExactly("editorSchliessen", "loeschenBestaetigen").inOrder()
    }

    @Test
    fun `Waehrend des Speicherns ist Speichern gesperrt`() {
        val editor = BuchungEditor(null, BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(9, 0), zone = BERLIN, offenErlaubt = true, speichert = true)
        val aktionen = zeigen(state.copy(editor = editor))
        compose.onNodeWithTag("editor_speichern").assertIsNotEnabled()
        assertThat(aktionen.aufrufe).isEmpty()
    }

    /** Zurück-Geste bzw. -Taste im obersten offenen Dialogfenster. */
    private fun zurueck() {
        compose.runOnUiThread {
            val dialog = ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog
            dialog.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
    }

    private val editor = BuchungEditor("a1", BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(16, 30), zone = BERLIN, offenErlaubt = false)

    @Test
    fun `Unveraenderter Editor schliesst per X und Zurueck sofort`() {
        val aktionen = zeigen(state.copy(editor = editor))
        compose.onNodeWithTag("vollbild_dialog").assertIsDisplayed()
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        zurueck()
        compose.onNodeWithTag("verwerfen").assertDoesNotExist()
        assertThat(aktionen.aufrufe).containsExactly("editorSchliessen", "editorSchliessen")
    }

    @Test
    fun `Geaenderter Editor fragt vor dem Verwerfen nach - bei X und bei Zurueck`() {
        val aktionen = zeigen(state.copy(editor = editor.copy(notiz = "Kunde", geaendert = true)))
        // Zurück: Rückfrage, „Weiter bearbeiten“ lässt alles offen
        zurueck()
        compose.onNodeWithTag("weiter_bearbeiten").performClick()
        compose.onNodeWithTag("verwerfen").assertDoesNotExist()
        compose.onNodeWithTag("vollbild_dialog").assertIsDisplayed()
        assertThat(aktionen.aufrufe).isEmpty()
        // ✕: dieselbe Rückfrage, „Verwerfen“ schließt
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        compose.onNodeWithTag("verwerfen").performClick()
        assertThat(aktionen.aufrufe).containsExactly("editorSchliessen")
    }

    @Test
    fun `Abwesenheit im Vollbild - ohne Aenderung sofort zu, mit Aenderung erst nach Rueckfrage`() {
        val formular = AbwesenheitFormular(typ = AbwesenheitsTyp.URLAUB, von = LocalDate.of(2026, 11, 25), bis = LocalDate.of(2026, 11, 25))
        val ohne = AufzeichnenderTag()
        val mit = AufzeichnenderTag()
        var geaendert by mutableStateOf(false)
        compose.setContent {
            ZeitkontoTheme { TagScreen(state.copy(formular = formular.copy(geaendert = geaendert)), if (geaendert) mit else ohne) }
        }
        compose.onNodeWithTag("vollbild_dialog").assertIsDisplayed()
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        assertThat(ohne.aufrufe).containsExactly("formularSchliessen")

        geaendert = true
        compose.onNodeWithTag("vollbild_schliessen").performClick()
        assertThat(mit.aufrufe).isEmpty()
        compose.onNodeWithTag("verwerfen").performClick()
        assertThat(mit.aufrufe).containsExactly("formularSchliessen")
    }

    private fun text(id: Int) = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)
    private fun mitFehler(tag: String) = hasTestTag(tag) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)

    @Test
    fun `Abwesenheit zeigt Fehler erst nach dem Speicherversuch, am Zeitraum`() {
        val leer = AbwesenheitFormular(typ = AbwesenheitsTyp.URLAUB, fehler = FormularFehler.KEIN_ZEITRAUM)
        var formular by mutableStateOf(leer)
        val aktionen = AufzeichnenderTag()
        compose.setContent { ZeitkontoTheme { TagScreen(state.copy(formular = formular), aktionen) } }

        // Beim Öffnen: kein Fehler, Speichern trotzdem tippbar
        compose.onNodeWithText(text(R.string.fehler_kein_zeitraum)).assertDoesNotExist()
        compose.onNode(mitFehler("zeitraum")).assertDoesNotExist()
        compose.onNodeWithTag("speichern").assertIsEnabled().performClick()
        assertThat(aktionen.aufrufe).containsExactly("formularSpeichern")

        // Nach dem Versuch: Fehler am Zeitraum, auch für TalkBack
        formular = leer.copy(fehlerZeigen = true)
        compose.onNodeWithText(text(R.string.fehler_kein_zeitraum)).assertIsDisplayed()
        compose.onNode(mitFehler("zeitraum")).assertExists()
    }

    @Test
    fun `Ungueltige Stunden - Fehler als Hinweis am Stunden-Feld`() {
        val tag = LocalDate.of(2026, 11, 25)
        val f = AbwesenheitFormular(
            typ = AbwesenheitsTyp.DIENSTREISE, von = tag, bis = tag, stundenText = "x",
            fehler = FormularFehler.STUNDEN_UNGUELTIG, fehlerZeigen = true,
        )
        zeigen(state.copy(formular = f))
        compose.onNode(mitFehler("stunden")).assertExists()
        compose.onNode(hasTestTag("stunden") and hasAnyDescendant(hasText(text(R.string.fehler_stunden))), useUnmergedTree = true).assertExists()
        compose.onNode(mitFehler("zeitraum")).assertDoesNotExist()
    }
}
