package de.dsadm.zeitkonto.data.prefs

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import java.io.File
import java.io.IOException

/**
 * DataStore für Einstellungen, der eine beschädigte Datei nicht übel nimmt: Lässt sie sich nicht
 * lesen, wird sie durch leere Einstellungen ersetzt – es gelten die Standardwerte, statt dass die
 * App bei jedem Start abstürzt oder Bildschirme leer bleiben.
 */
fun einstellungsSpeicher(
    migrations: List<DataMigration<Preferences>> = emptyList(),
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    datei: () -> File,
): DataStore<Preferences> {
    val datei by lazy(datei)
    return PreferenceDataStoreFactory.create(
        // Die kaputte Datei erst entfernen: Nicht überall ersetzt ein Umbenennen eine vorhandene Datei
        corruptionHandler = ReplaceFileCorruptionHandler {
            datei.delete()
            emptyPreferences()
        },
        migrations = migrations,
        scope = scope,
        produceFile = { datei },
    )
}

/** Die Einstellungen; schlägt das Lesen fehl (z. B. Ein-/Ausgabefehler), gelten die Standardwerte. */
val DataStore<Preferences>.datenOderStandard: Flow<Preferences>
    get() = data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
