package de.dsadm.zeitkonto

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import de.dsadm.zeitkonto.data.backup.SicherungPlaner
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.di.AppScope
import de.dsadm.zeitkonto.erinnerung.Benachrichtigungen
import de.dsadm.zeitkonto.erinnerung.ErinnerungPlaner
import kotlinx.coroutines.CoroutineScope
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
    @Inject lateinit var sicherungPrefs: SicherungPreferences
    @Inject lateinit var sicherungPlaner: SicherungPlaner
    @Inject lateinit var konto: KontoRepository
    @Inject @AppScope lateinit var appScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        benachrichtigungen.kanalAnlegen()
        // Erinnerung bei jedem Start und jeder Änderung von Uhrzeit/Schalter neu planen.
        appScope.launch {
            prefs.einstellungen
                .map { it.erinnerungUhrzeit to it.erinnerungAktiv }
                .distinctUntilChanged()
                .collect { (uhrzeit, aktiv) -> planer.planen(uhrzeit, aktiv) }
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
    }
}
