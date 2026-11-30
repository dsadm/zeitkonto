package de.dsadm.zeitkonto.data.repository

import de.dsadm.zeitkonto.di.AppScope
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Der Schnappschuss aller Daten für die Berechnung. Ein echter Seam: Neben [KontoRepositoryImpl]
 * gibt es datenlose Adapter in den Gerätetests (PDF-Export ohne Datenbank).
 */
interface KontoRepository {
    /** Schnappschuss aller Daten für die Berechnung; `null` vor der Einrichtung. Fortlaufend, geteilt. */
    val kontoDaten: Flow<KontoDaten?>

    /**
     * Einmalige, frisch aus der Datenbank gelesene Abfrage – für Lesen direkt nach dem Schreiben.
     * [kontoDaten] kann dann noch kurz den Stand vor der Änderung liefern.
     */
    suspend fun aktuell(): KontoDaten? = kontoDaten.first()
}

@Singleton
class KontoRepositoryImpl @Inject constructor(
    konfiguration: KonfigurationRepository,
    buchungen: ZeitbuchungRepository,
    abwesenheiten: AbwesenheitRepository,
    @AppScope scope: CoroutineScope,
) : KontoRepository {
    /*
     * Einmal geteilt statt kalt: Sonst startet jeder Abnehmer (App, MainViewModel, jeder Screen)
     * eigene Room-Abfragen über alle Tabellen und mappt alle Buchungen neu – auch beim Öffnen
     * eines Tages und bei jeder Änderung mehrfach. Neue Abnehmer bekommen den letzten Stand sofort.
     * replayExpiration 0: ohne Abnehmer wird nichts Veraltetes zwischengespeichert.
     */
    private val frisch: Flow<KontoDaten?> = combine(
        konfiguration.einstellungen,
        konfiguration.modelle,
        buchungen.alle,
        abwesenheiten.alle,
        combine(konfiguration.tagesinfos, konfiguration.jahreskonfigs) { t, j -> t to j },
    ) { einst, modelle, b, a, (tagesinfos, jahreskonfigs) ->
        einst?.let { KontoDaten(it, modelle, b, a, tagesinfos, jahreskonfigs) }
    }

    override val kontoDaten: Flow<KontoDaten?> =
        frisch.shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0), replay = 1)

    override suspend fun aktuell(): KontoDaten? = frisch.first()
}
