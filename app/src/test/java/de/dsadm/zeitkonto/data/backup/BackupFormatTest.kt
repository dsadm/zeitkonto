package de.dsadm.zeitkonto.data.backup

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

/** Reine JVM-Tests: Verschlüsselung, Schema-Migration, Dateinamen. */
class BackupVerschluesselungTest {
    private val schnell = 1_000 // Iterationen für Tests

    @Test
    fun `Verschluesseln und Entschluesseln`() {
        val klartext = """{"schemaVersion":1}""".toByteArray()
        val s = BackupVerschluesselung.ableiten("geheim123".toCharArray(), iterationen = schnell)
        val datei = BackupVerschluesselung.verschluesseln(klartext, s, "2026-11-29T10:00:00Z", "Pixel")
        assertThat(BackupVerschluesselung.istVerschluesselt(datei)).isTrue()
        assertThat(datei.toString(Charsets.UTF_8)).doesNotContain("schemaVersion")
        assertThat(BackupVerschluesselung.entschluesseln(datei, "geheim123".toCharArray())).isEqualTo(klartext)
        // gleicher Schlüssel, neuer IV -> anderer Geheimtext
        val zweite = BackupVerschluesselung.verschluesseln(klartext, s, "2026-11-29T10:00:00Z", "Pixel")
        assertThat(BackupVerschluesselung.huelle(zweite).iv).isNotEqualTo(BackupVerschluesselung.huelle(datei).iv)
    }

    @Test
    fun `Falsches Passwort und manipulierte Metadaten werden erkannt`() {
        val s = BackupVerschluesselung.ableiten("geheim123".toCharArray(), iterationen = schnell)
        val datei = BackupVerschluesselung.verschluesseln("x".toByteArray(), s, "2026-11-29T10:00:00Z", "Pixel")
        assertThrows(FalschesPasswortException::class.java) {
            BackupVerschluesselung.entschluesseln(datei, "falsch".toCharArray())
        }
        val manipuliert = datei.toString(Charsets.UTF_8).replace("Pixel", "Fremd").toByteArray()
        assertThrows(FalschesPasswortException::class.java) {
            BackupVerschluesselung.entschluesseln(manipuliert, "geheim123".toCharArray())
        }
    }

    @Test
    fun `Unverschluesseltes JSON wird nicht als verschluesselt erkannt`() {
        assertThat(BackupVerschluesselung.istVerschluesselt("""{"schemaVersion":1,"daten":{}}""".toByteArray())).isFalse()
        assertThat(BackupVerschluesselung.istVerschluesselt("kein json".toByteArray())).isFalse()
    }
}

class BackupMigrationTest {
    private fun datei(version: Int, extra: Map<String, JsonPrimitive> = emptyMap()) =
        JsonObject(mapOf("schemaVersion" to JsonPrimitive(version)) + extra)

    @Test
    fun `Aktuelle Version bleibt unveraendert`() {
        val json = datei(BackupMigration.AKTUELL)
        assertThat(BackupMigration.aufAktuell(json)).isEqualTo(json)
    }

    @Test
    fun `Neuere Version wird abgelehnt`() {
        val e = assertThrows(BackupVersionException::class.java) { BackupMigration.aufAktuell(datei(BackupMigration.AKTUELL + 1)) }
        assertThat(e.dateiVersion).isEqualTo(BackupMigration.AKTUELL + 1)
    }

    @Test
    fun `Migrationskette wird schrittweise angewendet`() {
        // Beispiel: v1 -> v2 benennt ein Feld um, v2 -> v3 ergänzt einen Default
        val migrationen = mapOf(
            1 to BackupSchrittMigration { j -> JsonObject(j - "alt" + ("neu" to j.getValue("alt"))) },
            2 to BackupSchrittMigration { j -> JsonObject(j + ("zusatz" to JsonPrimitive(true))) },
        )
        val ergebnis = BackupMigration.aufAktuell(datei(1, mapOf("alt" to JsonPrimitive("wert"))), ziel = 3, migrationen = migrationen)
        assertThat(ergebnis["schemaVersion"]?.jsonPrimitive?.content).isEqualTo("3")
        assertThat(ergebnis["neu"]?.jsonPrimitive?.content).isEqualTo("wert")
        assertThat(ergebnis.containsKey("alt")).isFalse()
        assertThat(ergebnis["zusatz"]?.jsonPrimitive?.content).isEqualTo("true")
    }

    @Test
    fun `Fehlende Migration ist ein Fehler`() {
        assertThrows(IllegalStateException::class.java) { BackupMigration.aufAktuell(datei(1), ziel = 2, migrationen = emptyMap()) }
    }

    @Test
    fun `Eingefrorene Datei im Schema 1 bleibt lesbar`() {
        val text = javaClass.getResource("/backup/backup-schema1.json")!!.readText()
        val json = BackupJson.json.parseToJsonElement(text).jsonObject
        val datei = BackupJson.json.decodeFromJsonElement(BackupDatei.serializer(), BackupMigration.aufAktuell(json))
        assertThat(datei.daten.zeitbuchungen).hasSize(3)
        assertThat(datei.daten.zeitbuchungen.map { it.entity() }.single { it.id == "b-geloescht" }.deletedAt).isNotNull()
        assertThat(datei.daten.arbeitszeitmodelle.single().entity().moMinuten).isEqualTo(480)
        assertThat(datei.daten.einstellungen?.entity()?.startsaldoMinuten).isEqualTo(750)
    }
}

class BackupDateinameTest {
    @Test
    fun `Dateiname enthaelt Zeitpunkt und Geraet`() {
        val name = BackupDateiname.erzeugen(Instant.parse("2026-11-29T16:36:05Z"), "Google Pixel 10 Pro XL", null)
        assertThat(name).isEqualTo("zeitkonto-20261129-163605-Google-Pixel-10-Pro-XL.json")
        assertThat(BackupDateiname.istBackup(name)).isTrue()
        assertThat(BackupDateiname.zeitpunkt(name)).isEqualTo(Instant.parse("2026-11-29T16:36:05Z"))
        assertThat(BackupDateiname.geraet(name)).isEqualTo("Google-Pixel-10-Pro-XL")
        assertThat(BackupDateiname.istBackup("notizen.txt")).isFalse()
        assertThat(BackupDateiname.kuerzel("äöü")).isEqualTo("geraet")
    }
}
