package de.dsadm.zeitkonto

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.di.AppScope
import de.dsadm.zeitkonto.erinnerung.Benachrichtigungen
import de.dsadm.zeitkonto.erinnerung.ErinnerungPlaner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ZeitkontoApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var prefs: AppPreferences
    @Inject lateinit var planer: ErinnerungPlaner
    @Inject lateinit var benachrichtigungen: Benachrichtigungen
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
    }
}
