package de.dsadm.zeitkonto.data.repository

import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Legt die Default-Konfiguration an (40 h, Mo–Fr, BW, Stichtag heute), falls noch keine existiert.
 * Übergangslösung bis zum Einrichtungsassistenten (Phase 3), der diese Werte überschreibt.
 */
@Singleton
class StandardKonfiguration @Inject constructor(
    private val konfiguration: KonfigurationRepository,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) {
    private val mutex = Mutex()

    suspend fun anlegenFallsNoetig() = mutex.withLock {
        if (konfiguration.einstellungen.first() != null) return@withLock
        val heute = zeit.heute()
        konfiguration.speichereEinstellungen(Einstellungen(stichtag = heute))
        if (konfiguration.modelle.first().isEmpty()) {
            konfiguration.speichereModell(
                Arbeitszeitmodell.gleichverteilt(
                    id = ids.neu(),
                    gueltigAb = heute,
                    wochenstunden = Duration.ofHours(40),
                    arbeitstage = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
                ),
            )
        }
    }
}
