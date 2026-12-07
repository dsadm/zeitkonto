package de.dsadm.zeitkonto.erinnerung

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Wann Erinnerungen den Nutzer nicht erreichen. */
@RunWith(RobolectricTestRunner::class)
class BenachrichtigungenBlockiertTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun kanal(wichtigkeit: Int) =
        manager.createNotificationChannel(NotificationChannel(Benachrichtigungen.KANAL_ERINNERUNG, "Erinnerung", wichtigkeit))

    @Test
    fun `Erlaubt und Kanal offen - nicht blockiert`() {
        shadowOf(manager).setNotificationsEnabled(true)
        kanal(NotificationManager.IMPORTANCE_DEFAULT)
        assertThat(benachrichtigungenBlockiert(context)).isFalse()
    }

    @Test
    fun `Noch kein Kanal angelegt - nicht blockiert`() {
        shadowOf(manager).setNotificationsEnabled(true)
        assertThat(benachrichtigungenBlockiert(context)).isFalse()
    }

    @Test
    fun `Benachrichtigungen fuer die App aus - blockiert`() {
        shadowOf(manager).setNotificationsEnabled(false)
        assertThat(benachrichtigungenBlockiert(context)).isTrue()
    }

    @Test
    fun `Erinnerungskanal stummgeschaltet - blockiert`() {
        shadowOf(manager).setNotificationsEnabled(true)
        kanal(NotificationManager.IMPORTANCE_NONE)
        assertThat(benachrichtigungenBlockiert(context)).isTrue()
    }

    @Test
    fun `Der Weg in die Einstellungen fuehrt zu den Benachrichtigungen der App`() {
        val intent = benachrichtigungsEinstellungen(context)
        assertThat(intent.action).isEqualTo(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        assertThat(intent.getStringExtra(Settings.EXTRA_APP_PACKAGE)).isEqualTo(context.packageName)
    }
}
