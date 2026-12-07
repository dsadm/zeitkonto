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
import androidx.work.workDataOf
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.time.LocalDate

/** Mittwoch, 25.11.2026; Modell Mo–Fr ab heute (siehe [ViewModelTestBasis]). */
@RunWith(RobolectricTestRunner::class)
class EintragErinnerungWorkerTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var planer: EintragErinnerungPlaner
    private lateinit var benachrichtigungen: Benachrichtigungen
    private val heute = LocalDate.of(2026, 11, 25)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        planer = EintragErinnerungPlaner(context, zeit)
        benachrichtigungen = Benachrichtigungen(context)
        zeit.aktuell = um(25, 19)
    }

    private fun worker(datum: LocalDate = heute): EintragErinnerungWorker =
        TestListenableWorkerBuilder<EintragErinnerungWorker>(context)
            .setInputData(workDataOf(EintragErinnerungPlaner.DATUM to datum.toString()))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                    EintragErinnerungWorker(appContext, workerParameters, konto, prefs, planer, benachrichtigungen, zeit)
            })
            .build()

    private fun angezeigt() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    private fun geplant(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(EintragErinnerungPlaner.ARBEIT_NAME).get()
            .filter { it.state == WorkInfo.State.ENQUEUED }

    @Test
    fun `Benachrichtigung ohne Eintrag und naechster Arbeitstag geplant`() {
        assertThat(runBlocking { worker().doWork() }).isEqualTo(ListenableWorker.Result.success())
        val n = angezeigt().single()
        assertThat(n.extras.getString("android.title")).isEqualTo("Heute noch keine Zeit erfasst")
        assertThat(n.contentIntent).isNotNull()
        // morgen (Do) 19:00 – ohne Verlauf Ersatzuhrzeit
        assertThat(geplant().single().initialDelayMillis).isEqualTo(Duration.ofHours(24).toMillis())
    }

    @Test
    fun `keine Benachrichtigung mit Buchung oder halber Abwesenheit`() {
        blockierend { buchungen.speichern(Zeitbuchung("b", um(25, 8), um(25, 16), BERLIN, BuchungsTyp.ARBEIT)) }
        runBlocking { worker().doWork() }
        assertThat(angezeigt()).isEmpty()

        blockierend { buchungen.loeschen("b") }
        blockierend { abwesenheiten.speichern(Abwesenheit("a", heute, AbwesenheitsTyp.URLAUB, Umfang.HALB)) }
        runBlocking { worker().doWork() }
        assertThat(angezeigt()).isEmpty()
        assertThat(geplant()).hasSize(1)
    }

    @Test
    fun `keine Benachrichtigung, wenn der Worker erst am Folgetag laeuft oder abgeschaltet`() {
        runBlocking { worker(datum = heute.minusDays(1)).doWork() }
        assertThat(angezeigt()).isEmpty()

        blockierend { prefs.setzeEintragErinnerung(false) }
        runBlocking { worker().doWork() }
        assertThat(angezeigt()).isEmpty()
        assertThat(geplant()).isEmpty()
    }

    @Test
    fun `Planer - heute 19 Uhr, nach Eintrag naechster Arbeitstag, Freitag auf Montag`() {
        zeit.aktuell = um(25, 8)
        planer.planen(planer.ziel(blockierendDaten(), aktiv = true))
        assertThat(geplant().single().initialDelayMillis).isEqualTo(Duration.ofHours(11).toMillis())

        zeit.aktuell = um(27, 20) // Freitag nach der Uhrzeit -> Montag 19:00
        planer.planen(planer.ziel(blockierendDaten(), aktiv = true))
        assertThat(geplant().single().initialDelayMillis).isEqualTo(Duration.ofHours(71).toMillis())

        planer.planen(planer.ziel(blockierendDaten(), aktiv = false))
        assertThat(geplant()).isEmpty()
    }

    private fun blockierendDaten() = runBlocking { konto.aktuell() }

    @Test
    fun `App-Start nach dem heutigen Termin ersetzt den faelligen Auftrag nicht`() {
        zeit.aktuell = um(25, 17)
        planer.planen(um(25, 19).atZone(BERLIN))
        val auftrag = geplant().single().id

        // Start nach 19 Uhr: nach aktuellem Stand wäre der nächste Termin morgen
        zeit.aktuell = um(25, 19, 5)
        planer.planen(um(26, 19).atZone(BERLIN))

        assertThat(geplant().map { it.id }).containsExactly(auftrag)
    }

    @Test
    fun `Vor dem Termin wandert der Auftrag mit der neuen Uhrzeit`() {
        zeit.aktuell = um(25, 17)
        planer.planen(um(25, 19).atZone(BERLIN))
        zeit.aktuell = um(25, 18)
        planer.planen(um(25, 19, 30).atZone(BERLIN))

        assertThat(geplant().single().initialDelayMillis).isEqualTo(Duration.ofMinutes(90).toMillis())
    }
}
