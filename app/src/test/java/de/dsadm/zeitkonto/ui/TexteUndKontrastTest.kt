package de.dsadm.zeitkonto.ui

import android.content.Context
import java.time.Duration
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.theme.DunklesSchema
import de.dsadm.zeitkonto.ui.theme.HellesSchema
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import de.dsadm.zeitkonto.ui.theme.ZusatzDunkel
import de.dsadm.zeitkonto.ui.theme.ZusatzHell
import de.dsadm.zeitkonto.ui.urlaub.UrlaubAktionen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubScreen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Texte (Plurals, Wortwahl), Kontrast der Nachbarmonats-Tage und leere Zustände. */
@RunWith(RobolectricTestRunner::class)
class TexteUndKontrastTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun kontrast(a: Color, b: Color): Double {
        val (hell, dunkel) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hell + 0.05) / (dunkel + 0.05)
    }

    @Test
    fun `Nachbarmonats-Tage haben mindestens 4,5 zu 1 Kontrast, hell und dunkel`() {
        for ((name, farbe, grund) in listOf(
            Triple("hell", ZusatzHell.nebenmonat, HellesSchema.surface),
            Triple("dunkel", ZusatzDunkel.nebenmonat, DunklesSchema.surface),
        )) {
            assertWithMessage(name).that(kontrast(farbe, grund)).isAtLeast(4.5)
        }
    }

    @Test
    fun `Dialoge - Textknoepfe und Feldrahmen sind lesbar, hell und dunkel`() {
        for ((name, schema) in listOf("hell" to HellesSchema, "dunkel" to DunklesSchema)) {
            assertWithMessage("$name Text").that(kontrast(schema.primary, schema.surfaceContainerHigh)).isAtLeast(4.5)
            assertWithMessage("$name Rahmen").that(kontrast(schema.outline, schema.surfaceContainerHigh)).isAtLeast(3.0)
        }
    }

    @Test
    fun `Snackbar-Aktion ist lesbar, hell und dunkel`() {
        for ((name, schema) in listOf("hell" to HellesSchema, "dunkel" to DunklesSchema)) {
            assertWithMessage(name).that(kontrast(schema.inversePrimary, schema.inverseSurface)).isAtLeast(4.5)
        }
    }

    @Test
    fun `Tage in Einstellungen, Urlaub und Zeitkonto in Einzahl und Mehrzahl`() {
        fun text(id: Int, wert: Double) =
            context.resources.getQuantityString(id, Formatierung.pluralAnzahl(wert), Formatierung.tage(wert))
        assertThat(text(R.plurals.tage_wert, 1.0)).isEqualTo("1 Tag")
        assertThat(text(R.plurals.tage_wert, 0.5)).isEqualTo("0,5 Tage")
        assertThat(text(R.plurals.url_tage_frei_von, 1.0)).isEqualTo("Tag frei von 1")
        assertThat(text(R.plurals.url_tage_frei_von, 1.5)).isEqualTo("Tage frei von 1,5")
        assertThat(text(R.plurals.zk_tage_verplant, 1.0)).isEqualTo("1 Tag verplant")
        assertThat(text(R.plurals.zk_tage_verplant, 1.5)).isEqualTo("1,5 Tage verplant")
    }

    @Test
    fun `Saldofarbe folgt den angezeigten Minuten, Sekunden zaehlen nicht`() {
        val farben = mutableMapOf<Long, Color>()
        var neutral = Color.Unspecified
        compose.setContent {
            ZeitkontoTheme(dunkel = false) {
                neutral = MaterialTheme.colorScheme.onSurface
                for (sekunden in listOf(-60L, -20L, 0L, 20L, 60L)) farben[sekunden] = saldoFarbe(Duration.ofSeconds(sekunden))
            }
        }
        compose.waitForIdle()
        assertThat(farben.getValue(-20)).isEqualTo(neutral)
        assertThat(farben.getValue(20)).isEqualTo(neutral)
        assertThat(farben.getValue(0)).isEqualTo(neutral)
        assertThat(farben.getValue(-60)).isEqualTo(ZusatzHell.negativ)
        assertThat(farben.getValue(60)).isEqualTo(ZusatzHell.positiv)
    }

    @Test
    fun `Tageswerte mit Plural - 1 Tag, 1,5 Tage`() {
        assertThat(Formatierung.pluralAnzahl(1.0)).isEqualTo(1)
        val r = context.resources
        assertThat(r.getQuantityString(R.plurals.einr_anspruch_anteilig_tage, Formatierung.pluralAnzahl(1.0), "1", 2026))
            .isEqualTo("Anspruch 2026: 1 Tag")
        assertThat(r.getQuantityString(R.plurals.einr_anspruch_anteilig_tage, Formatierung.pluralAnzahl(1.5), "1,5", 2026))
            .isEqualTo("Anspruch 2026: 1,5 Tage")
    }

    @Test
    fun `Urlaubstage und Gleittage in Einzahl und Mehrzahl`() {
        val r = context.resources
        fun text(id: Int, wert: Double) = r.getQuantityString(id, Formatierung.pluralAnzahl(wert), Formatierung.tage(wert))
        assertThat(text(R.plurals.url_urlaubstage, 1.0)).isEqualTo("1 Urlaubstag")
        assertThat(text(R.plurals.url_urlaubstage, 2.5)).isEqualTo("2,5 Urlaubstage")
        assertThat(text(R.plurals.abw_vorschau_urlaub, 1.0)).isEqualTo("Verbraucht 1 Urlaubstag")
        // Angezeigt wird gerundet: 0,999 erscheint als „1“ und ist damit Einzahl
        assertThat(text(R.plurals.zk_gleittage, 0.999)).isEqualTo("≈ 1 Gleittag")
        assertThat(text(R.plurals.zk_gleittage, 0.5)).isEqualTo("≈ 0,5 Gleittage")
    }

    @Test
    fun `Verfall-Hinweis sagt bei einem Tag 1 Tag`() {
        val konto = UrlaubsKonto(
            jahr = 2027, anspruch = 30.0, uebertrag = 1.0, verfallsdatum = LocalDate.of(2027, 3, 31),
            verfallen = 1.0, genommen = 0.0, geplant = 0.0, verfallDroht = true,
        )
        compose.setContent { ZeitkontoTheme { UrlaubScreen(UrlaubUiState(laden = false, jahr = 2027, konto = konto), UrlaubAktionen()) } }
        val text = "1 Tag Übertrag verfällt am 31.03.2027, wenn er nicht vorher genommen wird."
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test
    fun `Leere Urlaubsliste nennt den naechsten Schritt`() {
        val konto = UrlaubsKonto(
            jahr = 2027, anspruch = 30.0, uebertrag = 0.0, verfallsdatum = LocalDate.of(2027, 3, 31),
            verfallen = 0.0, genommen = 0.0, geplant = 0.0, verfallDroht = false,
        )
        compose.setContent { ZeitkontoTheme { UrlaubScreen(UrlaubUiState(laden = false, jahr = 2027, konto = konto), UrlaubAktionen()) } }
        val text = context.getString(R.string.url_keine)
        assertThat(text).contains("„Eintragen“")
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test
    fun `Stunden-Hinweis nennt nur das Zahlenformat - die Dezimaltastatur hat keinen Doppelpunkt`() {
        val hinweis = context.getString(R.string.fehler_stunden)
        assertThat(hinweis).contains("7,5")
        assertThat(hinweis).doesNotContain(":")
    }

    @Test
    fun `Deutsche Texte ohne Default und mit richtigem Ort fuer den Stichtag`() {
        assertThat(context.getString(R.string.einst_pausenstufen_hinweis)).doesNotContain("Default")
        assertThat(context.resources.getQuantityString(R.plurals.imp_vor_stichtag, 2, 2, "01.01.2026")).contains("in den Einstellungen")
    }
}

/** Leere Tage auf dem Tag-Screen sagen, wie man etwas anlegt. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "+w411dp-h1500dp")
class TagLeerTest : ViewModelTestBasis() {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Leerer Tag nennt die Knoepfe zum Anlegen`() {
        val vm = de.dsadm.zeitkonto.ui.tag.TagViewModel(
            androidx.lifecycle.SavedStateHandle(mapOf(de.dsadm.zeitkonto.ui.tag.TagViewModel.ARG_DATUM to "2026-11-25")),
            konto, buchungen, abwesenheiten, konfig, zeit, ids,
        ).verwaltet()
        val state = vm.uiState.warteAuf { !it.laden }
        compose.setContent { ZeitkontoTheme { de.dsadm.zeitkonto.ui.tag.TagScreen(state, vm) } }
        compose.onNodeWithText("Keine Buchungen – mit „+ Arbeit“ oder „+ Pause“ trägst du Zeiten nach.").assertIsDisplayed()
        compose.onNodeWithText("Keine Abwesenheit – über „Eintragen“ hinzufügen.").assertIsDisplayed()
    }
}
