package de.dsadm.zeitkonto.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Reine JVM-Tests des Sicherungs-Codecs – ohne Room, DataStore oder Robolectric. */
class BackupCodecTest {
    private val schnell = 1_000 // Iterationen für Tests
    private val zeit = Zeitstempel("2026-11-01T00:00:00Z", "2026-11-01T00:00:00Z")

    private fun datei(vararg beginn: String) = BackupDatei(
        schemaVersion = BackupMigration.AKTUELL,
        appVersion = "1.0",
        erstelltAm = "2026-11-30T10:00:00Z",
        geraetId = "3f9a1c2e-0000-0000-0000-000000000000",
        geraetName = "Pixel",
        daten = BackupDaten(
            zeitbuchungen = beginn.mapIndexed { i, b -> ZeitbuchungDto("b$i", b, null, "Europe/Berlin", "ARBEIT", null, zeit) },
        ),
    )

    @Test
    fun `Kodieren und Dekodieren - Klartext, eigener Schluessel, Passwort`() {
        val d = datei("2026-11-30T07:00:00Z")
        val klar = BackupCodec.kodiere(d, schluessel = null)
        assertThat(BackupCodec.dekodiere(klar, gespeichert = null, passwort = null)).isEqualTo(d to false)

        val s = BackupVerschluesselung.ableiten("geheim123".toCharArray(), iterationen = schnell)
        val verschluesselt = BackupCodec.kodiere(d, s)
        // gleicher Schlüssel (gleicher Salt): kein Passwort nötig
        assertThat(BackupCodec.dekodiere(verschluesselt, gespeichert = s, passwort = null)).isEqualTo(d to true)
        // anderes Gerät: nur mit Passwort
        assertThrows(PasswortNoetigException::class.java) { BackupCodec.dekodiere(verschluesselt, null, null) }
        assertThrows(FalschesPasswortException::class.java) { BackupCodec.dekodiere(verschluesselt, null, "falsch".toCharArray()) }
        assertThat(BackupCodec.dekodiere(verschluesselt, null, "geheim123".toCharArray()).first).isEqualTo(d)
        // fremder gespeicherter Schlüssel (anderer Salt) wird ignoriert, Passwort entscheidet
        val fremd = BackupVerschluesselung.ableiten("anders".toCharArray(), iterationen = schnell)
        assertThat(BackupCodec.dekodiere(verschluesselt, fremd, "geheim123".toCharArray()).first).isEqualTo(d)
    }

    @Test(timeout = 10_000)
    fun `Manipulierte Iterationszahl wird abgelehnt statt stundenlang zu rechnen`() {
        val s = BackupVerschluesselung.ableiten("geheim123".toCharArray(), iterationen = schnell)
        val text = BackupCodec.kodiere(datei("2026-11-30T07:00:00Z"), s).toString(Charsets.UTF_8)
        for (zahl in listOf(Int.MAX_VALUE, 0, -5)) {
            val manipuliert = text.replace("\"iterationen\":$schnell", "\"iterationen\":$zahl").toByteArray()
            assertThat(manipuliert.toString(Charsets.UTF_8)).contains("\"iterationen\":$zahl")
            assertThrows(UngueltigeDateiException::class.java) { BackupCodec.dekodiere(manipuliert, null, "geheim123".toCharArray()) }
        }
        // Die eigene Einstellung (600.000) und deutlich höhere künftige Werte bleiben erlaubt
        assertThat(BackupVerschluesselung.MAX_ITERATIONEN).isAtLeast(5 * BackupVerschluesselung.ITERATIONEN)
    }

    @Test
    fun `Dateien mit bisheriger Iterationszahl bleiben lesbar, neue Schluessel nutzen die hoehere`() {
        val d = datei("2026-11-30T07:00:00Z")
        val alt = BackupVerschluesselung.ableiten("geheim123".toCharArray(), iterationen = BackupVerschluesselung.ITERATIONEN_BISHER)
        val altDatei = BackupCodec.kodiere(d, alt)
        assertThat(BackupVerschluesselung.huelle(altDatei).iterationen).isEqualTo(310_000)
        assertThat(BackupCodec.dekodiere(altDatei, null, "geheim123".toCharArray()).first).isEqualTo(d)

        val neu = BackupVerschluesselung.ableiten("geheim123".toCharArray())
        assertThat(neu.iterationen).isEqualTo(600_000)
        assertThat(BackupVerschluesselung.huelle(BackupCodec.kodiere(d, neu)).iterationen).isEqualTo(600_000)
    }

    @Test
    fun `Pruefsumme haengt nur an den Nutzdaten`() {
        val a = datei("2026-11-30T07:00:00Z")
        assertThat(BackupCodec.pruefsumme(a.daten)).isEqualTo(BackupCodec.pruefsumme(a.copy(erstelltAm = "2027-01-01T00:00:00Z").daten))
        assertThat(BackupCodec.pruefsumme(a.daten)).isNotEqualTo(BackupCodec.pruefsumme(datei("2026-11-30T08:00:00Z").daten))
    }

    @Test
    fun `Vorschau zaehlt Tage in der Zeitzone der Buchung`() {
        // 23:30 UTC am 29.11. ist 00:30 am 30.11. in Berlin; 22:30 UTC im Sommer ist 00:30 Berliner Zeit
        val d = datei("2026-11-29T23:30:00Z", "2026-07-14T22:30:00Z")
        val v = BackupCodec.vorschau(BackupEintrag(BackupQuelle.LOKAL, "x", null, null), d, verschluesselt = false)
        assertThat(v.von).isEqualTo(LocalDate.of(2026, 7, 15))
        assertThat(v.bis).isEqualTo(LocalDate.of(2026, 11, 30))
        assertThat(v.anzahlBuchungen).isEqualTo(2)
    }

    @Test
    fun `Aufraeumen nach Geraetekennung - gleiches Modell und alte Dateien bleiben`() {
        val ich = BackupDateiname.kennung("3f9a1c2e-1111-2222-3333-444444444444")
        val anderes = BackupDateiname.kennung("77aa0000-1111-2222-3333-444444444444")
        fun name(min: Long, kennung: String?) =
            BackupDateiname.erzeugen(Instant.parse("2026-11-30T10:00:00Z").plusSeconds(min * 60), "Google Pixel 10", kennung)
        val eigene = (1L..4L).map { name(it, ich) }
        val zweitesPixel = (1L..3L).map { name(it, anderes) }
        val alt = "zeitkonto-20250101-120000-Google-Pixel-10.json" // vor der Kennung
        val loeschen = BackupCodec.zuLoeschen(eigene + zweitesPixel + alt, ich, anzahl = 2)
        assertThat(loeschen).containsExactly(eigene[0], eigene[1])
        // Geschützte Datei (gerade wiederhergestellt) bleibt
        assertThat(BackupCodec.zuLoeschen(eigene, ich, anzahl = 2, geschuetzt = eigene[0])).containsExactly(eigene[1])
    }

    @Test
    fun `Dateiname mit Kennung`() {
        val k = BackupDateiname.kennung("3F9A1C2E-1111-2222-3333-444444444444")
        assertThat(k).isEqualTo("3f9a1c2e")
        val name = BackupDateiname.erzeugen(Instant.parse("2026-11-29T16:36:05Z"), "Google Pixel 10 Pro XL", k)
        assertThat(name).isEqualTo("zeitkonto-20261129-163605-Google-Pixel-10-Pro-XL_3f9a1c2e.json")
        assertThat(BackupDateiname.istBackup(name)).isTrue()
        assertThat(BackupDateiname.geraet(name)).isEqualTo("Google-Pixel-10-Pro-XL")
        assertThat(BackupDateiname.kennungAus(name)).isEqualTo("3f9a1c2e")
        assertThat(BackupDateiname.kennungAus("zeitkonto-20250101-120000-Google-Pixel-10.json")).isNull()
    }
}
