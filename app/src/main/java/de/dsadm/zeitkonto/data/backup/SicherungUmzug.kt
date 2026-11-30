package de.dsadm.zeitkonto.data.backup

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first

/**
 * Bis Version 0.1.1 lagen die Sicherungs-Einstellungen in der gemeinsamen DataStore-Datei, die das
 * Android-Backup mitnimmt. Diese Migration zieht sie einmalig in die eigene Datei um und entfernt
 * sie aus der alten.
 */
class SicherungUmzug(private val alt: DataStore<Preferences>) : DataMigration<Preferences> {
    private fun Preferences.Key<*>.istSicherung() = name.startsWith("sicherung_") || name == "geraet_id"

    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        alt.data.first().asMap().keys.any { it.istSicherung() }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val neu = currentData.toMutablePreferences()
        alt.data.first().asMap().forEach { (schluessel, wert) ->
            @Suppress("UNCHECKED_CAST")
            if (schluessel.istSicherung() && schluessel !in neu) neu[schluessel as Preferences.Key<Any>] = wert
        }
        return neu.toPreferences()
    }

    override suspend fun cleanUp() {
        alt.edit { p -> p.asMap().keys.filter { it.istSicherung() }.forEach { p.remove(it) } }
    }
}
