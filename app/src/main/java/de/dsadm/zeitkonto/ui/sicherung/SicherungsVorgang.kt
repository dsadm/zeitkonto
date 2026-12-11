package de.dsadm.zeitkonto.ui.sicherung

import de.dsadm.zeitkonto.data.backup.FehlerInfo
import de.dsadm.zeitkonto.di.AppScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Führt Vorgänge der Sicherungsseite (Sichern, Wiederherstellen, Import) im App-Scope aus.
 *
 * Im `viewModelScope` brach „Zurück“ einen bestätigten Vorgang still ab – bei einer Wiederherstellung
 * womöglich zwischen Datenbank und Einstellungen. Hier läuft er zu Ende, und das Ergebnis steht bereit,
 * wenn die Seite wieder geöffnet wird.
 */
@Singleton
class SicherungsVorgang @Inject constructor(@param:AppScope private val scope: CoroutineScope) {

    data class Stand(val laeuft: Boolean = false, val meldung: SicherungMeldung? = null)

    private val stand = MutableStateFlow(Stand())
    val zustand: StateFlow<Stand> = stand.asStateFlow()

    /** Startet [block], sofern nicht schon ein Vorgang läuft. @return false, wenn einer läuft. */
    fun starten(block: suspend () -> SicherungMeldung?): Boolean {
        var gestartet = false
        stand.update { s ->
            gestartet = !s.laeuft
            if (s.laeuft) s else Stand(laeuft = true)
        }
        if (!gestartet) return false
        scope.launch {
            val meldung = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SicherungMeldung.Fehler(FehlerInfo.aus(e))
            }
            stand.value = Stand(laeuft = false, meldung = meldung)
        }
        return true
    }

    fun meldungGelesen() = stand.update { it.copy(meldung = null) }
}
