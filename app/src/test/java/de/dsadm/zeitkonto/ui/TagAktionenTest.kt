package de.dsadm.zeitkonto.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.tag.BuchungEditor
import de.dsadm.zeitkonto.ui.tag.TagAktionen
import de.dsadm.zeitkonto.ui.tag.TagBuchung
import de.dsadm.zeitkonto.ui.tag.TagScreen
import de.dsadm.zeitkonto.ui.tag.TagUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
    fun `Loeschen im Editor schliesst ihn und fragt nach`() {
        val editor = BuchungEditor("a1", BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(16, 30), zone = BERLIN, offenErlaubt = false)
        val aktionen = zeigen(state.copy(editor = editor))
        compose.onNodeWithTag("editor_loeschen").performClick()
        assertThat(aktionen.aufrufe).containsExactly("editorSchliessen", "loeschenAnfragen a1").inOrder()
    }

    @Test
    fun `Waehrend des Speicherns ist Speichern gesperrt`() {
        val editor = BuchungEditor(null, BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(9, 0), zone = BERLIN, offenErlaubt = true, speichert = true)
        val aktionen = zeigen(state.copy(editor = editor))
        compose.onNodeWithTag("editor_speichern").assertIsNotEnabled()
        assertThat(aktionen.aufrufe).isEmpty()
    }
}
