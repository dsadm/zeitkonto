package de.dsadm.zeitkonto.data.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Automatische Sicherung; schreibt nur, wenn sich die Daten seit der letzten Sicherung geändert haben.
 * Wiederholt wird nur, was sich von selbst geben kann (Netz, Serverfehler 5xx) – höchstens [MAX_VERSUCHE]-mal.
 */
@HiltWorker
class SicherungWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dienst: SicherungsDienst,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (val ergebnis = dienst.sichern(SicherungsAnlass.AUTOMATISCH)) {
        is SicherungsErgebnis.Fehler ->
            if (ergebnis.info.wiederholbar && runAttemptCount < MAX_VERSUCHE) Result.retry() else Result.failure()
        else -> Result.success()
    }

    companion object {
        const val MAX_VERSUCHE = 3
    }
}

@Singleton
class SicherungPlaner @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val workManager get() = WorkManager.getInstance(context)

    private fun bedingungen(k: SicherungKonfig) = Constraints.Builder()
        .setRequiredNetworkType(if (k.zielTyp == ZielTyp.WEBDAV) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
        .setRequiresStorageNotLow(true)
        .build()

    /** Tägliche Sicherung ein-/ausplanen. */
    fun planen(k: SicherungKonfig) {
        if (!k.zielKonfiguriert || !k.automatisch) {
            workManager.cancelUniqueWork(TAEGLICH)
            workManager.cancelUniqueWork(NACH_AENDERUNG)
            return
        }
        val anfrage = PeriodicWorkRequestBuilder<SicherungWorker>(1, TimeUnit.DAYS)
            .setConstraints(bedingungen(k))
            .addTag(TAEGLICH)
            .build()
        workManager.enqueueUniquePeriodicWork(TAEGLICH, ExistingPeriodicWorkPolicy.UPDATE, anfrage)
    }

    /** Nach einer Änderung: mit Verzögerung sichern; weitere Änderungen verschieben den Zeitpunkt. */
    fun nachAenderung(k: SicherungKonfig) {
        if (!k.zielKonfiguriert || !k.automatisch) return
        val anfrage = OneTimeWorkRequestBuilder<SicherungWorker>()
            .setInitialDelay(VERZOEGERUNG_MINUTEN, TimeUnit.MINUTES)
            .setConstraints(bedingungen(k))
            .addTag(NACH_AENDERUNG)
            .build()
        workManager.enqueueUniqueWork(NACH_AENDERUNG, ExistingWorkPolicy.REPLACE, anfrage)
    }

    companion object {
        const val TAEGLICH = "sicherung_taeglich"
        const val NACH_AENDERUNG = "sicherung_nach_aenderung"
        const val VERZOEGERUNG_MINUTEN = 15L
    }
}
