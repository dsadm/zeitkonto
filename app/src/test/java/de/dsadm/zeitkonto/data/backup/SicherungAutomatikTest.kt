package de.dsadm.zeitkonto.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Automatische Sicherung: Worker (Wiederholen bei Fehlern) und Planung über WorkManager. */
@RunWith(RobolectricTestRunner::class)
class SicherungWorkerTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var sPrefs: SicherungPreferences
    private lateinit var fabrik: TestZielFabrik
    private lateinit var dienst: SicherungsDienst

    @Before
    fun setUp() {
        sPrefs = SicherungPreferences(dataStore)
        val geheimnisse = TestGeheimnisse()
        val basis = File(context.cacheDir, "automatik-${UUID.randomUUID()}")
        fabrik = TestZielFabrik(context, geheimnisse, File(basis, "ziel"), File(basis, "lokal"))
        dienst = SicherungsDienst(db, prefs, sPrefs, geheimnisse, fabrik, zeit, AppInfo("1.2.3", "Testgerät"))
    }

    private fun worker(versuch: Int = 0): SicherungWorker = TestListenableWorkerBuilder<SicherungWorker>(context)
        .setRunAttemptCount(versuch)
        .setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                SicherungWorker(appContext, workerParameters, dienst)
        })
        .build()

    private fun zielEinrichten() = blockierend {
        sPrefs.setzeOrdner("content://test/ordner", "Test")
        buchungen.speichern(Zeitbuchung("b1", um(25, 8), um(25, 16), BERLIN, BuchungsTyp.ARBEIT))
    }

    @Test
    fun `Erfolgreiche Sicherung schreibt eine Datei`() {
        zielEinrichten()
        assertThat(runBlocking { worker().doWork() }).isEqualTo(ListenableWorker.Result.success())
        assertThat(fabrik.ordner.listFiles().orEmpty().map { it.name }.filter(BackupDateiname::istBackup)).hasSize(1)
    }

    @Test
    fun `Ohne Ziel ist nichts zu tun`() {
        assertThat(runBlocking { worker().doWork() }).isEqualTo(ListenableWorker.Result.success())
    }

    @Test
    fun `Fehler wird wiederholt, nach drei Versuchen aufgegeben`() {
        zielEinrichten()
        fabrik.defekt = true
        assertThat(runBlocking { worker(versuch = 0).doWork() }).isEqualTo(ListenableWorker.Result.retry())
        assertThat(runBlocking { worker(versuch = SicherungWorker.MAX_VERSUCHE - 1).doWork() }).isEqualTo(ListenableWorker.Result.retry())
        assertThat(runBlocking { worker(versuch = SicherungWorker.MAX_VERSUCHE).doWork() }).isEqualTo(ListenableWorker.Result.failure())
        assertThat(runBlocking { sPrefs.konfig.first() }.letzterFehler).isNotNull()
    }

    @Test
    fun `Nur Netz- und Serverfehler 5xx werden wiederholt`() {
        zielEinrichten()
        fabrik.defekt = true
        fun ergebnis(f: Throwable): ListenableWorker.Result {
            fabrik.fehler = { f }
            return runBlocking { worker(versuch = 0).doWork() }
        }
        assertThat(ergebnis(SicherungsFehler(FehlerGrund.SERVER, "503"))).isEqualTo(ListenableWorker.Result.retry())
        assertThat(ergebnis(java.net.SocketTimeoutException("timeout"))).isEqualTo(ListenableWorker.Result.retry())
        assertThat(ergebnis(SicherungsFehler(FehlerGrund.ANMELDUNG, "401"))).isEqualTo(ListenableWorker.Result.failure())
        assertThat(ergebnis(SicherungsFehler(FehlerGrund.SERVER, "403"))).isEqualTo(ListenableWorker.Result.failure())
        assertThat(ergebnis(SicherungsFehler(FehlerGrund.SCHLUESSEL))).isEqualTo(ListenableWorker.Result.failure())
        assertThat(ergebnis(SicherungsFehler(FehlerGrund.KEIN_ZUGRIFF))).isEqualTo(ListenableWorker.Result.failure())
    }
}

@RunWith(RobolectricTestRunner::class)
class SicherungPlanerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var planer: SicherungPlaner

    private val ordner = SicherungKonfig(zielTyp = ZielTyp.ORDNER, ordnerUri = "content://test/ordner")
    private val webdav = SicherungKonfig(zielTyp = ZielTyp.WEBDAV, webdavUrl = "https://nas.local/dav")

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        planer = SicherungPlaner(context)
    }

    private fun aktiv(name: String): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get().filter { !it.state.isFinished }

    @Test
    fun `Taegliche Sicherung in einen Ordner braucht kein Netz, aber genug Speicher`() {
        planer.planen(ordner)
        val w = aktiv(SicherungPlaner.TAEGLICH).single()
        assertThat(w.periodicityInfo?.repeatIntervalMillis).isEqualTo(TimeUnit.DAYS.toMillis(1))
        assertThat(w.constraints.requiredNetworkType).isEqualTo(NetworkType.NOT_REQUIRED)
        assertThat(w.constraints.requiresStorageNotLow()).isTrue()
    }

    @Test
    fun `WebDAV-Sicherung wartet auf eine Netzverbindung`() {
        planer.planen(webdav)
        assertThat(aktiv(SicherungPlaner.TAEGLICH).single().constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
    }

    @Test
    fun `Ausschalten oder fehlendes Ziel streicht beide Auftraege`() {
        planer.planen(ordner)
        planer.nachAenderung(ordner)
        assertThat(aktiv(SicherungPlaner.TAEGLICH)).hasSize(1)
        assertThat(aktiv(SicherungPlaner.NACH_AENDERUNG)).hasSize(1)
        planer.planen(ordner.copy(automatisch = false))
        assertThat(aktiv(SicherungPlaner.TAEGLICH)).isEmpty()
        assertThat(aktiv(SicherungPlaner.NACH_AENDERUNG)).isEmpty()
        planer.planen(ordner)
        planer.planen(SicherungKonfig())
        assertThat(aktiv(SicherungPlaner.TAEGLICH)).isEmpty()
    }

    @Test
    fun `Nach einer Aenderung verzoegert, weitere Aenderungen ersetzen den Auftrag`() {
        planer.nachAenderung(ordner)
        val erster = aktiv(SicherungPlaner.NACH_AENDERUNG).single()
        assertThat(erster.initialDelayMillis).isEqualTo(TimeUnit.MINUTES.toMillis(SicherungPlaner.VERZOEGERUNG_MINUTEN))
        planer.nachAenderung(ordner)
        val zweiter = aktiv(SicherungPlaner.NACH_AENDERUNG).single()
        assertThat(zweiter.id).isNotEqualTo(erster.id)
    }

    @Test
    fun `Ohne automatische Sicherung wird nach Aenderungen nichts geplant`() {
        planer.nachAenderung(ordner.copy(automatisch = false))
        planer.nachAenderung(SicherungKonfig())
        assertThat(aktiv(SicherungPlaner.NACH_AENDERUNG)).isEmpty()
    }
}

/** Schalter für Android Auto Backup: Anzeige (DataStore) und Agent (SharedPreferences) bleiben gleich. */
@RunWith(RobolectricTestRunner::class)
class AutoBackupEinstellungTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `Standard ist an`() {
        assertThat(AutoBackupSchalter.aktiv(context)).isTrue()
    }

    @Test
    fun `Setzen schaltet Anzeige und Agent gemeinsam`() {
        val e = AutoBackupEinstellung(context, prefs)
        blockierend { e.setzen(false) }
        assertThat(AutoBackupSchalter.aktiv(context)).isFalse()
        blockierend { assertThat(prefs.einstellungen.first().androidAutoBackup).isFalse() }
        blockierend { e.setzen(true) }
        assertThat(AutoBackupSchalter.aktiv(context)).isTrue()
    }

    @Test
    fun `Nach einem Geraetewechsel gleicht der Abgleich den Agenten an die Anzeige an`() {
        // Wiederhergestellt: DataStore sagt „aus“, die SharedPreferences des Agenten fehlen (Standard „an“)
        blockierend { prefs.setzeAndroidAutoBackup(false) }
        assertThat(AutoBackupSchalter.aktiv(context)).isTrue()
        blockierend { AutoBackupEinstellung(context, prefs).abgleichen() }
        assertThat(AutoBackupSchalter.aktiv(context)).isFalse()
    }
}
