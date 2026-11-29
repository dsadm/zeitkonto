package de.dsadm.zeitkonto.schnellzugriff

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.glance.appwidget.updateAll
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.StempelErgebnis
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Bringt Widget und Kachel nach einer Datenänderung auf den neuesten Stand. */
interface SchnellzugriffAktualisierer {
    suspend fun aktualisieren()
}

@Singleton
class SystemAktualisierer @Inject constructor(@param:ApplicationContext private val context: Context) : SchnellzugriffAktualisierer {
    override suspend fun aktualisieren() {
        runCatching { ZeitkontoWidget().updateAll(context) }
        runCatching { TileService.requestListeningState(context, ComponentName(context, StempelKachel::class.java)) }
    }
}

/** Stempelaktionen für Widget und Kachel – dieselben Regeln wie auf dem Heute-Screen. */
@Singleton
class SchnellAktionen @Inject constructor(
    private val konto: KontoRepository,
    private val buchungen: ZeitbuchungRepository,
    private val zeit: Zeitgeber,
    private val aktualisierer: SchnellzugriffAktualisierer,
) {
    suspend fun status(): SchnellStatus = SchnellStatusRechner.berechne(konto.kontoDaten.first(), zeit.jetzt(), zeit.zone())

    /** Aktueller Status bei jeder Datenänderung (für eine laufende Widget-Sitzung). */
    val statusFlow: Flow<SchnellStatus> = konto.kontoDaten.map { SchnellStatusRechner.berechne(it, zeit.jetzt(), zeit.zone()) }

    /**
     * Kommen, wenn nicht anwesend, sonst Gehen (beendet auch eine laufende Pause).
     * @return `null`, wenn direktes Stempeln nicht möglich ist (Einrichtung offen, vergessene Buchung)
     */
    suspend fun kommenOderGehen(): StempelErgebnis? {
        val s = status()
        if (!s.stempelnMoeglich) return null
        val ergebnis = if (s.anwesend) buchungen.gehen() else buchungen.kommen()
        aktualisierer.aktualisieren()
        return ergebnis
    }

    /** Pause beginnen oder beenden; nur bei Anwesenheit. */
    suspend fun pauseUmschalten(): StempelErgebnis? {
        val s = status()
        if (!s.stempelnMoeglich || !s.anwesend) return null
        val ergebnis = if (s.status == StempelStatus.IN_PAUSE) buchungen.pauseBeenden() else buchungen.pauseStarten()
        aktualisierer.aktualisieren()
        return ergebnis
    }
}

/** Zugriff für Komponenten, die Hilt nicht selbst erzeugt (Glance-Widget, Action-Callbacks). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SchnellzugriffEinstieg {
    fun aktionen(): SchnellAktionen

    companion object {
        fun aus(context: Context): SchnellzugriffEinstieg =
            EntryPointAccessors.fromApplication(context.applicationContext, SchnellzugriffEinstieg::class.java)
    }
}
