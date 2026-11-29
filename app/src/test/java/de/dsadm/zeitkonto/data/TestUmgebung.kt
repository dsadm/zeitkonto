package de.dsadm.zeitkonto.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

/** Steuerbare Uhr für Tests. */
class TestZeitgeber(var aktuell: Instant = LocalDateTime.of(2026, 11, 25, 8, 0).atZone(BERLIN).toInstant()) : Zeitgeber {
    override fun jetzt(): Instant = aktuell
    override fun zone(): ZoneId = BERLIN
    fun vor(dauer: Duration) {
        aktuell = aktuell.plus(dauer)
    }
}

class TestIds : IdGenerator {
    private val n = AtomicInteger()
    override fun neu(): String = "00000000-0000-0000-0000-%012d".format(n.incrementAndGet())
}

fun inMemoryDb(): ZeitkontoDatabase = Room
    .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), ZeitkontoDatabase::class.java)
    .allowMainThreadQueries()
    .build()
