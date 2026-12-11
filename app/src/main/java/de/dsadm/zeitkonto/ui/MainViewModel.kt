package de.dsadm.zeitkonto.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.ZoneId
import javax.inject.Inject

enum class AppZustand { LADEN, EINRICHTUNG, BEREIT, LESEFEHLER }

/** Dialog „Ausstempeln vergessen?“ für eine offene Arbeitsbuchung. */
data class VergessenDialog(
    val buchungId: String,
    val datum: LocalDate,
    val beginn: LocalTime,
    val vorschlag: LocalTime,
    val zone: ZoneId,
    val fehler: Boolean = false,
) {
    /**
     * Das Ende zu [uhrzeit] (liegt sie vor dem Beginn: am Folgetag); `null`, wenn es in der Zukunft
     * oder in der Minute des Beginns läge.
     */
    fun ende(uhrzeit: LocalTime, jetzt: Instant): Instant? {
        // Gestempelt wird sekundengenau, die Auswahl liefert volle Minuten → auf Minuten vergleichen
        val beginnMinute = beginn.truncatedTo(ChronoUnit.MINUTES)
        val tag = if (uhrzeit.isAfter(beginnMinute)) datum else datum.plusDays(1)
        val ende = tag.atTime(uhrzeit).atZone(zone).toInstant()
        return ende.takeUnless { it.isAfter(jetzt) || uhrzeit.truncatedTo(ChronoUnit.MINUTES) == beginnMinute }
    }

    companion object {
        /** Abfrage zur vergessenen Arbeitsbuchung [offen], mit dem Vorschlag aus dem [konto]. */
        fun zu(offen: Zeitbuchung, konto: Zeitkonto, jetzt: Instant) = VergessenDialog(
            buchungId = offen.id,
            datum = offen.datum,
            beginn = offen.beginnZoned.toLocalTime(),
            vorschlag = minOf(konto.vorgeschlagenesEnde(offen), jetzt).atZone(offen.zeitzone).toLocalTime(),
            zone = offen.zeitzone,
        )
    }
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    konfiguration: KonfigurationRepository,
    kontoRepository: KontoRepository,
    private val buchungen: ZeitbuchungRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {

    /** Eingerichtet ist die App, sobald Einstellungen gespeichert sind (Einrichtung oder Wiederherstellung). */
    val zustand: StateFlow<AppZustand> = combine(
        konfiguration.einstellungen
            .map { e -> if (e != null) AppZustand.BEREIT else AppZustand.EINRICHTUNG }
            .catch { emit(AppZustand.LESEFEHLER) },
        kontoRepository.lesefehler,
    ) { z, fehler -> if (fehler) AppZustand.LESEFEHLER else z }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppZustand.LADEN)

    // Beide überstehen das Beenden des Prozesses: sonst käme nach „Später“ die Abfrage wieder
    /** Über die Benachrichtigung geöffnet: auch heutige offene Buchungen anbieten. */
    private val korrekturAngefordert = handle.getStateFlow(KORREKTUR, false)
    /** In dieser Sitzung mit „Später“ verworfene Buchungen. */
    private val verworfen = handle.getStateFlow(VERWORFEN, arrayListOf<String>())
    private val fehler = MutableStateFlow(false)

    val vergessen: StateFlow<VergessenDialog?> = combine(
        kontoRepository.konto.filterNotNull(), korrekturAngefordert, verworfen, fehler,
    ) { konto, angefordert, weg, f -> kandidat(konto, angefordert, weg)?.copy(fehler = f) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun kandidat(konto: Zeitkonto, angefordert: Boolean, weg: List<String>): VergessenDialog? {
        val jetzt = zeit.jetzt()
        // Eine laufende Schicht (auch über Mitternacht) ist nicht vergessen – außer über die Benachrichtigung geöffnet
        val vergessen = konto.vergesseneBuchungen(jetzt).map { it.id }.toSet()
        val offen = konto.daten.buchungen
            .filter { it.offen && it.typ == BuchungsTyp.ARBEIT && it.id !in weg && (angefordert || it.id in vergessen) }
            .minByOrNull { it.beginn } ?: return null
        return VergessenDialog.zu(offen, konto, jetzt)
    }

    fun korrekturAnfordern() {
        handle[KORREKTUR] = true
    }

    fun vergessenSpaeter() {
        val d = vergessen.value ?: return
        handle[VERWORFEN] = ArrayList(verworfen.value + d.buchungId)
        fehler.value = false
    }

    /**
     * Beendet die vergessene Buchung um [uhrzeit] (liegt sie vor dem Beginn: am Folgetag).
     * Ein Ende in der Zukunft ist nicht erlaubt.
     */
    fun vergessenBeenden(uhrzeit: LocalTime) {
        val d = vergessen.value ?: return
        val ende = d.ende(uhrzeit, zeit.jetzt())
        if (ende == null) {
            fehler.value = true
            return
        }
        fehler.value = false
        viewModelScope.launch { buchungen.beenden(d.buchungId, ende) }
    }

    private companion object {
        const val KORREKTUR = "korrektur_angefordert"
        const val VERWORFEN = "verworfen"
    }
}
