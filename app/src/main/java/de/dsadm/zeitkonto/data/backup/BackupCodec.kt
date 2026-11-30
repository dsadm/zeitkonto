package de.dsadm.zeitkonto.data.backup

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Alles zwischen einer [BackupDatei] und den Bytes am Sicherungsort, ohne Datenbank, DataStore oder
 * Android: Kodieren und Verschlüsseln, Entschlüsseln und Schema-Migration, Prüfsumme, Vorschau und
 * die Wahl der Versionen, die beim Aufräumen wegfallen. [SicherungsDienst] liefert nur Daten und
 * Schlüssel und schreibt die Ergebnisse.
 */
object BackupCodec {

    /** Prüfsumme über die Nutzdaten (ohne Zeitstempel der Datei) – erkennt „nichts geändert“. */
    fun pruefsumme(daten: BackupDaten): String {
        val bytes = BackupJson.json.encodeToString(BackupDaten.serializer(), daten).toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    /** JSON, mit [schluessel] verschlüsselt, falls angegeben. */
    fun kodiere(datei: BackupDatei, schluessel: AbgeleiteterSchluessel?): ByteArray {
        val klartext = BackupJson.json.encodeToString(BackupDatei.serializer(), datei).toByteArray(Charsets.UTF_8)
        schluessel ?: return klartext
        return BackupVerschluesselung.verschluesseln(klartext, schluessel, datei.erstelltAm, datei.geraetName)
    }

    /**
     * Liest und entschlüsselt eine Backup-Datei und hebt sie auf das aktuelle Schema.
     * Verschlüsselte Dateien: mit dem [gespeichert]en Schlüssel, wenn Salt und Iterationen passen
     * (gleiches Gerät/gleiche Einrichtung), sonst per [passwort].
     * @return die Datei und ob sie verschlüsselt war
     * @throws PasswortNoetigException wenn verschlüsselt und kein passender Schlüssel oder kein Passwort vorliegt
     * @throws FalschesPasswortException bei falschem Passwort
     * @throws BackupVersionException wenn die Datei von einer neueren App-Version stammt
     */
    fun dekodiere(inhalt: ByteArray, gespeichert: AbgeleiteterSchluessel?, passwort: CharArray?): Pair<BackupDatei, Boolean> {
        val verschluesselt = BackupVerschluesselung.istVerschluesselt(inhalt)
        val klartext = if (!verschluesselt) {
            inhalt
        } else {
            val huelle = BackupVerschluesselung.huelle(inhalt)
            val eigener = gespeichert?.takeIf { BackupVerschluesselung.b64(it.salt) == huelle.salt && it.iterationen == huelle.iterationen }
            when {
                eigener != null -> BackupVerschluesselung.entschluesseln(huelle, eigener.schluessel)
                passwort != null -> BackupVerschluesselung.entschluesseln(inhalt, passwort)
                else -> throw PasswortNoetigException()
            }
        }
        val json = BackupJson.json.parseToJsonElement(klartext.toString(Charsets.UTF_8)).jsonObject
        val aktuell: JsonObject = BackupMigration.aufAktuell(json)
        return BackupJson.json.decodeFromJsonElement(BackupDatei.serializer(), aktuell) to verschluesselt
    }

    /** Kennzahlen für die Rückfrage vor dem Wiederherstellen; Tage in der Zeitzone jeder Buchung. */
    fun vorschau(eintrag: BackupEintrag, datei: BackupDatei, verschluesselt: Boolean): BackupVorschau {
        val buchungen = datei.daten.zeitbuchungen.filter { it.zeit.deletedAt == null }
        val abwesenheiten = datei.daten.abwesenheiten.filter { it.zeit.deletedAt == null }
        val tage = buchungen.map { Instant.parse(it.beginn).atZone(ZoneId.of(it.zeitzone)).toLocalDate() } +
            abwesenheiten.map { LocalDate.parse(it.datum) }
        return BackupVorschau(
            eintrag = eintrag,
            schemaVersion = datei.schemaVersion,
            appVersion = datei.appVersion,
            erstelltAm = Instant.parse(datei.erstelltAm),
            geraetName = datei.geraetName,
            anzahlBuchungen = buchungen.size,
            anzahlAbwesenheiten = abwesenheiten.size,
            von = tage.minOrNull(),
            bis = tage.maxOrNull(),
            verschluesselt = verschluesselt,
        )
    }

    /**
     * Welche [namen] beim Aufräumen wegfallen: von diesem Gerät ([kennung]) alles außer den
     * [anzahl] neuesten und außer [geschuetzt]. Dateien anderer Geräte – auch gleichen Modells –
     * und ältere Dateien ohne Kennung werden nie gelöscht.
     */
    fun zuLoeschen(namen: List<String>, kennung: String, anzahl: Int, geschuetzt: String? = null): List<String> =
        namen.filter { BackupDateiname.kennungAus(it) == kennung }
            .sortedByDescending { BackupDateiname.zeitpunkt(it) }
            .drop(anzahl.coerceAtLeast(1))
            .filter { it != geschuetzt }
}
