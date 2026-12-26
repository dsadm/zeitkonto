package de.dsadm.zeitkonto.data.backup

import de.dsadm.zeitkonto.data.prefs.datenOderStandard
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

enum class ZielTyp { KEIN, ORDNER, WEBDAV }

/** Konfiguration und Status der Sicherung (gerätespezifisch, nicht Teil des Backups). */
data class SicherungKonfig(
    val zielTyp: ZielTyp = ZielTyp.KEIN,
    val ordnerUri: String? = null,
    val ordnerName: String? = null,
    val webdavUrl: String? = null,
    val webdavBenutzer: String? = null,
    val webdavPasswortGeheim: String? = null,
    val automatisch: Boolean = true,
    val versionen: Int = 30,
    /** Abgeleiteter Backup-Schlüssel, per Keystore verschlüsselt; `null` = ohne Verschlüsselung. */
    val schluesselGeheim: String? = null,
    val schluesselSalt: String? = null,
    val schluesselIterationen: Int = BackupVerschluesselung.ITERATIONEN_BISHER,
    val letzteSicherung: Instant? = null,
    val letzterFehler: String? = null,
    val letzterFehlerAm: Instant? = null,
    val letzterHash: String? = null,
) {
    val verschluesselt: Boolean get() = schluesselGeheim != null
    val zielKonfiguriert: Boolean
        get() = when (zielTyp) {
            ZielTyp.KEIN -> false
            ZielTyp.ORDNER -> ordnerUri != null
            ZielTyp.WEBDAV -> !webdavUrl.isNullOrBlank()
        }
}

/** Qualifier für die eigene DataStore-Datei der Sicherung (vom Android-Backup ausgenommen). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SicherungSpeicher

/**
 * Konfiguration und Status der Sicherung. Liegt in einer eigenen DataStore-Datei, die das
 * Android-Backup nicht mitnimmt: Keystore-verschlüsselte Passwörter und Schlüssel, die
 * Ordner-Berechtigung und die Geräte-Id gelten nur auf diesem Gerät.
 */
@Singleton
class SicherungPreferences @Inject constructor(@param:SicherungSpeicher private val dataStore: DataStore<Preferences>) {
    private object K {
        val ZIEL = stringPreferencesKey("sicherung_ziel")
        val ORDNER_URI = stringPreferencesKey("sicherung_ordner_uri")
        val ORDNER_NAME = stringPreferencesKey("sicherung_ordner_name")
        val WEBDAV_URL = stringPreferencesKey("sicherung_webdav_url")
        val WEBDAV_BENUTZER = stringPreferencesKey("sicherung_webdav_benutzer")
        val WEBDAV_PASSWORT = stringPreferencesKey("sicherung_webdav_passwort")
        val AUTOMATISCH = booleanPreferencesKey("sicherung_automatisch")
        val VERSIONEN = intPreferencesKey("sicherung_versionen")
        val SCHLUESSEL = stringPreferencesKey("sicherung_schluessel")
        val SALT = stringPreferencesKey("sicherung_salt")
        val ITERATIONEN = intPreferencesKey("sicherung_iterationen")
        val LETZTE = longPreferencesKey("sicherung_letzte")
        val FEHLER = stringPreferencesKey("sicherung_fehler")
        val FEHLER_AM = longPreferencesKey("sicherung_fehler_am")
        val HASH = stringPreferencesKey("sicherung_hash")
        val GERAET_ID = stringPreferencesKey("geraet_id")
    }

    val konfig: Flow<SicherungKonfig> = dataStore.datenOderStandard.map { p ->
        SicherungKonfig(
            zielTyp = p[K.ZIEL]?.let { runCatching { ZielTyp.valueOf(it) }.getOrNull() } ?: ZielTyp.KEIN,
            ordnerUri = p[K.ORDNER_URI],
            ordnerName = p[K.ORDNER_NAME],
            webdavUrl = p[K.WEBDAV_URL],
            webdavBenutzer = p[K.WEBDAV_BENUTZER],
            webdavPasswortGeheim = p[K.WEBDAV_PASSWORT],
            automatisch = p[K.AUTOMATISCH] ?: true,
            versionen = p[K.VERSIONEN]?.takeIf { it in 1..999 } ?: 30,
            schluesselGeheim = p[K.SCHLUESSEL],
            schluesselSalt = p[K.SALT],
            schluesselIterationen = p[K.ITERATIONEN] ?: BackupVerschluesselung.ITERATIONEN_BISHER,
            letzteSicherung = p[K.LETZTE]?.let(Instant::ofEpochMilli),
            letzterFehler = p[K.FEHLER],
            letzterFehlerAm = p[K.FEHLER_AM]?.let(Instant::ofEpochMilli),
            letzterHash = p[K.HASH],
        )
    }

    /** Zufällige, app-eigene Geräte-ID (wird beim ersten Zugriff erzeugt). */
    suspend fun geraetId(): String {
        dataStore.data.first()[K.GERAET_ID]?.let { return it }
        val neu = UUID.randomUUID().toString()
        dataStore.edit { if (it[K.GERAET_ID] == null) it[K.GERAET_ID] = neu }
        return dataStore.data.first()[K.GERAET_ID]!!
    }

    suspend fun setzeOrdner(uri: String, name: String?) = dataStore.edit {
        it[K.ZIEL] = ZielTyp.ORDNER.name
        it[K.ORDNER_URI] = uri
        if (name != null) it[K.ORDNER_NAME] = name else it.remove(K.ORDNER_NAME)
        it.remove(K.HASH) // neues Ziel: nächste Sicherung immer schreiben
    }

    suspend fun setzeWebDav(url: String, benutzer: String, passwortGeheim: String) = dataStore.edit {
        it[K.ZIEL] = ZielTyp.WEBDAV.name
        it[K.WEBDAV_URL] = url
        it[K.WEBDAV_BENUTZER] = benutzer
        it[K.WEBDAV_PASSWORT] = passwortGeheim
        it.remove(K.HASH)
    }

    suspend fun zielEntfernen() = dataStore.edit {
        it[K.ZIEL] = ZielTyp.KEIN.name
        listOf(K.ORDNER_URI, K.ORDNER_NAME, K.WEBDAV_URL, K.WEBDAV_BENUTZER, K.WEBDAV_PASSWORT, K.HASH).forEach(it::remove)
    }

    suspend fun setzeAutomatisch(an: Boolean) = dataStore.edit { it[K.AUTOMATISCH] = an }
    suspend fun setzeVersionen(anzahl: Int) = dataStore.edit { it[K.VERSIONEN] = anzahl }

    suspend fun setzeSchluessel(geheim: String?, salt: String?, iterationen: Int) = dataStore.edit {
        if (geheim == null || salt == null) {
            it.remove(K.SCHLUESSEL); it.remove(K.SALT)
        } else {
            it[K.SCHLUESSEL] = geheim; it[K.SALT] = salt; it[K.ITERATIONEN] = iterationen
        }
        it.remove(K.HASH) // Format ändert sich: neu sichern
    }

    suspend fun erfolg(zeitpunkt: Instant, hash: String) = dataStore.edit {
        it[K.LETZTE] = zeitpunkt.toEpochMilli()
        it[K.HASH] = hash
        it.remove(K.FEHLER); it.remove(K.FEHLER_AM)
    }

    suspend fun fehler(zeitpunkt: Instant, meldung: String) = dataStore.edit {
        it[K.FEHLER] = meldung
        it[K.FEHLER_AM] = zeitpunkt.toEpochMilli()
    }
}
