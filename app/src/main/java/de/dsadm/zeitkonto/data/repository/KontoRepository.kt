package de.dsadm.zeitkonto.data.repository

import de.dsadm.zeitkonto.di.AppScope
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import javax.inject.Inject
import javax.inject.Singleton

/** Der Datenstand für die Berechnung, als fertiges [Zeitkonto]. */
interface KontoRepository {
    /**
     * Das Zeitkonto zum aktuellen Datenstand; `null` vor der Einrichtung. Fortlaufend und geteilt:
     * je Datenstand gibt es genau eine Instanz für alle Screens, Widget und Hintergrund, sodass
     * abgeschlossene Tage nur einmal gerechnet werden.
     */
    val konto: Flow<Zeitkonto?>

    /** Die Rohdaten hinter [konto], für Abnehmer, die nicht rechnen. */
    val kontoDaten: Flow<KontoDaten?> get() = konto.map { it?.daten }

    /**
     * Einmalige, frisch aus der Datenbank gelesene Abfrage – für Lesen direkt nach dem Schreiben.
     * [konto] kann dann noch kurz den Stand vor der Änderung liefern.
     */
    suspend fun aktuellesKonto(): Zeitkonto? = konto.first()

    suspend fun aktuell(): KontoDaten? = aktuellesKonto()?.daten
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

    override val konto: Flow<Zeitkonto?> = frisch.map { it?.let(::Zeitkonto) }
        .shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0), replay = 1)

    override suspend fun aktuellesKonto(): Zeitkonto? = frisch.first()?.let(::Zeitkonto)
}
