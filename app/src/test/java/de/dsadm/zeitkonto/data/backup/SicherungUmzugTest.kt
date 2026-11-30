package de.dsadm.zeitkonto.data.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

/** Einmaliger Umzug der Sicherungs-Einstellungen aus der gemeinsamen in die eigene, nicht gesicherte DataStore-Datei. */
@RunWith(RobolectricTestRunner::class)
class SicherungUmzugTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private fun datei(name: String) = File(context.filesDir, "$name-${UUID.randomUUID()}.preferences_pb")

    @After
    fun aufraeumen() = scope.cancel()

    @Test
    fun `Sicherungswerte ziehen um, App-Einstellungen bleiben`(): Unit = runBlocking {
        val alt = PreferenceDataStoreFactory.create(scope = scope) { datei("einstellungen") }
        val appSchluessel = booleanPreferencesKey("erinnerung_aktiv")
        alt.edit {
            it[appSchluessel] = true
            it[stringPreferencesKey("sicherung_ziel")] = "WEBDAV"
            it[stringPreferencesKey("sicherung_webdav_url")] = "https://example.org/dav"
            it[stringPreferencesKey("geraet_id")] = "3f9a1c2e-0000"
        }
        val neu = PreferenceDataStoreFactory.create(scope = scope, migrations = listOf(SicherungUmzug(alt))) { datei("sicherung") }
        val k = SicherungPreferences(neu).konfig.first()
        assertThat(k.zielTyp).isEqualTo(ZielTyp.WEBDAV)
        assertThat(k.webdavUrl).isEqualTo("https://example.org/dav")
        assertThat(SicherungPreferences(neu).geraetId()).isEqualTo("3f9a1c2e-0000")

        val rest = alt.data.first().asMap().keys.map { it.name }
        assertThat(rest).containsExactly("erinnerung_aktiv")
    }
}
