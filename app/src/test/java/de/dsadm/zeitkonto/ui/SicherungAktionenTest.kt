package de.dsadm.zeitkonto.ui

import de.dsadm.zeitkonto.R
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.backup.BackupEintrag
import de.dsadm.zeitkonto.data.backup.BackupQuelle
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.ZielTyp
import de.dsadm.zeitkonto.ui.sicherung.PasswortFelder
import de.dsadm.zeitkonto.ui.sicherung.SicherungAktionen
import de.dsadm.zeitkonto.ui.sicherung.SicherungScreen
import de.dsadm.zeitkonto.ui.sicherung.SicherungUiState
import de.dsadm.zeitkonto.ui.sicherung.WebDavFormular
import de.dsadm.zeitkonto.ui.sicherung.Wiederherstellung
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Zeichnet auf, welche Aktion der Sicherungs-Screen auslöst. */
class AufzeichnendeSicherung : SicherungAktionen {
    override val passwortFelder = PasswortFelder()
    val aufrufe = mutableListOf<String>()
    private fun merke(aufruf: String) { aufrufe.add(aufruf) }

    override fun meldungGelesen() = merke("meldungGelesen")
    override fun webDavOeffnen() = merke("webDavOeffnen")
    override fun webDavAendern(aenderung: (WebDavFormular) -> WebDavFormular) = merke("webDavAendern")
    override fun webDavSchliessen() = merke("webDavSchliessen")
    override fun webDavSpeichern(passwort: String) = merke("webDavSpeichern")
    override fun zielEntfernen() = merke("zielEntfernen")
    override fun setzeAutomatisch(an: Boolean) = merke("automatisch $an")
    override fun setzeVersionen(text: String): Boolean { merke("versionen $text"); return true }
    override fun setzeAndroidAutoBackup(an: Boolean) = merke("androidBackup $an")
    override fun verschluesselungDialog(offen: Boolean) = merke("verschluesselungDialog $offen")
    override fun verschluesselungEinrichten(passwort: String, wiederholung: String) = merke("verschluesselungEinrichten")
    override fun verschluesselungEntfernen() = merke("verschluesselungEntfernen")
    override fun jetztSichern() = merke("jetztSichern")
    override fun wiederherstellungOeffnen() = merke("wiederherstellungOeffnen")
    override fun wiederherstellungSchliessen() = merke("wiederherstellungSchliessen")
    override fun auswaehlen(e: BackupEintrag) = merke("auswaehlen ${e.name}")
    override fun passwortEingeben(passwort: String) = merke("passwortEingeben")
    override fun auswahlZurueck() = merke("auswahlZurueck")
    override fun wiederherstellen() = merke("wiederherstellen")
    override fun fremdImportSchliessen() = merke("fremdImportSchliessen")
    override fun fremdImportBestaetigen() = merke("fremdImportBestaetigen")
}

/** Der Sicherungs-Screen mit festem Zustand – ohne Datenbank, DataStore und ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "+w411dp-h3000dp")
class SicherungAktionenTest {
    @get:Rule
    val compose = createComposeRule()

    private val mitOrdner = SicherungUiState(
        konfig = SicherungKonfig(zielTyp = ZielTyp.ORDNER, ordnerUri = "content://test/ordner", ordnerName = "Test"),
    )

    private fun zeigen(s: SicherungUiState): AufzeichnendeSicherung {
        val aktionen = AufzeichnendeSicherung()
        compose.setContent { ZeitkontoTheme { Surface { SicherungScreen(s, aktionen, onOrdnerWaehlen = {}) } } }
        return aktionen
    }

    @Test
    fun `Sichern und Wiederherstellen loesen die Aktionen aus`() {
        val aktionen = zeigen(mitOrdner)
        compose.onNodeWithTag("jetzt_sichern").performClick()
        compose.onNodeWithTag("wiederherstellen").performClick()
        compose.onNodeWithTag("webdav").performClick()
        assertThat(aktionen.aufrufe).containsExactly("jetztSichern", "wiederherstellungOeffnen", "webDavOeffnen").inOrder()
    }

    @Test
    fun `Waehrend einer Sicherung sind beide Hauptaktionen gesperrt`() {
        zeigen(mitOrdner.copy(arbeitet = true))
        compose.onNodeWithTag("jetzt_sichern").assertIsNotEnabled()
        compose.onNodeWithTag("wiederherstellen").assertIsNotEnabled()
    }

    private fun t(id: Int) = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

    @Test
    fun `Untertitel zeigen den Zustand, Erklaerungen stehen im Footer`() {
        zeigen(mitOrdner.copy(androidAutoBackup = false))
        compose.onNodeWithText(t(R.string.sich_automatisch_an)).assertIsDisplayed()
        // Verschlüsseln und Android-Backup sind aus
        compose.onAllNodesWithText(t(R.string.einst_aus)).assertCountEquals(2)
        compose.onNodeWithText(t(R.string.sich_fuss_automatisch)).assertIsDisplayed()
        compose.onNodeWithText(t(R.string.sich_fuss_android)).assertIsDisplayed()
        // Kein Fachjargon
        compose.onNodeWithText("AES", substring = true).assertDoesNotExist()
    }

    @Test
    fun `Eingeschaltet zeigt An statt einer Beschreibung`() {
        val k = mitOrdner.konfig.copy(automatisch = false, schluesselGeheim = "test:x", schluesselSalt = "s")
        zeigen(mitOrdner.copy(konfig = k))
        compose.onAllNodesWithText(t(R.string.zustand_an)).assertCountEquals(2)
        compose.onNodeWithText(t(R.string.einst_aus)).assertIsDisplayed()
        compose.onNodeWithText(t(R.string.sich_automatisch_an)).assertDoesNotExist()
    }

    @Test
    fun `Verschluesselung ausschalten fragt erst nach`() {
        val k = mitOrdner.konfig.copy(schluesselGeheim = "test:x", schluesselSalt = "s")
        val aktionen = zeigen(mitOrdner.copy(konfig = k))
        compose.onNodeWithText(t(R.string.sich_verschluesseln)).performClick()
        assertThat(aktionen.aufrufe).isEmpty()
        compose.onNodeWithTag("verschluesselung_aus_ok").performClick()
        assertThat(aktionen.aufrufe).containsExactly("verschluesselungEntfernen")
    }

    @Test
    fun `Import ist waehrend einer Sicherung sichtbar gesperrt`() {
        zeigen(mitOrdner.copy(arbeitet = true))
        compose.onNodeWithTag("fremd_import").assertIsNotEnabled()
    }

    @Test
    fun `Waehrend des Ladens kein kein Ziel`() {
        zeigen(SicherungUiState(laden = true))
        compose.onNodeWithText(t(R.string.sich_kein_ziel)).assertDoesNotExist()
        compose.onNodeWithTag("jetzt_sichern").assertDoesNotExist()
    }

    @Test
    fun `Eintrag der Wiederherstellungsliste waehlt die Sicherung`() {
        val eintrag = BackupEintrag(BackupQuelle.ZIEL, "zeitkonto-1.json", null, "Pixel")
        val aktionen = zeigen(mitOrdner.copy(wiederherstellung = Wiederherstellung(liste = listOf(eintrag))))
        compose.onNodeWithTag("backup_zeitkonto-1.json").performClick()
        assertThat(aktionen.aufrufe).containsExactly("auswaehlen zeitkonto-1.json")
    }
}
