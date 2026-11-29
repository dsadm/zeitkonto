package de.dsadm.zeitkonto.ui

import de.dsadm.zeitkonto.data.TestIds
import de.dsadm.zeitkonto.data.TestZeitgeber
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.inMemoryDb
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepositoryImpl
import de.dsadm.zeitkonto.data.repository.KonfigurationRepositoryImpl
import de.dsadm.zeitkonto.data.repository.KontoRepositoryImpl
import de.dsadm.zeitkonto.data.repository.StandardKonfiguration
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepositoryImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import java.time.LocalDateTime

/**
 * Basis für ViewModel-Tests: echte Repositories auf In-Memory-Room, steuerbare Uhr.
 * Standardzeit: Mittwoch, 25.11.2026, 08:00 Europe/Berlin; Konfiguration = Defaults mit Stichtag heute.
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class ViewModelTestBasis {
    protected lateinit var db: ZeitkontoDatabase
    protected val zeit = TestZeitgeber()
    protected val ids = TestIds()
    protected lateinit var buchungen: ZeitbuchungRepositoryImpl
    protected lateinit var abwesenheiten: AbwesenheitRepositoryImpl
    protected lateinit var konfig: KonfigurationRepositoryImpl
    protected lateinit var konto: KontoRepositoryImpl

    @Before
    fun basisSetUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDb()
        buchungen = ZeitbuchungRepositoryImpl(db, zeit, ids)
        abwesenheiten = AbwesenheitRepositoryImpl(db, zeit, ids)
        konfig = KonfigurationRepositoryImpl(db, zeit, ids)
        konto = KontoRepositoryImpl(konfig, buchungen, abwesenheiten)
        runBlocking { StandardKonfiguration(konfig, zeit, ids).anlegenFallsNoetig() }
    }

    @After
    fun basisTearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    protected fun um(tag: Int, stunde: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 11, tag, stunde, minute).atZone(zeit.zone()).toInstant()

    /** Wartet (echte Zeit), bis der Zustand die Bedingung erfüllt. */
    protected fun <T> StateFlow<T>.warteAuf(bedingung: (T) -> Boolean): T =
        runBlocking { withTimeout(10_000) { first(bedingung) } }

    protected fun blockierend(block: suspend () -> Unit) = runBlocking { block() }
}
