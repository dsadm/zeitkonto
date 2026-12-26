package de.dsadm.zeitkonto.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import android.content.Context
import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.data.backup.AppInfo
import de.dsadm.zeitkonto.data.backup.AutoBackupEinstellung
import de.dsadm.zeitkonto.data.backup.AutoBackupSchalter
import de.dsadm.zeitkonto.data.backup.BackupCodec
import de.dsadm.zeitkonto.data.backup.BackupDateiname
import de.dsadm.zeitkonto.data.backup.BackupVerschluesselung
import de.dsadm.zeitkonto.data.backup.FehlerGrund
import de.dsadm.zeitkonto.data.backup.OrdnerDocumentsProvider
import de.dsadm.zeitkonto.data.backup.OrdnerZugriff
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import de.dsadm.zeitkonto.data.backup.SicherungsAnlass
import de.dsadm.zeitkonto.data.backup.SicherungsDienst
import de.dsadm.zeitkonto.data.backup.SicherungsErgebnis
import de.dsadm.zeitkonto.data.backup.TestGeheimnisse
import de.dsadm.zeitkonto.data.backup.TestZielFabrik
import de.dsadm.zeitkonto.data.backup.ZielTyp
import de.dsadm.zeitkonto.data.fremdimport.WorkingHoursImport
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.sicherung.PasswortFehler
import de.dsadm.zeitkonto.ui.sicherung.SicherungMeldung
import de.dsadm.zeitkonto.ui.sicherung.SicherungViewModel
import de.dsadm.zeitkonto.ui.sicherung.SicherungsVorgang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import de.dsadm.zeitkonto.ui.sicherung.VorschauFehler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

/** Gemeinsames Setup für Sicherungs-ViewModel und -Screen: echtes ViewModel mit Test-Ziel im Cache-Ordner. */
abstract class SicherungTestBasis : ViewModelTestBasis() {
    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected lateinit var sPrefs: SicherungPreferences
    protected lateinit var geheimnisse: TestGeheimnisse
    protected lateinit var fabrik: TestZielFabrik
    protected lateinit var dienst: SicherungsDienst
    protected lateinit var basis: File
    protected val server = MockWebServer()
    /** Wie in der App einer für alle ViewModels: überlebt das Verlassen der Seite. */
    protected val vorgang = SicherungsVorgang(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Before
    fun sicherungEinrichten() {
        sPrefs = SicherungPreferences(dataStore)
        geheimnisse = TestGeheimnisse()
        basis = File(context.cacheDir, "sicherung-vm-${UUID.randomUUID()}")
        fabrik = TestZielFabrik(context, geheimnisse, File(basis, "ziel"), File(basis, "lokal"))
        dienst = SicherungsDienst(db, prefs, sPrefs, geheimnisse, fabrik, zeit, AppInfo("1.2.3", "Testgerät"))
    }

    @After
    fun serverSchliessen() = server.close()

    protected fun vm(handle: SavedStateHandle = SavedStateHandle()) = SicherungViewModel(
        handle, sPrefs, prefs, dienst, fabrik, geheimnisse, OrdnerZugriff(context), AutoBackupEinstellung(context, prefs),
        WorkingHoursImport(context, db, dienst, zeit, ids), vorgang,
    ).verwaltet()

    protected fun konfig() = runBlocking { sPrefs.konfig.first() }
    protected fun zielEinrichten() = blockierend { sPrefs.setzeOrdner("content://test/ordner", "Test") }
    protected fun buchung(id: String) = blockierend {
        buchungen.speichern(Zeitbuchung(id, um(24, 8), um(24, 16), BERLIN, BuchungsTyp.ARBEIT))
    }

    /** Legt eine verschlüsselte Sicherung „eines anderen Geräts“ (eigener Salt, Schlüssel hier unbekannt) ins Ziel. */
    protected fun fremdeVerschluesselteSicherung(passwort: String): String {
        val datei = runBlocking { dienst.erstelleDatei() }
        val schluessel = BackupVerschluesselung.ableiten(passwort.toCharArray(), iterationen = 1_000)
        val name = BackupDateiname.erzeugen(zeit.jetzt(), "Tablet", "0badc0de")
        File(fabrik.ordner, name).apply { parentFile!!.mkdirs() }.writeBytes(BackupCodec.kodiere(datei, schluessel))
        return name
    }
}

/** Bildschirm „Sicherung“: Ziel, WebDAV-Formular, Verschlüsselung, Sichern, Wiederherstellen, Import. */
@RunWith(RobolectricTestRunner::class)
class SicherungViewModelTest : SicherungTestBasis() {

    // --- Ziel ---

    @Test
    fun `Ordner waehlen merkt Name und Freigabe, ein neuer Ordner gibt den alten frei`() {
        val ordner = File(basis, "saf").apply { mkdirs() }
        File(ordner, "NAS").mkdirs()
        File(ordner, "Drive").mkdirs()
        Robolectric.buildContentProvider(OrdnerDocumentsProvider::class.java)
            .create(ProviderInfo().apply { authority = OrdnerDocumentsProvider.AUTORITAET; exported = true; grantUriPermissions = true })
            .get().basis = ordner
        fun baum(name: String): Uri = DocumentsContract.buildTreeDocumentUri(OrdnerDocumentsProvider.AUTORITAET, "${OrdnerDocumentsProvider.WURZEL}/$name")
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }

        vm.ordnerGewaehlt(baum("NAS"))
        vm.uiState.warteAuf { it.konfig.ordnerUri == baum("NAS").toString() && !it.arbeitet }
        assertThat(konfig().ordnerName).isEqualTo("NAS")
        assertThat(context.contentResolver.persistedUriPermissions.map { it.uri }).containsExactly(baum("NAS"))

        vm.ordnerGewaehlt(baum("Drive"))
        vm.uiState.warteAuf { it.konfig.ordnerUri == baum("Drive").toString() && !it.arbeitet }
        assertThat(context.contentResolver.persistedUriPermissions.map { it.uri }).containsExactly(baum("Drive"))

        vm.zielEntfernen()
        vm.uiState.warteAuf { it.konfig.zielTyp == ZielTyp.KEIN && !it.arbeitet }
        assertThat(context.contentResolver.persistedUriPermissions).isEmpty()
    }

    @Test
    fun `Bis die Einstellungen gelesen sind, laedt die Seite`() {
        val vm = vm()
        assertThat(vm.uiState.value.laden).isTrue()
        assertThat(vm.uiState.warteAuf { !it.laden }.konfig.zielKonfiguriert).isFalse()
    }

    @Test
    fun `WebDAV nur mit https, gespeichert erst nach erfolgreicher Pruefung`() {
        server.start()
        fabrik.webDavServer = server.url("/dav").toString()
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.webDavOeffnen()
        vm.webDavAendern { it.copy(url = "http://nas.local/dav", benutzer = "david") }
        vm.webDavSpeichern("pw")
        assertThat(vm.uiState.warteAuf { it.webdav?.urlUngueltig == true }.webdav?.testet).isFalse()

        // falsche Zugangsdaten: Fehler im Formular, nichts gespeichert
        vm.webDavAendern { it.copy(url = "https://nas.local/dav") }
        server.enqueue(MockResponse.Builder().code(401).build())
        vm.webDavSpeichern("falsch")
        assertThat(vm.uiState.warteAuf { it.webdav?.fehler != null }.webdav?.fehler?.grund).isEqualTo(FehlerGrund.ANMELDUNG)
        assertThat(konfig().webdavUrl).isNull()

        // richtig: Formular schließt, Passwort nur verschlüsselt abgelegt
        server.enqueue(MockResponse.Builder().code(207).body("<d:multistatus xmlns:d=\"DAV:\"/>").build())
        vm.webDavSpeichern("richtig")
        vm.uiState.warteAuf { it.webdav == null && it.konfig.zielTyp == ZielTyp.WEBDAV }
        val k = konfig()
        assertThat(k.webdavUrl).isEqualTo("https://nas.local/dav")
        assertThat(k.webdavBenutzer).isEqualTo("david")
        assertThat(k.webdavPasswortGeheim).doesNotContain("richtig")
        assertThat(geheimnisse.entschluesseln(k.webdavPasswortGeheim!!)!!.toString(Charsets.UTF_8)).isEqualTo("richtig")
    }

    // --- Einstellungen ---

    @Test
    fun `WebDAV-Formular uebersteht das Prozessende, das Passwort nicht`() {
        server.start()
        fabrik.webDavServer = server.url("/dav").toString()
        val handle = SavedStateHandle()
        val vorher = vm(handle)
        vorher.uiState.warteAuf { !it.laden }
        vorher.webDavOeffnen()
        vorher.webDavAendern { it.copy(url = "https://nas.local/dav", benutzer = "david") }
        server.enqueue(MockResponse.Builder().code(401).build())
        vorher.webDavSpeichern("geheim-123")
        vorher.uiState.warteAuf { it.webdav?.fehler != null }

        val nachher = vm(handle)
        val f = nachher.uiState.warteAuf { it.webdav != null }.webdav!!
        assertThat(f.url).isEqualTo("https://nas.local/dav")
        assertThat(f.benutzer).isEqualTo("david")
        assertThat(f.testet).isFalse()
        assertThat(handle.keys().map { handle.get<Any>(it).toString() }.joinToString()).doesNotContain("geheim-123")
        nachher.webDavSchliessen()
        assertThat(handle.keys()).isEmpty()
    }

    @Test
    fun `Versionen, Automatik und Android-Backup`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        assertThat(vm.setzeVersionen("0")).isFalse()
        assertThat(vm.setzeVersionen("abc")).isFalse()
        assertThat(vm.setzeVersionen("1000")).isFalse()
        assertThat(vm.setzeVersionen(" 12 ")).isTrue()
        vm.uiState.warteAuf { it.konfig.versionen == 12 }
        vm.setzeAutomatisch(false)
        vm.uiState.warteAuf { !it.konfig.automatisch }
        vm.setzeAndroidAutoBackup(false)
        vm.uiState.warteAuf { !it.androidAutoBackup }
        // Der Agenten-Schalter folgt direkt nach dem DataStore-Wert
        runBlocking { withTimeout(10_000) { while (AutoBackupSchalter.aktiv(context)) delay(10) } }
    }

    @Test
    fun `Verschluesselung - Passwort pruefen, dann einrichten und wieder entfernen`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.verschluesselungDialog(true)
        vm.verschluesselungEinrichten("kurz", "kurz")
        assertThat(vm.uiState.warteAuf { it.passwortFehler != null }.passwortFehler).isEqualTo(PasswortFehler.ZU_KURZ)
        vm.verschluesselungEinrichten("lang-genug", "lang-genaU")
        assertThat(vm.uiState.warteAuf { it.passwortFehler == PasswortFehler.UNGLEICH }.passwortDialog).isTrue()
        vm.verschluesselungEinrichten("lang-genug", "lang-genug")
        val s = vm.uiState.warteAuf { it.meldung != null }
        assertThat(s.meldung).isEqualTo(SicherungMeldung.VerschluesselungAktiv)
        assertThat(s.passwortDialog).isFalse()
        assertThat(vm.uiState.warteAuf { it.konfig.verschluesselt }.konfig.schluesselGeheim).doesNotContain("lang-genug")
        vm.verschluesselungEntfernen()
        vm.uiState.warteAuf { !it.konfig.verschluesselt }
    }

    @Test
    fun `Bestehender Schluessel behaelt seine Iterationszahl, neu eingerichtet gilt die hoehere`() {
        zielEinrichten()
        val alt = BackupVerschluesselung.ableiten("lang-genug".toCharArray(), iterationen = BackupVerschluesselung.ITERATIONEN_BISHER)
        blockierend {
            sPrefs.setzeSchluessel(geheimnisse.verschluesseln(alt.schluessel), BackupVerschluesselung.b64(alt.salt), alt.iterationen)
        }
        fun gesicherteIterationen(): Int {
            val vorher = fabrik.ordner.listFiles().orEmpty().toSet()
            zeit.aktuell = zeit.aktuell.plusSeconds(60)
            assertThat(runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }).isInstanceOf(SicherungsErgebnis.Gesichert::class.java)
            val neu = (fabrik.ordner.listFiles().orEmpty().toSet() - vorher).single()
            return BackupVerschluesselung.huelle(neu.readBytes()).iterationen
        }
        assertThat(gesicherteIterationen()).isEqualTo(310_000)
        blockierend { dienst.verschluesselungEinrichten("lang-genug".toCharArray()) }
        assertThat(gesicherteIterationen()).isEqualTo(600_000)
    }

    // --- Passwortfelder ---

    @Test
    fun `Passwoerter bleiben im ViewModel und werden beim Schliessen geleert`() {
        val handle = SavedStateHandle()
        val vm = vm(handle)
        vm.uiState.warteAuf { !it.laden }
        val felder = vm.passwortFelder

        vm.webDavOeffnen()
        felder.webDav.setTextAndPlaceCursorAtEnd("geheim-webdav")
        assertThat(handle.keys().map { handle.get<Any>(it).toString() }.joinToString()).doesNotContain("geheim-webdav")
        vm.webDavSchliessen()
        assertThat(felder.webDav.text.toString()).isEmpty()

        vm.verschluesselungDialog(true)
        felder.neu.setTextAndPlaceCursorAtEnd("kurz")
        felder.wiederholung.setTextAndPlaceCursorAtEnd("kurz")
        vm.verschluesselungEinrichten("kurz", "kurz")
        // Eingabefehler: Dialog bleibt offen, Eingaben auch
        assertThat(felder.neu.text.toString()).isEqualTo("kurz")
        vm.verschluesselungDialog(false)
        assertThat(felder.neu.text.toString()).isEmpty()
        assertThat(felder.wiederholung.text.toString()).isEmpty()

        vm.verschluesselungDialog(true)
        felder.neu.setTextAndPlaceCursorAtEnd("lang-genug")
        felder.wiederholung.setTextAndPlaceCursorAtEnd("lang-genug")
        vm.verschluesselungEinrichten("lang-genug", "lang-genug")
        assertThat(felder.neu.text.toString()).isEmpty()
        assertThat(felder.wiederholung.text.toString()).isEmpty()

        felder.wiederherstellung.setTextAndPlaceCursorAtEnd("altes-passwort")
        vm.wiederherstellungSchliessen()
        assertThat(felder.wiederherstellung.text.toString()).isEmpty()
    }

    // --- Sichern ---

    @Test
    fun `Jetzt sichern - ohne Ziel, gesichert, unveraendert, Fehler`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.jetztSichern()
        assertThat(vm.uiState.warteAuf { it.meldung != null }.meldung).isEqualTo(SicherungMeldung.KeinZiel)
        vm.meldungGelesen()

        zielEinrichten()
        buchung("a")
        vm.jetztSichern()
        assertThat(vm.uiState.warteAuf { it.meldung != null }.meldung).isInstanceOf(SicherungMeldung.Gesichert::class.java)
        vm.meldungGelesen()
        // Ohne Änderung überspringt nur die automatische Sicherung, manuell wird immer geschrieben
        assertThat(runBlocking { dienst.sichern(SicherungsAnlass.AUTOMATISCH) }).isEqualTo(SicherungsErgebnis.Unveraendert)

        fabrik.defekt = true
        vm.jetztSichern()
        val fehler = vm.uiState.warteAuf { it.meldung != null }.meldung as SicherungMeldung.Fehler
        assertThat(fehler.info.grund).isEqualTo(FehlerGrund.NICHT_ERREICHBAR)
    }

    // --- Wiederherstellen ---

    @Test
    fun `Wiederherstellen einer verschluesselten Sicherung eines anderen Geraets`() {
        zielEinrichten()
        buchung("vom-anderen-geraet")
        val name = fremdeVerschluesselteSicherung("anderes-geraet")
        blockierend { buchungen.loeschen("vom-anderen-geraet") }

        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.wiederherstellungOeffnen()
        val liste = vm.uiState.warteAuf { it.wiederherstellung?.liste != null }.wiederherstellung!!.liste!!
        val eintrag = liste.single { it.name == name }

        vm.auswaehlen(eintrag)
        assertThat(vm.uiState.warteAuf { it.wiederherstellung?.passwortNoetig == true }.wiederherstellung?.fehler).isNull()
        vm.passwortEingeben("falsch")
        vm.uiState.warteAuf { it.wiederherstellung?.fehler == VorschauFehler.FALSCHES_PASSWORT }
        vm.passwortEingeben("anderes-geraet")
        val vorschau = vm.uiState.warteAuf { it.wiederherstellung?.vorschau != null }.wiederherstellung!!.vorschau!!
        assertThat(vorschau.anzahlBuchungen).isEqualTo(1)
        assertThat(vorschau.verschluesselt).isTrue()

        vm.wiederherstellen()
        assertThat(vm.uiState.warteAuf { it.meldung != null }.meldung).isEqualTo(SicherungMeldung.Wiederhergestellt)
        assertThat(vm.uiState.value.wiederherstellung).isNull()
        val aktiv = runBlocking { db.zeitbuchungDao().alleRoh() }.filter { it.deletedAt == null }.map { it.id }
        assertThat(aktiv).contains("vom-anderen-geraet")
    }

    @Test
    fun `Verlassen der Seite bricht die Wiederherstellung nicht ab`() {
        zielEinrichten()
        buchung("gesichert")
        val name = runBlocking { (dienst.sichern(SicherungsAnlass.MANUELL) as SicherungsErgebnis.Gesichert).name }
        blockierend { buchungen.loeschen("gesichert") }

        // ViewModel in einem eigenen Store, damit es wie beim Zurück-Navigieren beendet werden kann
        val store = ViewModelStore()
        val vm = vm()
        store.put("sicherung", vm)
        vm.uiState.warteAuf { !it.laden }
        vm.wiederherstellungOeffnen()
        val eintrag = vm.uiState.warteAuf { it.wiederherstellung?.liste != null }.wiederherstellung!!.liste!!.single { it.name == name }
        vm.auswaehlen(eintrag)
        vm.uiState.warteAuf { it.wiederherstellung?.vorschau != null }
        vm.wiederherstellen()
        store.clear() // Zurück: viewModelScope ist beendet

        // Die neu geöffnete Seite zeigt das Ergebnis, die Daten sind vollständig zurück
        val neu = vm()
        assertThat(neu.uiState.warteAuf { it.meldung != null }.meldung).isEqualTo(SicherungMeldung.Wiederhergestellt)
        val aktiv = runBlocking { db.zeitbuchungDao().alleRoh() }.filter { it.deletedAt == null }.map { it.id }
        assertThat(aktiv).contains("gesichert")
        neu.meldungGelesen()
        assertThat(neu.uiState.warteAuf { it.meldung == null }.arbeitet).isFalse()
    }

    @Test
    fun `Zurueck aus der Vorschau und unlesbare Datei`() {
        zielEinrichten()
        val name = BackupDateiname.erzeugen(zeit.jetzt(), "Tablet", "0badc0de")
        File(fabrik.ordner, name).apply { parentFile!!.mkdirs() }.writeText("kein json")
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.wiederherstellungOeffnen()
        val eintrag = vm.uiState.warteAuf { it.wiederherstellung?.liste != null }.wiederherstellung!!.liste!!.single { it.name == name }
        vm.auswaehlen(eintrag)
        vm.uiState.warteAuf { it.wiederherstellung?.fehler == VorschauFehler.UNLESBAR }
        vm.auswahlZurueck()
        assertThat(vm.uiState.warteAuf { it.wiederherstellung?.auswahl == null }.wiederherstellung?.fehler).isNull()
        vm.wiederherstellungSchliessen()
        vm.uiState.warteAuf { it.wiederherstellung == null }
    }

    // --- Import ---

    @Test
    fun `Import aus WorkingHours - Vorschau, Bestaetigung und unlesbare Datei`() {
        val json = File(basis, "workinghours.json").apply {
            parentFile!!.mkdirs()
            writeText(WORKINGHOURS)
        }
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.fremdImportGewaehlt(json.toUri())
        val plan = vm.uiState.warteAuf { it.fremdImport?.laedt == false }.fremdImport!!
        assertThat(plan.unlesbar).isFalse()
        assertThat(plan.plan).isNotNull()
        vm.fremdImportBestaetigen()
        val meldung = vm.uiState.warteAuf { it.meldung != null }.meldung as SicherungMeldung.Importiert
        assertThat(meldung.anzahl).isGreaterThan(0)
        assertThat(vm.uiState.value.fremdImport).isNull()

        vm.fremdImportGewaehlt(File(basis, "gibt-es-nicht.json").toUri())
        assertThat(vm.uiState.warteAuf { it.fremdImport?.laedt == false }.fremdImport!!.unlesbar).isTrue()
        vm.fremdImportSchliessen()
        assertThat(vm.uiState.warteAuf { it.fremdImport == null }.fremdImport).isNull()
    }

    private companion object {
        const val WORKINGHOURS = """{"quelle":"WorkingHours (.wh)","exportiert":"2026-11-29T18:41:52","zeitbuchungen":[
            {"datum":"2026-11-10","beginn":"08:00","ende":"16:30","typ":"ARBEIT","notiz":""},
            {"datum":"2026-11-11","beginn":"07:45","ende":"16:00","typ":"ARBEIT","notiz":""}]}"""
    }
}
