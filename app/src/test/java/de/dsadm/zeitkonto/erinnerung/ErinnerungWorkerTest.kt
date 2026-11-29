package de.dsadm.zeitkonto.erinnerung

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class ErinnerungWorkerTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var planer: ErinnerungPlaner
    private lateinit var benachrichtigungen: Benachrichtigungen

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        planer = ErinnerungPlaner(context, zeit)
        benachrichtigungen = Benachrichtigungen(context)
    }

    private fun worker(): ErinnerungWorker = TestListenableWorkerBuilder<ErinnerungWorker>(context)
        .setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                ErinnerungWorker(appContext, workerParameters, buchungen, prefs, planer, benachrichtigungen)
        })
        .build()

    private fun benachrichtigungen() =
        shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    private fun geplant(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(ErinnerungPlaner.ARBEIT_NAME).get()

    @Test
    fun `Benachrichtigung bei offener Arbeitsbuchung und naechster Termin geplant`() {
        blockierend { buchungen.speichern(Zeitbuchung("b", um(25, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(25, 20)
        val ergebnis = runBlocking { worker().doWork() }
        assertThat(ergebnis).isEqualTo(ListenableWorker.Result.success())
        assertThat(benachrichtigungen()).hasSize(1)
        val n = benachrichtigungen().single()
        assertThat(n.extras.getString("android.title")).isEqualTo("Ausstempeln vergessen?")
        assertThat(n.contentIntent).isNotNull()
        // nächster Termin: morgen 20:00 (24 h)
        val info = geplant().single()
        assertThat(info.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(info.initialDelayMillis).isEqualTo(Duration.ofHours(24).toMillis())
    }

    @Test
    fun `Keine Benachrichtigung ohne offene Buchung`() {
        blockierend { buchungen.speichern(Zeitbuchung("b", um(25, 8), um(25, 16), BERLIN, BuchungsTyp.ARBEIT)) }
        runBlocking { worker().doWork() }
        assertThat(benachrichtigungen()).isEmpty()
        assertThat(geplant()).hasSize(1)
    }

    @Test
    fun `Keine Benachrichtigung ohne Berechtigung`() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        blockierend { buchungen.speichern(Zeitbuchung("b", um(25, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        runBlocking { worker().doWork() }
        assertThat(benachrichtigungen()).isEmpty()
    }

    @Test
    fun `Planer berechnet Verzoegerung und kann abschalten`() {
        zeit.aktuell = um(25, 8)
        planer.planen(LocalTime.of(20, 0), aktiv = true)
        assertThat(geplant().single().initialDelayMillis).isEqualTo(Duration.ofHours(12).toMillis())
        planer.planen(LocalTime.of(7, 30), aktiv = true) // heute schon vorbei -> morgen
        assertThat(geplant().filter { it.state == WorkInfo.State.ENQUEUED }.single().initialDelayMillis)
            .isEqualTo(Duration.ofMinutes(23 * 60 + 30).toMillis())
        planer.planen(LocalTime.of(20, 0), aktiv = false)
        assertThat(geplant().none { it.state == WorkInfo.State.ENQUEUED }).isTrue()
    }
}
