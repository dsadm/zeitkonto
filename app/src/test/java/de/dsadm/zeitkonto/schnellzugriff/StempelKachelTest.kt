package de.dsadm.zeitkonto.schnellzugriff

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.ui.MainActivity
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTileService

/**
 * Der Kachel-Service selbst: Anzeige beim Einblenden, Stempeln per Tippen (auch bei gesperrtem Gerät)
 * und App öffnen, wenn direktes Stempeln nicht geht. Ohne Hilt: die beiden @Inject-Felder setzt der Test.
 */
@RunWith(RobolectricTestRunner::class)
class StempelKachelTest : ViewModelTestBasis() {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun aufraeumen() = appScope.cancel()

    private fun kachel(): StempelKachel = Robolectric.buildService(StempelKachel::class.java).get().also {
        it.aktionen = SchnellAktionen(konto, buchungen, zeit, ZaehlenderAktualisierer())
        it.appScope = appScope
    }

    private val StempelKachel.schatten: ShadowTileService get() = shadowOf(this)

    /** Kachel-Coroutinen laufen auf Main und warten auf Room: Looper abarbeiten, bis [bedingung] gilt. */
    private fun warte(bedingung: () -> Boolean) {
        val ende = System.currentTimeMillis() + 10_000
        while (!bedingung()) {
            check(System.currentTimeMillis() < ende) { "Zeitüberschreitung" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun status() = runBlocking { SchnellAktionen(konto, buchungen, zeit, ZaehlenderAktualisierer()).status().status }

    @Test
    fun `Beim Einblenden zeigt die Kachel den aktuellen Stand`() {
        val k = kachel()
        k.onStartListening()
        warte { k.qsTile.subtitle != null }
        assertThat(k.qsTile.state).isEqualTo(Tile.STATE_INACTIVE)
        assertThat(k.qsTile.label.toString()).isEqualTo("Arbeitszeit")
        assertThat(k.qsTile.subtitle.toString()).isEqualTo("Nicht anwesend")
        assertThat(k.qsTile.contentDescription.toString()).contains("Tippen für Kommen")
    }

    @Test
    fun `Tippen stempelt Kommen, erneutes Tippen Gehen`() {
        val k = kachel()
        k.onClick()
        warte { k.qsTile.state == Tile.STATE_ACTIVE }
        assertThat(status()).isEqualTo(StempelStatus.ARBEITET)
        assertThat(k.qsTile.subtitle.toString()).isEqualTo("Seit 08:00")

        zeit.aktuell = um(25, 16, 30)
        k.onClick()
        warte { k.qsTile.state == Tile.STATE_INACTIVE }
        assertThat(status()).isEqualTo(StempelStatus.NICHT_ANWESEND)
        assertThat(runBlocking { buchungen.alle.first() }.single().ende).isNotNull()
    }

    @Test
    fun `Bei gesperrtem Geraet wird erst entsperrt, dann gestempelt`() {
        val k = kachel()
        k.schatten.setLocked(true)
        k.onClick()
        warte { k.qsTile.state == Tile.STATE_ACTIVE }
        assertThat(status()).isEqualTo(StempelStatus.ARBEITET)
    }

    @Test
    fun `Die Kachel teilt ihren PendingIntent nicht mit der Erinnerung`() {
        val erinnerung = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_KORREKTUR, true), PendingIntent.FLAG_IMMUTABLE,
        )
        val kachel = StempelKachel.oeffnenPendingIntent(app, Intent(app, MainActivity::class.java))
        assertThat(kachel).isNotEqualTo(erinnerung)
        assertThat(shadowOf(kachel).savedIntent.hasExtra(MainActivity.EXTRA_KORREKTUR)).isFalse()
    }

    // Ab Android 14 nutzt die Kachel startActivityAndCollapse(PendingIntent), das Robolectric nicht nachbildet
    @Test
    @Config(sdk = [32])
    fun `Vergessene Buchung - Tippen oeffnet die App statt zu stempeln`() {
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(24, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val k = kachel()
        k.onClick()
        warte { shadowOf(app).peekNextStartedActivity() != null }
        val intent = shadowOf(app).nextStartedActivity
        assertThat(intent.component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(runBlocking { buchungen.offene.first() }.single().id).isEqualTo("alt")
    }
}
