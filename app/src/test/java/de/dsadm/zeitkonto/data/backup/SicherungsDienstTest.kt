package de.dsadm.zeitkonto.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Duration
import java.time.LocalTime
import java.util.Base64
import java.util.UUID

/** Unverschlüsselte Ablage mit Präfix – genügt, um die Abläufe ohne Android Keystore zu testen. */
class TestGeheimnisse : GeheimnisSpeicher {
    var verfuegbar = true
    override fun verschluesseln(klartext: ByteArray) = "test:" + Base64.getEncoder().encodeToString(klartext)
    override fun entschluesseln(text: String): ByteArray? =
        if (verfuegbar && text.startsWith("test:")) Base64.getDecoder().decode(text.removePrefix("test:")) else null
}

class TestZielFabrik(context: Context, geheimnisse: GeheimnisSpeicher, val ordner: File, val lokalOrdner: File) :
    SicherungsZielFabrik(context, OkHttpClient(), geheimnisse) {
    var defekt = false
    /** Was ein defektes Ziel beim Schreiben wirft. */
    var fehler: () -> Throwable = { SicherungsFehler(FehlerGrund.NICHT_ERREICHBAR) }
    override fun ziel(k: SicherungKonfig): SicherungsZiel? = when {
        !k.zielKonfiguriert -> null
        defekt -> object : SicherungsZiel by LokalesZiel(ordner) {
            override suspend fun schreiben(name: String, inhalt: ByteArray) = throw fehler()
        }
        else -> LokalesZiel(ordner)
    }
    override fun lokal(): SicherungsZiel = LokalesZiel(lokalOrdner)

    /** Leitet WebDAV-Verbindungstests auf einen lokalen (http-)Testserver um. */
    var webDavServer: String? = null
    override fun webDav(url: String, benutzer: String, passwort: String): WebDavZiel =
        webDavServer?.let { WebDavZiel(it, benutzer, passwort, OkHttpClient()) } ?: super.webDav(url, benutzer, passwort)
}

@RunWith(RobolectricTestRunner::class)
class SicherungsDienstTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var sPrefs: SicherungPreferences
    private lateinit var geheimnisse: TestGeheimnisse
    private lateinit var fabrik: TestZielFabrik
    private lateinit var dienst: SicherungsDienst

    @Before
    fun setUp() {
        sPrefs = SicherungPreferences(dataStore)
        geheimnisse = TestGeheimnisse()
        val basis = File(context.cacheDir, "sicherung-${UUID.randomUUID()}")
        fabrik = TestZielFabrik(context, geheimnisse, File(basis, "ziel"), File(basis, "lokal"))
        dienst = SicherungsDienst(db, prefs, sPrefs, geheimnisse, fabrik, zeit, AppInfo("1.2.3", "Testgerät"))
    }

    private fun zielEinrichten() = blockierend { sPrefs.setzeOrdner("content://test/ordner", "Test") }
    private fun dateien() = fabrik.ordner.listFiles()?.map { it.name }?.sorted().orEmpty()

    /** Dateiname-Endung dieses Testgeräts: Kürzel plus Kennung aus der Geräte-Id. */
    private val ich: String get() = "Testger-t_" + BackupDateiname.kennung(runBlocking { sPrefs.geraetId() })
    private fun buchung(id: String, tag: Int) = blockierend {
        buchungen.speichern(Zeitbuchung(id, um(tag, 8), um(tag, 16, 30), BERLIN, BuchungsTyp.ARBEIT))
    }

    @Test
    fun `Ohne Ziel wird nichts gesichert`() {
        assertThat(runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }).isEqualTo(SicherungsErgebnis.KeinZiel)
    }

    @Test
    fun `Sicherung schreibt JSON mit Kopfdaten und allen Daten`() {
        zielEinrichten()
        buchung("a", 24)
        val e = runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        assertThat(e).isInstanceOf(SicherungsErgebnis.Gesichert::class.java)
        val name = (e as SicherungsErgebnis.Gesichert).name
        assertThat(name).isEqualTo("zeitkonto-20261125-070000-$ich.json")
        val json = BackupJson.json.parseToJsonElement(File(fabrik.ordner, name).readText()).jsonObject
        assertThat(json["schemaVersion"].toString()).isEqualTo("1")
        assertThat(json["appVersion"].toString()).isEqualTo("\"1.2.3\"")
        assertThat(json.containsKey("geraetId")).isTrue()
        val datei = runBlocking { dienst.dekodiere(File(fabrik.ordner, name).readBytes(), null) }.first
        assertThat(datei.daten.zeitbuchungen.map { it.id }).containsExactly("a")
        assertThat(datei.daten.einstellungen).isNotNull()
        assertThat(datei.daten.arbeitszeitmodelle).hasSize(1)
        val k = runBlocking { sPrefs.konfig.first() }
        assertThat(k.letzteSicherung).isEqualTo(zeit.jetzt())
        assertThat(k.letzterFehler).isNull()
    }

    @Test
    fun `Automatische Sicherung nur bei Aenderungen, alte Versionen werden entfernt`() {
        zielEinrichten()
        blockierend { sPrefs.setzeVersionen(2) }
        assertThat(runBlocking { dienst.sichern(SicherungsAnlass.AUTOMATISCH) }).isInstanceOf(SicherungsErgebnis.Gesichert::class.java)
        zeit.vor(Duration.ofMinutes(1))
        assertThat(runBlocking { dienst.sichern(SicherungsAnlass.AUTOMATISCH) }).isEqualTo(SicherungsErgebnis.Unveraendert)
        buchung("b", 24)
        zeit.vor(Duration.ofMinutes(1))
        assertThat(runBlocking { dienst.sichern(SicherungsAnlass.AUTOMATISCH) }).isInstanceOf(SicherungsErgebnis.Gesichert::class.java)
        buchung("c", 23)
        zeit.vor(Duration.ofMinutes(1))
        runBlocking { dienst.sichern(SicherungsAnlass.AUTOMATISCH) }
        assertThat(dateien()).containsExactly(
            "zeitkonto-20261125-070200-$ich.json",
            "zeitkonto-20261125-070300-$ich.json",
        ).inOrder()
    }

    @Test
    fun `Sicherungen anderer Geraete werden beim Aufraeumen nicht geloescht`() {
        zielEinrichten()
        blockierend { sPrefs.setzeVersionen(1) }
        fabrik.ordner.mkdirs()
        File(fabrik.ordner, "zeitkonto-20250101-120000-Altes-Telefon.json").writeText("{}")
        // Zweites Gerät gleichen Modells und eine ältere eigene Datei ohne Kennung
        File(fabrik.ordner, "zeitkonto-20250102-120000-Testger-t_00000000.json").writeText("{}")
        File(fabrik.ordner, "zeitkonto-20250103-120000-Testger-t.json").writeText("{}")
        runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        zeit.vor(Duration.ofMinutes(1))
        runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        assertThat(dateien()).containsExactly(
            "zeitkonto-20250101-120000-Altes-Telefon.json",
            "zeitkonto-20250102-120000-Testger-t_00000000.json",
            "zeitkonto-20250103-120000-Testger-t.json",
            "zeitkonto-20261125-070100-$ich.json",
        )
    }

    @Test
    fun `Fehler wird als Status gespeichert`() {
        zielEinrichten()
        fabrik.defekt = true
        val e = runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        assertThat((e as SicherungsErgebnis.Fehler).info.grund).isEqualTo(FehlerGrund.NICHT_ERREICHBAR)
        val k = runBlocking { sPrefs.konfig.first() }
        assertThat(FehlerInfo.ausText(k.letzterFehler!!).grund).isEqualTo(FehlerGrund.NICHT_ERREICHBAR)
        assertThat(k.letzteSicherung).isNull()
    }

    @Test
    fun `Abbruch ist kein Fehler`() {
        zielEinrichten()
        fabrik.defekt = true
        fabrik.fehler = { kotlinx.coroutines.CancellationException("Auftrag gestoppt") }
        org.junit.Assert.assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            runBlocking { dienst.sichern(SicherungsAnlass.AUTOMATISCH) }
        }
        assertThat(runBlocking { sPrefs.konfig.first() }.letzterFehler).isNull()
    }

    @Test
    fun `Rohe Exception-Texte landen nicht im Status`() {
        zielEinrichten()
        fabrik.defekt = true
        fabrik.fehler = { java.net.UnknownHostException("Unable to resolve host \"nas.local\"") }
        val e = runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) } as SicherungsErgebnis.Fehler
        assertThat(e.info).isEqualTo(FehlerInfo(FehlerGrund.NICHT_ERREICHBAR))
        assertThat(runBlocking { sPrefs.konfig.first() }.letzterFehler).isEqualTo("NICHT_ERREICHBAR")
    }

    @Test
    fun `Verschluesselte Sicherung - gleiches Geraet ohne, anderes Geraet mit Passwort`() {
        zielEinrichten()
        buchung("a", 24)
        runBlocking { dienst.verschluesselungEinrichten("sehr-geheim".toCharArray()) }
        val name = (runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) } as SicherungsErgebnis.Gesichert).name
        val inhalt = File(fabrik.ordner, name).readBytes()
        assertThat(BackupVerschluesselung.istVerschluesselt(inhalt)).isTrue()
        assertThat(inhalt.toString(Charsets.UTF_8)).doesNotContain("zeitbuchungen")

        // gleiches Gerät: gespeicherter Schlüssel genügt
        assertThat(runBlocking { dienst.dekodiere(inhalt, null) }.second).isTrue()

        // „anderes Gerät“: kein Schlüssel vorhanden
        runBlocking { dienst.verschluesselungEntfernen() }
        assertThrows(PasswortNoetigException::class.java) { runBlocking { dienst.dekodiere(inhalt, null) } }
        assertThrows(FalschesPasswortException::class.java) { runBlocking { dienst.dekodiere(inhalt, "falsch".toCharArray()) } }
        val (datei, _) = runBlocking { dienst.dekodiere(inhalt, "sehr-geheim".toCharArray()) }
        assertThat(datei.daten.zeitbuchungen.map { it.id }).containsExactly("a")
    }

    @Test
    fun `Wiederherstellen loescht die gewaehlte Sicherung nicht, auch am Versionslimit`() {
        zielEinrichten()
        blockierend { sPrefs.setzeVersionen(2) }
        buchung("a", 24)
        runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        zeit.vor(Duration.ofMinutes(1))
        buchung("b", 23)
        runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        val aelteste = runBlocking { dienst.liste() }.filter { it.quelle == BackupQuelle.ZIEL }.minBy { it.erstelltAm!! }

        zeit.vor(Duration.ofMinutes(1))
        runBlocking { dienst.wiederherstellen(aelteste, null) }
        assertThat(runBlocking { buchungen.alle.first() }.map { it.id }).containsExactly("a")
        // Gewählte Sicherung ist noch da, die Sicherung vor dem Ersetzen kam hinzu
        assertThat(dateien()).contains(aelteste.name)
        assertThat(dateien()).hasSize(3)

        // Die nächste normale Sicherung räumt wieder auf das Limit auf
        zeit.vor(Duration.ofMinutes(1))
        runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        assertThat(dateien()).hasSize(2)
    }

    @Test
    fun `Wiederherstellen der aeltesten lokalen Kopie behaelt sie`() {
        buchung("a", 24)
        repeat(SicherungsDienst.LOKALE_KOPIEN) {
            runBlocking { dienst.sicherheitskopie() }
            zeit.vor(Duration.ofMinutes(1))
        }
        val aelteste = runBlocking { dienst.liste() }.filter { it.quelle == BackupQuelle.LOKAL }.minBy { it.erstelltAm!! }
        runBlocking { dienst.wiederherstellen(aelteste, null) }
        assertThat(fabrik.lokalOrdner.listFiles()!!.map { it.name }).contains(aelteste.name)
    }

    @Test
    fun `Wiederherstellen ersetzt die Daten, vorher Sicherheitskopie`() {
        zielEinrichten()
        buchung("a", 24)
        runBlocking { dienst.sichern(SicherungsAnlass.MANUELL) }
        // Stand danach ändern
        zeit.vor(Duration.ofMinutes(5))
        buchung("b", 23)
        blockierend { buchungen.loeschen("a") }

        val liste = runBlocking { dienst.liste() }
        val eintrag = liste.single { it.quelle == BackupQuelle.ZIEL }
        val vorschau = runBlocking { dienst.vorschau(eintrag, null) }
        assertThat(vorschau.anzahlBuchungen).isEqualTo(1)
        assertThat(vorschau.geraetName).isEqualTo("Testgerät")

        zeit.vor(Duration.ofMinutes(1))
        runBlocking { dienst.wiederherstellen(eintrag, null) }
        val aktiv = runBlocking { buchungen.alle.first() }
        assertThat(aktiv.map { it.id }).containsExactly("a")
        // Sicherheitskopie lokal und zusätzlich auf dem Ziel
        assertThat(fabrik.lokalOrdner.listFiles()!!.size).isEqualTo(1)
        assertThat(dateien()).hasSize(2)
        val kopie = runBlocking { dienst.liste() }.first { it.quelle == BackupQuelle.LOKAL }
        assertThat(runBlocking { dienst.vorschau(kopie, null) }.anzahlBuchungen).isEqualTo(1) // nur „b“ war aktiv
    }

    @Test
    fun `Import einer Datei im Schema 1 von einem anderen Geraet`() {
        val text = javaClass.getResource("/backup/backup-schema1.json")!!.readBytes()
        val (datei, verschluesselt) = runBlocking { dienst.dekodiere(text, null) }
        assertThat(verschluesselt).isFalse()
        runBlocking { dienst.importieren(datei) }
        runBlocking {
            assertThat(konfig.einstellungen.first()?.bundesland).isEqualTo(Bundesland.BAYERN)
            assertThat(konfig.einstellungen.first()?.startsaldo).isEqualTo(Duration.ofMinutes(750))
            assertThat(buchungen.alle.first().map { it.id }).containsExactly("b-1", "b-2")
            assertThat(db.zeitbuchungDao().alleRoh()).hasSize(3) // gelöschte bleiben als Historie erhalten
            assertThat(abwesenheiten.alle.first().single().blockId).isEqualTo("block-1")
            assertThat(konfig.jahreskonfigs.first().single().uebertragVorjahr).isEqualTo(3.5)
            assertThat(prefs.einstellungen.first().erinnerungUhrzeit).isEqualTo(LocalTime.of(20, 30))
        }
    }
}
