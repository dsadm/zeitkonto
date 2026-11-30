package de.dsadm.zeitkonto.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/** Einfache technische/UI-Einstellungen, die nicht in die Berechnung eingehen. */
data class AppEinstellungen(
    /** Uhrzeit der Erinnerung „Ausstempeln vergessen?“. */
    val erinnerungUhrzeit: LocalTime = LocalTime.of(20, 0),
    val erinnerungAktiv: Boolean = true,
    /** Abendliche Erinnerung, wenn an einem Arbeitstag nichts eingetragen ist. */
    val eintragErinnerungAktiv: Boolean = true,
    /** Android Auto Backup einbeziehen (Phase 4). */
    val androidAutoBackup: Boolean = true,
    /** Einrichtungsassistent wurde abgeschlossen. */
    val einrichtungAbgeschlossen: Boolean = false,
    /** App nur nach Geräteanmeldung (Fingerabdruck/PIN) öffnen. */
    val appSperre: Boolean = false,
)

@Singleton
class AppPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val ERINNERUNG_MINUTE_DES_TAGES = intPreferencesKey("erinnerung_minute_des_tages")
        val ERINNERUNG_AKTIV = booleanPreferencesKey("erinnerung_aktiv")
        val EINTRAG_ERINNERUNG_AKTIV = booleanPreferencesKey("eintrag_erinnerung_aktiv")
        val ANDROID_AUTO_BACKUP = booleanPreferencesKey("android_auto_backup")
        val EINRICHTUNG_ABGESCHLOSSEN = booleanPreferencesKey("einrichtung_abgeschlossen")
        val APP_SPERRE = booleanPreferencesKey("app_sperre")
    }

    val einstellungen: Flow<AppEinstellungen> = dataStore.data.map { p ->
        val standard = AppEinstellungen()
        AppEinstellungen(
            erinnerungUhrzeit = p[Keys.ERINNERUNG_MINUTE_DES_TAGES]
                ?.let { LocalTime.of(it / 60, it % 60) } ?: standard.erinnerungUhrzeit,
            erinnerungAktiv = p[Keys.ERINNERUNG_AKTIV] ?: standard.erinnerungAktiv,
            eintragErinnerungAktiv = p[Keys.EINTRAG_ERINNERUNG_AKTIV] ?: standard.eintragErinnerungAktiv,
            androidAutoBackup = p[Keys.ANDROID_AUTO_BACKUP] ?: standard.androidAutoBackup,
            einrichtungAbgeschlossen = p[Keys.EINRICHTUNG_ABGESCHLOSSEN] ?: standard.einrichtungAbgeschlossen,
            appSperre = p[Keys.APP_SPERRE] ?: standard.appSperre,
        )
    }

    suspend fun setzeEinrichtungAbgeschlossen() {
        dataStore.edit { it[Keys.EINRICHTUNG_ABGESCHLOSSEN] = true }
    }

    suspend fun setzeErinnerung(uhrzeit: LocalTime, aktiv: Boolean) {
        dataStore.edit {
            it[Keys.ERINNERUNG_MINUTE_DES_TAGES] = uhrzeit.hour * 60 + uhrzeit.minute
            it[Keys.ERINNERUNG_AKTIV] = aktiv
        }
    }

    suspend fun setzeEintragErinnerung(aktiv: Boolean) {
        dataStore.edit { it[Keys.EINTRAG_ERINNERUNG_AKTIV] = aktiv }
    }

    suspend fun setzeAndroidAutoBackup(aktiv: Boolean) {
        dataStore.edit { it[Keys.ANDROID_AUTO_BACKUP] = aktiv }
    }

    suspend fun setzeAppSperre(aktiv: Boolean) {
        dataStore.edit { it[Keys.APP_SPERRE] = aktiv }
    }
}
