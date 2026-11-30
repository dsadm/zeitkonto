package de.dsadm.zeitkonto.data.backup

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/** Migration einer Backup-Datei von Schema-Version [von] auf [von] + 1 (auf JSON-Ebene). */
fun interface BackupSchrittMigration {
    fun migriere(json: JsonObject): JsonObject
}

class BackupVersionException(val dateiVersion: Int, val unterstuetzt: Int) :
    IllegalArgumentException("Backup schema $dateiVersion is newer than supported ($unterstuetzt)")

/**
 * Hebt Backup-Dateien älterer Schema-Versionen schrittweise auf die aktuelle Version.
 *
 * Neue Schema-Version anlegen:
 * 1. [AKTUELL] erhöhen,
 * 2. in [MIGRATIONEN] einen Schritt `alteVersion to BackupSchrittMigration { ... }` ergänzen,
 * 3. eine Beispieldatei der alten Version als Test-Ressource ablegen und den Import testen.
 */
object BackupMigration {
    const val AKTUELL = 1

    /** Schlüssel = Ausgangsversion; jeder Schritt hebt um genau eine Version. */
    val MIGRATIONEN: Map<Int, BackupSchrittMigration> = emptyMap()

    fun version(json: JsonObject): Int =
        json["schemaVersion"]?.jsonPrimitive?.int ?: throw IllegalArgumentException("Not a backup file (schemaVersion missing)")

    fun aufAktuell(
        json: JsonObject,
        ziel: Int = AKTUELL,
        migrationen: Map<Int, BackupSchrittMigration> = MIGRATIONEN,
    ): JsonObject {
        var aktuell = json
        var v = version(json)
        if (v > ziel) throw BackupVersionException(v, ziel)
        while (v < ziel) {
            val schritt = migrationen[v] ?: throw IllegalStateException("No migration for backup schema $v → ${v + 1}")
            aktuell = schritt.migriere(aktuell)
            v++
            aktuell = JsonObject(aktuell + ("schemaVersion" to JsonPrimitive(v)))
        }
        return aktuell
    }
}
