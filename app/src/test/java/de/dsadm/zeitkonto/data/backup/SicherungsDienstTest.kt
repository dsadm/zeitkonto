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

    /**
     * Jedes Feld jeder Tabelle übersteht Sichern und Wiederherstellen. Alle Felder sind befüllt (auch
     * die optionalen, gelöschte Zeilen inklusive): Fehlt ein neues Feld im Backup-Format, schlägt
     * dieser Test fehl statt dass es beim Wiederherstellen still verloren geht.
     */
    @Test
    fun `Rundreise ueber Sicherung und Wiederherstellung erhaelt alle Felder`() {
        val t0 = java.time.Instant.parse("2026-03-01T07:15:30Z")
        val t1 = java.time.Instant.parse("2026-03-02T08:00:00Z")
        val t2 = java.time.Instant.parse("2026-03-03T09:45:00Z")
        val tag = java.time.LocalDate.of(2026, 3, 4)
        runBlocking {
            db.einstellungenDao().leeren()
            db.einstellungenDao().einfuegen(
                listOf(
                    de.dsadm.zeitkonto.data.db.EinstellungenEntity(
                        bundesland = Bundesland.BAYERN, mariaeHimmelfahrtBayern = false, augsburgerFriedensfest = true,
                        fronleichnamSachsenThueringen = true, sondertagregel = de.dsadm.zeitkonto.domain.model.Sondertagregel.GANZER_TAG,
                        pausenautomatik = false, pause1AbMinuten = 361, pause1Minuten = 31, pause2AbMinuten = 541, pause2Minuten = 46,
                        maxTagesarbeitszeitMinuten = 599, saldoObergrenzeMinuten = 2400, startsaldoMinuten = -75,
                        stichtag = tag.minusDays(60), urlaubsanspruchJahr = 27.5, eintrittsdatum = tag.minusDays(90),
                        verfallMonat = 4, verfallTag = 15, verfallHinweisVorlaufTage = 21, createdAt = t0, updatedAt = t1, deletedAt = null,
                    ),
                ),
            )
            db.arbeitszeitmodellDao().leeren()
            db.arbeitszeitmodellDao().einfuegen(
                listOf(de.dsadm.zeitkonto.data.db.ArbeitszeitmodellEntity("m1", tag.minusDays(60), 481, 482, 483, 484, 300, 60, 30, t0, t1, t2)),
            )
            db.zeitbuchungDao().einfuegen(
                listOf(de.dsadm.zeitkonto.data.db.ZeitbuchungEntity("z1", t0, t1, "America/New_York", BuchungsTyp.PAUSE, "Notiz z", t0, t1, t2)),
            )
            db.abwesenheitDao().einfuegen(
                listOf(
                    de.dsadm.zeitkonto.data.db.AbwesenheitEntity(
                        "a1", tag, de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp.DIENSTREISE, de.dsadm.zeitkonto.domain.model.Umfang.HALB,
                        245, "Notiz a", "block-1", t0, t1, t2,
                    ),
                ),
            )
            db.tagesinfoDao().einfuegen(listOf(de.dsadm.zeitkonto.data.db.TagesinfoEntity("t1", tag, true, t0, t1, t2)))
            db.jahreskonfigDao().einfuegen(listOf(de.dsadm.zeitkonto.data.db.JahreskonfigEntity("j1", 2031, 28.5, 3.5, 1.5, t0, t1, t2)))
        }
        blockierend {
            prefs.setzeErinnerungAktiv(false)
            prefs.setzeEintragErinnerung(false)
        }
        fun stand() = runBlocking {
            listOf(
                db.zeitbuchungDao().alleRoh(), db.abwesenheitDao().alleRoh(), db.tagesinfoDao().alleRoh(),
                db.arbeitszeitmodellDao().alleRoh(), db.jahreskonfigDao().alleRoh(), db.einstellungenDao().alleRoh(),
            ) to prefs.einstellungen.first().let { it.erinnerungAktiv to it.eintragErinnerungAktiv }
        }
        val vorher = stand()

        // Über das Dateiformat (JSON) hin und zurück, dann alles ersetzen
        val bytes = BackupCodec.kodiere(runBlocking { dienst.erstelleDatei() }, null)
        runBlocking {
            db.zeitbuchungDao().leeren(); db.abwesenheitDao().leeren(); db.tagesinfoDao().leeren(); db.jahreskonfigDao().leeren()
            prefs.setzeErinnerungAktiv(true)
            prefs.setzeEintragErinnerung(true)
            dienst.importieren(dienst.dekodiere(bytes, null).first)
        }
        assertThat(stand()).isEqualTo(vorher)
    }

    @Test
    fun `Ungueltige Zeitzone oder Verfallsdatum wird abgelehnt, bevor etwas geloescht wird`() {
        val text = javaClass.getResource("/backup/backup-schema1.json")!!.readBytes()
        val datei = runBlocking { dienst.dekodiere(text, null) }.first
        buchung("bleibt", 24)
        val d = datei.daten
        val einstellungen = d.einstellungen!!
        val kaputt = listOf(
            d.copy(zeitbuchungen = d.zeitbuchungen.map { it.copy(zeitzone = "Europa/Nirgendwo") }),
            d.copy(einstellungen = einstellungen.copy(verfallMonat = 13)),
            d.copy(einstellungen = einstellungen.copy(verfallMonat = 4, verfallTag = 31)),
        )
        kaputt.forEach { daten ->
            assertThrows(UngueltigeDateiException::class.java) { runBlocking { dienst.importieren(datei.copy(daten = daten)) } }
        }
        assertThat(runBlocking { buchungen.alle.first() }.map { it.id }).containsExactly("bleibt")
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
            // Die Uhrzeit der Erinnerung aus älteren Sicherungen wird ignoriert, die Datei bleibt lesbar
            assertThat(prefs.einstellungen.first().erinnerungAktiv).isTrue()
        }
    }
}
