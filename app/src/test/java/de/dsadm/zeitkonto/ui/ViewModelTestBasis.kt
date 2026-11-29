package de.dsadm.zeitkonto.ui

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import de.dsadm.zeitkonto.data.TestIds
import de.dsadm.zeitkonto.data.TestZeitgeber
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.inMemoryDb
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepositoryImpl
import de.dsadm.zeitkonto.data.repository.KonfigurationRepositoryImpl
import de.dsadm.zeitkonto.data.repository.KontoRepositoryImpl
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepositoryImpl
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/**
 * Basis für ViewModel-Tests: echte Repositories auf In-Memory-Room, DataStore in einer
 * Testdatei, steuerbare Uhr. Standardzeit: Mittwoch, 25.11.2026, 08:00 Europe/Berlin.
 * Ist [einrichten] true, wird wie nach dem Assistenten konfiguriert: 40 h Mo–Fr, BW, Stichtag heute.
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class ViewModelTestBasis(private val einrichten: Boolean = true) {
    protected lateinit var db: ZeitkontoDatabase
    protected val zeit = TestZeitgeber()
    protected val ids = TestIds()
    protected lateinit var buchungen: ZeitbuchungRepositoryImpl
    protected lateinit var abwesenheiten: AbwesenheitRepositoryImpl
    protected lateinit var konfig: KonfigurationRepositoryImpl
    protected lateinit var konto: KontoRepositoryImpl
    protected lateinit var prefs: AppPreferences
    protected lateinit var dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private val prefsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val kontoScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val viewModels = mutableListOf<ViewModel>()

    /**
     * Meldet ein im Test erzeugtes ViewModel an, damit [basisTearDown] es beendet. Sonst laufen
     * seine Coroutines (Room-Flows, Ticker, flowOn(Default)) nach dem Test weiter und können
     * Dispatchers.Main genau dann benutzen, wenn es zurückgesetzt wird
     * („Dispatchers.Main is used concurrently with setting it“).
     */
    protected fun <T : ViewModel> T.verwaltet(): T = also { synchronized(viewModels) { viewModels += it } }

    @Before
    fun basisSetUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDb()
        buchungen = ZeitbuchungRepositoryImpl(db, zeit, ids)
        abwesenheiten = AbwesenheitRepositoryImpl(db, zeit, ids)
        konfig = KonfigurationRepositoryImpl(db, zeit, ids)
        konto = KontoRepositoryImpl(konfig, buchungen, abwesenheiten, kontoScope)
        val datei = File(ApplicationProvider.getApplicationContext<Context>().filesDir, "test-${UUID.randomUUID()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(scope = prefsScope) { datei }
        prefs = AppPreferences(dataStore)
        if (einrichten) {
            runBlocking {
                val heute = zeit.heute()
                konfig.einrichtungAbschliessen(
                    Einstellungen(stichtag = heute),
                    Arbeitszeitmodell.gleichverteilt(ids.neu(), heute, Duration.ofHours(40), MO_FR),
                    Jahreskonfig(heute.year),
                )
                prefs.setzeEinrichtungAbgeschlossen()
            }
        }
    }

    @After
    fun basisTearDown() {
        // Reihenfolge wichtig: erst alle Coroutines beenden und abwarten, dann Main zurücksetzen
        val jobs = synchronized(viewModels) { viewModels.map { it.viewModelScope.coroutineContext.job } }
        runBlocking { withTimeout(10_000) { jobs.forEach { it.cancelAndJoin() }; kontoScope.coroutineContext.job.cancelAndJoin() } }
        prefsScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    protected fun um(tag: Int, stunde: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 11, tag, stunde, minute).atZone(zeit.zone()).toInstant()

    /** Wartet (echte Zeit), bis der Zustand die Bedingung erfüllt. */
    protected fun <T> StateFlow<T>.warteAuf(bedingung: (T) -> Boolean): T =
        runBlocking { withTimeout(10_000) { first(bedingung) } }

    protected fun blockierend(block: suspend () -> Unit) = runBlocking { block() }

    /** Modell ab einem früheren Datum, damit vergangene Tage ein Soll haben. */
    protected fun modellAb(datum: LocalDate) = blockierend {
        val m = konfig.modelle.first().single()
        konfig.speichereModell(m.copy(gueltigAb = datum))
        konfig.speichereEinstellungen(konfig.einstellungen.first()!!.copy(stichtag = datum))
    }

    companion object {
        val MO_FR = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    }
}
