package de.dsadm.zeitkonto.data.prefs

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
    fun `Erinnerung an-aus und Uhrzeit werden unabhaengig gespeichert`() = runBlocking {
        val prefs = AppPreferences(einstellungsSpeicher(scope = scope) { File(ordner.root, "e.preferences_pb") })
        // Gleichzeitig wie zwei schnelle Eingaben: keine überschreibt die andere mit einem alten Wert
        kotlinx.coroutines.coroutineScope {
            launch { prefs.setzeErinnerungAktiv(false) }
            launch { prefs.setzeErinnerungUhrzeit(java.time.LocalTime.of(19, 30)) }
        }
        val e = prefs.einstellungen.first()
        assertThat(e.erinnerungAktiv).isFalse()
        assertThat(e.erinnerungUhrzeit).isEqualTo(java.time.LocalTime.of(19, 30))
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
            it[intPreferencesKey("erinnerung_minute_des_tages")] = 99_999
            it[intPreferencesKey("sicherung_versionen")] = -3
        }
        assertThat(AppPreferences(speicher).einstellungen.first().erinnerungUhrzeit).isEqualTo(AppEinstellungen().erinnerungUhrzeit)
        assertThat(SicherungPreferences(speicher).konfig.first().versionen).isEqualTo(30)
    }
}
