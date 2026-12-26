package de.dsadm.zeitkonto.erinnerung

import de.dsadm.zeitkonto.domain.rechner.Tageszuordnung
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.provider.Settings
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
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.rechner.EintragErinnerung
import de.dsadm.zeitkonto.domain.rechner.Erinnerung
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.Stempeln
import de.dsadm.zeitkonto.ui.MainActivity
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plant die Erinnerung „Ausstempeln vergessen?“ über WorkManager (übersteht Neustarts): wenn die
 * offene Arbeitsbuchung als vergessen gilt (Höchstarbeitszeit plus Puffer nach dem Kommen) und
 * danach alle 24 h, solange sie offen bleibt. So passt der Zeitpunkt auch zu Spät- und Nachtschicht.
 */
@Singleton
class ErinnerungPlaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val zeit: Zeitgeber,
) {
    /** Ab wann erinnert wird; `null` = gar nicht (abgeschaltet, nicht eingerichtet, nichts offen). */
    fun faellig(daten: KontoDaten?, aktiv: Boolean): Instant? =
        if (!aktiv || daten == null) null else Erinnerung.faellig(daten.buchungen, Stempeln.grenze(daten.einstellungen))

    /**
     * Plant die nächste Erinnerung ab [faellig]. Ein heute fälliger oder gerade laufender Auftrag
     * bleibt stehen (er plant nach seinem Lauf selbst neu) – sonst würde ein App-Start kurz nach
     * dem Termin die Erinnerung um einen Tag verschieben. [nachLauf] setzt der Auftrag selbst.
     */
    fun planen(faellig: Instant?, nachLauf: Boolean = false) {
        val workManager = WorkManager.getInstance(context)
        if (faellig == null) {
            workManager.cancelUniqueWork(ARBEIT_NAME)
            return
        }
        val jetzt = zeit.jetzt().atZone(zeit.zone())
        if (!nachLauf && workManager.faelligOderLaufend(ARBEIT_NAME, jetzt)) return
        val ziel = Erinnerung.naechsterZeitpunkt(faellig, jetzt.toInstant()).atZone(jetzt.zone)
        val verzoegerung = Duration.between(jetzt, ziel)
        val anfrage = OneTimeWorkRequestBuilder<ErinnerungWorker>()
            .setInitialDelay(verzoegerung.toMillis(), TimeUnit.MILLISECONDS)
            .addTag(ARBEIT_NAME)
            .addTag(zielTag(ziel))
            .build()
        workManager.enqueueUniqueWork(ARBEIT_NAME, ExistingWorkPolicy.REPLACE, anfrage)
    }

    companion object {
        const val ARBEIT_NAME = "erinnerung_ausstempeln"
    }
}

/** Zeigt die Benachrichtigung, wenn eine Arbeitsbuchung als vergessen gilt, und plant den nächsten Termin. */
@HiltWorker
class ErinnerungWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val konto: KontoRepository,
    private val prefs: AppPreferences,
    private val planer: ErinnerungPlaner,
    private val benachrichtigungen: Benachrichtigungen,
    private val zeit: Zeitgeber,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val aktiv = prefs.einstellungen.first().erinnerungAktiv
        val daten = konto.aktuell()
        if (aktiv && daten != null && Erinnerung.erinnernNoetig(daten.buchungen, zeit.jetzt(), Stempeln.grenze(daten.einstellungen))) {
            benachrichtigungen.ausstempelnVergessen()
        }
        planer.planen(planer.faellig(daten, aktiv), nachLauf = true)
        return Result.success()
    }
}

/**
 * Plant die abendliche Erinnerung „Heute noch keine Zeit erfasst“ auf den nächsten Arbeitstag ohne
 * Eintrag. Wird bei jeder Datenänderung neu geplant, damit die gelernte Uhrzeit mitwandert.
 */
@Singleton
class EintragErinnerungPlaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val zeit: Zeitgeber,
) {
    /** Nächster Termin nach aktuellem Stand; `null` = keiner (abgeschaltet, nicht eingerichtet, kein Soll). */
    fun ziel(daten: KontoDaten?, aktiv: Boolean): ZonedDateTime? =
        if (!aktiv || daten == null) null else EintragErinnerung.naechsterZeitpunkt(zeit.jetzt().atZone(zeit.zone()), daten)

    /** Wie [ErinnerungPlaner.planen]: ein heute fälliger oder laufender Auftrag bleibt stehen. */
    fun planen(ziel: ZonedDateTime?, nachLauf: Boolean = false) {
        val workManager = WorkManager.getInstance(context)
        if (ziel == null) {
            workManager.cancelUniqueWork(ARBEIT_NAME)
            return
        }
        if (!nachLauf && workManager.faelligOderLaufend(ARBEIT_NAME, zeit.jetzt().atZone(zeit.zone()))) return
        val verzoegerung = Duration.between(zeit.jetzt(), ziel.toInstant()).toMillis().coerceAtLeast(0)
        val anfrage = OneTimeWorkRequestBuilder<EintragErinnerungWorker>()
            .setInitialDelay(verzoegerung, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(DATUM to ziel.toLocalDate().toString()))
            .addTag(ARBEIT_NAME)
            .addTag(zielTag(ziel))
            .build()
        workManager.enqueueUniqueWork(ARBEIT_NAME, ExistingWorkPolicy.REPLACE, anfrage)
    }

    companion object {
        const val ARBEIT_NAME = "erinnerung_eintrag"
        const val DATUM = "datum"
    }
}

/**
 * Zeigt die Benachrichtigung, wenn am geplanten Tag noch nichts eingetragen ist, und plant den
 * nächsten Termin. Läuft der Worker (etwa wegen Doze) erst am Folgetag, entfällt die Erinnerung.
 */
@HiltWorker
class EintragErinnerungWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val konto: KontoRepository,
    private val prefs: AppPreferences,
    private val planer: EintragErinnerungPlaner,
    private val benachrichtigungen: Benachrichtigungen,
    private val zeit: Zeitgeber,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val aktiv = prefs.einstellungen.first().eintragErinnerungAktiv
        val daten = konto.aktuell()
        val heute = zeit.jetzt().atZone(zeit.zone()).toLocalDate()
        val geplant = inputData.getString(EintragErinnerungPlaner.DATUM)?.let(LocalDate::parse)
        if (aktiv && daten != null && geplant == heute && EintragErinnerung.erinnernNoetig(heute, daten)) {
            benachrichtigungen.eintragFehlt()
        }
        planer.planen(planer.ziel(daten, aktiv), nachLauf = true)
        return Result.success()
    }
}

private const val ZIEL_PRAEFIX = "ziel:"

/** Merkt sich den Zielzeitpunkt am Auftrag (die Verzögerung allein verrät ihn nicht). */
private fun zielTag(ziel: ZonedDateTime) = ZIEL_PRAEFIX + ziel.toInstant().toEpochMilli()

/**
 * `true`, wenn der eindeutige Auftrag [name] gerade läuft oder heute schon fällig ist, aber noch
 * wartet (Doze, App-Start durch den Auftrag selbst). Ältere Aufträge zählen nicht – sie wären ohnehin
 * wirkungslos und würden sonst ein Neuplanen dauerhaft blockieren.
 */
private fun WorkManager.faelligOderLaufend(name: String, jetzt: ZonedDateTime): Boolean =
    getWorkInfosForUniqueWork(name).get().any { info ->
        when (info.state) {
            WorkInfo.State.RUNNING -> true
            WorkInfo.State.ENQUEUED -> {
                val ziel = info.tags.firstOrNull { it.startsWith(ZIEL_PRAEFIX) }?.removePrefix(ZIEL_PRAEFIX)?.toLongOrNull()
                    ?.let { java.time.Instant.ofEpochMilli(it).atZone(jetzt.zone) }
                ziel != null && !ziel.isAfter(jetzt) && ziel.toLocalDate() == jetzt.toLocalDate()
            }
            else -> false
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

    /** „Heute noch keine Zeit erfasst“; Tippen öffnet die App. @return true, wenn angezeigt. */
    fun eintragFehlt(): Boolean {
        if (!darfBenachrichtigen()) return false
        kanalAnlegen()
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context, ID_EINTRAG_FEHLT, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val benachrichtigung = NotificationCompat.Builder(context, KANAL_ERINNERUNG)
            .setSmallIcon(R.drawable.ic_stat_zeitkonto)
            .setContentTitle(context.getString(R.string.benachrichtigung_eintrag_titel))
            .setContentText(context.getString(R.string.benachrichtigung_eintrag_text))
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
            NotificationManagerCompat.from(context).notify(ID_EINTRAG_FEHLT, benachrichtigung)
        } catch (_: SecurityException) {
            return false
        }
        return true
    }

    /** Nimmt Erinnerungen zurück, deren Anlass sich erledigt hat (ausgestempelt, Zeit erfasst). */
    fun aufraeumen(daten: KontoDaten, jetzt: Instant, zone: ZoneId) {
        val manager = NotificationManagerCompat.from(context)
        ueberholt(daten, jetzt, zone).forEach { manager.cancel(it) }
    }

    companion object {
        const val KANAL_ERINNERUNG = "erinnerung"
        const val ID_VERGESSEN = 1
        const val ID_EINTRAG_FEHLT = 2

        /** Ids der Erinnerungen, die beim Datenstand [daten] nicht mehr zutreffen. */
        fun ueberholt(daten: KontoDaten, jetzt: Instant, zone: ZoneId): List<Int> = buildList {
            val heute = jetzt.atZone(zone).toLocalDate()
            if (!Erinnerung.erinnernNoetig(daten.buchungen, jetzt, Stempeln.grenze(daten.einstellungen))) add(ID_VERGESSEN)
            // Wie beim Planen: Ein Block nach Mitternacht kann noch zur Nachtschicht des Vortags gehören
            if (Tageszuordnung.jeTag(daten.buchungen).containsKey(heute) || daten.abwesenheiten.any { it.datum == heute }) add(ID_EINTRAG_FEHLT)
        }
    }
}

/**
 * Ob Erinnerungen den Nutzer nicht erreichen: Benachrichtigungen für die App aus (bzw. Berechtigung
 * abgelehnt) oder der Erinnerungskanal stummgeschaltet. Ein noch nicht angelegter Kanal gilt als offen.
 */
fun benachrichtigungenBlockiert(context: Context): Boolean {
    val manager = NotificationManagerCompat.from(context)
    if (!manager.areNotificationsEnabled()) return true
    val kanal = manager.getNotificationChannel(Benachrichtigungen.KANAL_ERINNERUNG) ?: return false
    return kanal.importance == NotificationManager.IMPORTANCE_NONE
}

/** Die Benachrichtigungs-Einstellungen der App in Android. */
fun benachrichtigungsEinstellungen(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
