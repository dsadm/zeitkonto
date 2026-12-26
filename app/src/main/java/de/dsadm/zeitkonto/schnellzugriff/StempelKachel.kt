package de.dsadm.zeitkonto.schnellzugriff

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.di.AppScope
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.ui.MainActivity
import de.dsadm.zeitkonto.ui.common.Formatierung
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Was die Kachel zeigt; getrennt vom Service testbar. */
data class KachelAnzeige(val aktiv: Boolean, val titel: String, val untertitel: String, val hinweis: String)

object KachelTexte {
    fun anzeige(c: Context, s: SchnellStatus): KachelAnzeige {
        val titel = c.getString(R.string.kachel_titel)
        val zeit = s.seit?.let(Formatierung::uhrzeit).orEmpty()
        return when {
            !s.eingerichtet -> KachelAnzeige(false, titel, c.getString(R.string.schnell_einrichten), c.getString(R.string.kachel_hinweis_oeffnen))
            s.vergessen -> KachelAnzeige(true, titel, c.getString(R.string.schnell_vergessen), c.getString(R.string.kachel_hinweis_oeffnen))
            s.status == StempelStatus.ARBEITET ->
                KachelAnzeige(true, titel, c.getString(R.string.kachel_seit, zeit), c.getString(R.string.kachel_hinweis_gehen))
            s.status == StempelStatus.IN_PAUSE ->
                KachelAnzeige(true, titel, c.getString(R.string.kachel_pause_seit, zeit), c.getString(R.string.kachel_hinweis_gehen))
            else -> KachelAnzeige(false, titel, c.getString(R.string.schnell_nicht_anwesend), c.getString(R.string.kachel_hinweis_kommen))
        }
    }
}

/**
 * Schnelleinstellungs-Kachel: Tippen stempelt Kommen bzw. Gehen. Bei gesperrtem Gerät wird erst
 * entsperrt. Ist direktes Stempeln nicht möglich (Einrichtung offen, vergessene Buchung), öffnet
 * die Kachel die App. Langes Drücken öffnet ebenfalls die App (QS_TILE_PREFERENCES).
 */
@AndroidEntryPoint
class StempelKachel : TileService() {
    @Inject lateinit var aktionen: SchnellAktionen
    /** Stempeln läuft im App-Scope, damit es nicht abbricht, wenn das System die Kachel entbindet. */
    @Inject @AppScope lateinit var appScope: CoroutineScope
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { zeigen(aktionen.status()) }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { ausfuehren() } else ausfuehren()
    }

    private fun ausfuehren() {
        scope.launch {
            if (!aktionen.status().stempelnMoeglich) {
                appOeffnen()
                return@launch
            }
            appScope.launch { aktionen.kommenOderGehen() }.join()
            zeigen(aktionen.status())
        }
    }

    private fun zeigen(s: SchnellStatus) {
        val tile = qsTile ?: return
        val a = KachelTexte.anzeige(this, s)
        tile.state = if (a.aktiv) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = a.titel
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = a.untertitel
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tile.stateDescription = a.untertitel
        tile.contentDescription = "${a.titel}, ${a.untertitel}. ${a.hinweis}"
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun appOeffnen() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(oeffnenPendingIntent(this, intent))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /**
         * Eigener Request-Code: PendingIntents gelten ohne Blick auf die Extras als gleich; mit dem Code
         * der Erinnerung bekäme die Kachel deren Intent (Sprung zur Korrektur).
         */
        const val ANFRAGE_OEFFNEN = 100

        internal fun oeffnenPendingIntent(context: Context, intent: Intent): PendingIntent =
            PendingIntent.getActivity(context, ANFRAGE_OEFFNEN, intent, PendingIntent.FLAG_IMMUTABLE)
    }
}
