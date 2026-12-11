package de.dsadm.zeitkonto

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import de.dsadm.zeitkonto.data.backup.SicherungPlaner
import de.dsadm.zeitkonto.data.backup.AutoBackupEinstellung
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.di.AppScope
import de.dsadm.zeitkonto.erinnerung.Benachrichtigungen
import de.dsadm.zeitkonto.erinnerung.EintragErinnerungPlaner
import de.dsadm.zeitkonto.erinnerung.ErinnerungPlaner
import de.dsadm.zeitkonto.schnellzugriff.SchnellzugriffAktualisierer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ZeitkontoApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var prefs: AppPreferences
    @Inject lateinit var planer: ErinnerungPlaner
    @Inject lateinit var benachrichtigungen: Benachrichtigungen
    @Inject lateinit var eintragPlaner: EintragErinnerungPlaner
    @Inject lateinit var sicherungPrefs: SicherungPreferences
    @Inject lateinit var autoBackup: AutoBackupEinstellung
    @Inject lateinit var sicherungPlaner: SicherungPlaner
    @Inject lateinit var konto: KontoRepository
    @Inject lateinit var schnellzugriff: SchnellzugriffAktualisierer
    @Inject lateinit var zeit: Zeitgeber
    @Inject @AppScope lateinit var appScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        benachrichtigungen.kanalAnlegen()
        // Android-Backup: Agenten-Schalter an die (evtl. vom alten Gerät übernommene) Einstellung angleichen
        appScope.launch { autoBackup.abgleichen() }
        // Ausstempel-Erinnerung bei jedem Start, jedem Kommen/Gehen und jeder Änderung des Schalters neu planen
        appScope.launch {
            combine(konto.kontoDaten, prefs.einstellungen.map { it.erinnerungAktiv }.distinctUntilChanged()) { daten, aktiv ->
                planer.faellig(daten, aktiv)
            }
                .distinctUntilChanged()
                .collect { planer.planen(it) }
        }
        // Erinnerung „Heute noch keine Zeit erfasst“: nach jeder Datenänderung neu planen (gelernte Uhrzeit)
        appScope.launch {
            combine(konto.kontoDaten, prefs.einstellungen.map { it.eintragErinnerungAktiv }.distinctUntilChanged()) { daten, aktiv ->
                eintragPlaner.ziel(daten, aktiv)
            }
                .distinctUntilChanged()
                .collect { eintragPlaner.planen(it) }
        }
        // Tägliche Sicherung entsprechend der Konfiguration planen
        appScope.launch {
            sicherungPrefs.konfig
                .map { Triple(it.zielTyp, it.zielKonfiguriert, it.automatisch) }
                .distinctUntilChanged()
                .collect { sicherungPlaner.planen(sicherungPrefs.konfig.first()) }
        }
        // Nach jeder Datenänderung eine (verzögerte) Sicherung anstoßen
        appScope.launch {
            konto.kontoDaten.filterNotNull().drop(1).collect {
                sicherungPlaner.nachAenderung(sicherungPrefs.konfig.first())
            }
        }
        // Erledigte Erinnerungen aus der Leiste nehmen (ausgestempelt per App, Widget oder Kachel; Zeit erfasst)
        appScope.launch {
            konto.kontoDaten.filterNotNull().collect { benachrichtigungen.aufraeumen(it, zeit.jetzt(), zeit.zone()) }
        }
        // Widget und Kachel bei Start und nach jeder Datenänderung (auch Einrichtung, Wiederherstellung) aktualisieren
        appScope.launch {
            konto.kontoDaten.collect { schnellzugriff.aktualisieren() }
        }
    }
}
