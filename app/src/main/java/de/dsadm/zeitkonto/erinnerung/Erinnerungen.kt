package de.dsadm.zeitkonto.erinnerung

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.rechner.Erinnerung
import de.dsadm.zeitkonto.ui.MainActivity
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Plant die tägliche Erinnerung „Ausstempeln vergessen?“ über WorkManager (übersteht Neustarts). */
@Singleton
class ErinnerungPlaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val zeit: Zeitgeber,
) {
    fun planen(uhrzeit: LocalTime, aktiv: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (!aktiv) {
            workManager.cancelUniqueWork(ARBEIT_NAME)
            return
        }
        val jetzt = zeit.jetzt().atZone(zeit.zone())
        val ziel = Erinnerung.naechsterZeitpunkt(jetzt, uhrzeit)
        val verzoegerung = Duration.between(jetzt, ziel)
        val anfrage = OneTimeWorkRequestBuilder<ErinnerungWorker>()
            .setInitialDelay(verzoegerung.toMillis(), TimeUnit.MILLISECONDS)
            .addTag(ARBEIT_NAME)
            .build()
        workManager.enqueueUniqueWork(ARBEIT_NAME, ExistingWorkPolicy.REPLACE, anfrage)
    }

    companion object {
        const val ARBEIT_NAME = "erinnerung_ausstempeln"
    }
}

/** Zeigt die Benachrichtigung, wenn noch eine Arbeitsbuchung offen ist, und plant den nächsten Tag. */
@HiltWorker
class ErinnerungWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val buchungen: ZeitbuchungRepository,
    private val prefs: AppPreferences,
    private val planer: ErinnerungPlaner,
    private val benachrichtigungen: Benachrichtigungen,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val einstellungen = prefs.einstellungen.first()
        if (einstellungen.erinnerungAktiv && Erinnerung.erinnernNoetig(buchungen.offene.first())) {
            benachrichtigungen.ausstempelnVergessen()
        }
        planer.planen(einstellungen.erinnerungUhrzeit, einstellungen.erinnerungAktiv)
        return Result.success()
    }
}

@Singleton
class Benachrichtigungen @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun kanalAnlegen() {
        val kanal = NotificationChannel(
            KANAL_ERINNERUNG,
            context.getString(R.string.benachrichtigung_kanal_erinnerung),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.benachrichtigung_kanal_erinnerung_beschreibung) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(kanal)
    }

    fun darfBenachrichtigen(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** @return true, wenn die Benachrichtigung angezeigt wurde. */
    fun ausstempelnVergessen(): Boolean {
        if (!darfBenachrichtigen()) return false
        kanalAnlegen()
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_KORREKTUR, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val benachrichtigung = NotificationCompat.Builder(context, KANAL_ERINNERUNG)
            .setSmallIcon(R.drawable.ic_stat_zeitkonto)
            .setContentTitle(context.getString(R.string.benachrichtigung_vergessen_titel))
            .setContentText(context.getString(R.string.benachrichtigung_vergessen_text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, KANAL_ERINNERUNG)
                    .setSmallIcon(R.drawable.ic_stat_zeitkonto)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.benachrichtigung_oeffentlich))
                    .build(),
            )
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID_VERGESSEN, benachrichtigung)
        } catch (_: SecurityException) {
            return false
        }
        return true
    }

    companion object {
        const val KANAL_ERINNERUNG = "erinnerung"
        const val ID_VERGESSEN = 1
    }
}
