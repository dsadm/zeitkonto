package de.dsadm.zeitkonto.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.rechner.Erinnerung
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

enum class AppZustand { LADEN, EINRICHTUNG, BEREIT }

/** Dialog „Ausstempeln vergessen?“ für eine offene Arbeitsbuchung. */
data class VergessenDialog(
    val buchungId: String,
    val datum: LocalDate,
    val beginn: LocalTime,
    val vorschlag: LocalTime,
    val zone: ZoneId,
    val fehler: Boolean = false,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    konfiguration: KonfigurationRepository,
    kontoRepository: KontoRepository,
    private val buchungen: ZeitbuchungRepository,
    prefs: AppPreferences,
    private val zeit: Zeitgeber,
) : ViewModel() {

    val zustand: StateFlow<AppZustand> = combine(prefs.einstellungen, konfiguration.einstellungen) { app, e ->
        if (app.einrichtungAbgeschlossen && e != null) AppZustand.BEREIT else AppZustand.EINRICHTUNG
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppZustand.LADEN)

    /** Über die Benachrichtigung geöffnet: auch heutige offene Buchungen anbieten. */
    private val korrekturAngefordert = MutableStateFlow(false)
    /** In dieser Sitzung mit „Später“ verworfene Buchungen. */
    private val verworfen = MutableStateFlow<Set<String>>(emptySet())
    private val fehler = MutableStateFlow(false)

    val vergessen: StateFlow<VergessenDialog?> = combine(
        kontoRepository.kontoDaten.filterNotNull(), korrekturAngefordert, verworfen, fehler,
    ) { daten, angefordert, weg, f -> kandidat(daten, angefordert, weg)?.copy(fehler = f) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun kandidat(daten: KontoDaten, angefordert: Boolean, weg: Set<String>): VergessenDialog? {
        val jetzt = zeit.jetzt()
        val heute = zeit.heute()
        val offen = daten.buchungen
            .filter { it.offen && it.typ == BuchungsTyp.ARBEIT && it.id !in weg && (angefordert || it.datum.isBefore(heute)) }
            .minByOrNull { it.beginn } ?: return null
        val tagesBuchungen = daten.buchungen.filter { it.datum == offen.datum }
        val soll = Zeitkonto(daten).tag(offen.datum).soll.soll
        val vorschlag = minOf(Erinnerung.vorgeschlagenesEnde(offen, tagesBuchungen, soll, daten.einstellungen.pausenRegel), jetzt)
        return VergessenDialog(
            buchungId = offen.id,
            datum = offen.datum,
            beginn = offen.beginnZoned.toLocalTime(),
            vorschlag = vorschlag.atZone(offen.zeitzone).toLocalTime(),
            zone = offen.zeitzone,
        )
    }

    fun korrekturAnfordern() {
        korrekturAngefordert.value = true
    }

    fun vergessenSpaeter() {
        val d = vergessen.value ?: return
        verworfen.update { it + d.buchungId }
        fehler.value = false
    }

    /**
     * Beendet die vergessene Buchung um [uhrzeit] (liegt sie vor dem Beginn: am Folgetag).
     * Ein Ende in der Zukunft ist nicht erlaubt.
     */
    fun vergessenBeenden(uhrzeit: LocalTime) {
        val d = vergessen.value ?: return
        val tag = if (uhrzeit.isAfter(d.beginn)) d.datum else d.datum.plusDays(1)
        val ende: Instant = tag.atTime(uhrzeit).atZone(d.zone).toInstant()
        if (ende.isAfter(zeit.jetzt()) || uhrzeit == d.beginn) {
            fehler.value = true
            return
        }
        fehler.value = false
        viewModelScope.launch { buchungen.beenden(d.buchungId, ende) }
    }
}
