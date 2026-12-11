package de.dsadm.zeitkonto.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Beschädigte oder unsinnige Einstellungen: Standardwerte statt Absturz oder leerer Bildschirme. */
class EinstellungsSpeicherTest {
    @get:Rule
    val ordner = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun aufraeumen() = scope.cancel()

    @Test
    fun `Erinnerungen werden unabhaengig gespeichert`() = runBlocking {
        // Im Arbeitsspeicher: Unter Windows ersetzt File.renameTo keine vorhandene Datei, ein zweites
        // Schreiben in dieselbe Datei scheitert dort (auf Android nicht)
        val prefs = AppPreferences(SpeicherImArbeitsspeicher())
        // Gleichzeitig wie zwei schnelle Eingaben: keine überschreibt die andere mit einem alten Wert
        kotlinx.coroutines.coroutineScope {
            launch { prefs.setzeErinnerungAktiv(false) }
            launch { prefs.setzeEintragErinnerung(false) }
        }
        val e = prefs.einstellungen.first()
        assertThat(e.erinnerungAktiv).isFalse()
        assertThat(e.eintragErinnerungAktiv).isFalse()
    }

    /** Schreibt wie DataStore nacheinander, jede Änderung sieht den Stand der vorigen. */
    private class SpeicherImArbeitsspeicher : DataStore<Preferences> {
        private val sperre = Mutex()
        private val zustand = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = zustand
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            sperre.withLock { transform(zustand.value).also { zustand.value = it } }
    }

    /** Kein gültiges Protobuf: Feld 1 kündigt 80 Bytes an, es folgt nur eines. */
    private fun kaputteDatei(name: String): File = ordner.newFile(name).apply { writeBytes(byteArrayOf(0x0A, 0x50, 0x01)) }

    @Test
    fun `App-Einstellungen aus beschaedigter Datei - Standardwerte, danach wieder speicherbar`() = runBlocking {
        val datei = kaputteDatei("einstellungen.preferences_pb")
        val prefs = AppPreferences(einstellungsSpeicher(scope = scope) { datei })
        assertThat(prefs.einstellungen.first()).isEqualTo(AppEinstellungen())

        prefs.setzeAppSperre(true)
        assertThat(prefs.einstellungen.first().appSperre).isTrue()
    }

    @Test
    fun `Sicherungs-Einstellungen aus beschaedigter Datei - Standardwerte`() = runBlocking {
        val datei = kaputteDatei("sicherung.preferences_pb")
        val prefs = SicherungPreferences(einstellungsSpeicher(scope = scope) { datei })
        assertThat(prefs.konfig.first()).isEqualTo(SicherungKonfig())
        assertThat(prefs.geraetId()).isNotEmpty()
    }

    @Test
    fun `Unsinnige Werte gelten als nicht gesetzt`() = runBlocking {
        val datei = File(ordner.root, "werte.preferences_pb")
        val speicher = einstellungsSpeicher(scope = scope) { datei }
        speicher.edit {
            it[intPreferencesKey("sicherung_versionen")] = -3
        }
        assertThat(SicherungPreferences(speicher).konfig.first().versionen).isEqualTo(30)
    }
}
