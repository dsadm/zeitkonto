package de.dsadm.zeitkonto.ui.einstellungen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.prefs.AppEinstellungen
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.PausenStufe
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.ModellEingabe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import javax.inject.Inject

data class ModellZeile(
    val modell: Arbeitszeitmodell,
    /** Heute gültiges Modell. */
    val aktuell: Boolean,
)

/** Dialog „Neues Arbeitszeitmodell“. */
data class ModellFormular(
    val gueltigAb: LocalDate,
    val eingabe: ModellEingabe,
    val fehler: Boolean = false,
    val datumBelegt: Boolean = false,
)

data class EinstellungenUiState(
    val laden: Boolean = true,
    val einstellungen: Einstellungen? = null,
    val app: AppEinstellungen = AppEinstellungen(),
    val modelle: List<ModellZeile> = emptyList(),
    val jahr: Int = 0,
    val jahreskonfig: Jahreskonfig? = null,
    /** Berechnete Werte des gewählten Jahres (Anzeige „berechnet: …“). */
    val urlaub: UrlaubsKonto? = null,
    val modellFormular: ModellFormular? = null,
)

@HiltViewModel
class EinstellungenViewModel @Inject constructor(
    kontoRepository: KontoRepository,
    private val konfiguration: KonfigurationRepository,
    private val prefs: AppPreferences,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) : ViewModel() {

    private val jahr = MutableStateFlow(zeit.heute().year)
    private val modellFormular = MutableStateFlow<ModellFormular?>(null)

    val uiState: StateFlow<EinstellungenUiState> = combine(
        kontoRepository.kontoDaten.filterNotNull(),
        prefs.einstellungen,
        jahr,
        modellFormular,
    ) { daten, app, j, formular ->
        val heute = zeit.heute()
        val konto = Zeitkonto(daten)
        val aktuell = konto.sollRechner.modellAm(heute)
        EinstellungenUiState(
            laden = false,
            einstellungen = daten.einstellungen,
            app = app,
            modelle = daten.modelle.sortedByDescending { it.gueltigAb }.map { ModellZeile(it, it.id == aktuell?.id) },
            jahr = j,
            jahreskonfig = daten.jahreskonfigs.firstOrNull { it.jahr == j },
            urlaub = konto.urlaub(j, heute),
            modellFormular = formular,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EinstellungenUiState())

    /** Änderungen nacheinander auf dem zuletzt gespeicherten Stand anwenden (keine verlorenen Updates). */
    private val schreibSperre = Mutex()

    private fun aendere(aenderung: (Einstellungen) -> Einstellungen) {
        viewModelScope.launch {
            schreibSperre.withLock {
                val e = konfiguration.einstellungen.first() ?: return@withLock
                konfiguration.speichereEinstellungen(aenderung(e))
            }
        }
    }

    /** Führt [anwenden] mit dem geparsten Wert aus; `false` bei ungültiger Eingabe. */
    private fun <T> mitWert(parse: () -> T, anwenden: (T) -> Unit): Boolean {
        val wert = runCatching(parse).getOrElse { return false }
        anwenden(wert)
        return true
    }

    // Feiertage
    fun setzeBundesland(b: Bundesland) = aendere { it.copy(bundesland = b) }
    fun setzeRegional(r: RegionaleFeiertage) = aendere { it.copy(regionaleFeiertage = r) }
    fun setzeSondertagregel(r: Sondertagregel) = aendere { it.copy(sondertagregel = r) }

    // Arbeitszeit und Pausen
    fun setzePausenautomatik(an: Boolean) = aendere { it.copy(pausenRegel = it.pausenRegel.copy(aktiv = an)) }

    fun setzePausenstufen(ab1: String, pause1: String, ab2: String, pause2: String): Boolean = mitWert({
        val s1 = PausenStufe(parseStundenPflicht(ab1), parseMinuten(pause1))
        val s2 = PausenStufe(parseStundenPflicht(ab2), parseMinuten(pause2))
        require(s2.abMehrAls > s1.abMehrAls && s2.mindestpause >= s1.mindestpause)
        listOf(s1, s2)
    }) { stufen -> aendere { it.copy(pausenRegel = it.pausenRegel.copy(stufen = stufen)) } }

    fun setzeMaxArbeitszeit(text: String): Boolean =
        mitWert({ parseStundenPflicht(text) }) { d -> aendere { it.copy(maxTagesarbeitszeit = d) } }

    // Zeitkonto
    fun setzeStartsaldo(text: String): Boolean =
        mitWert({ Formatierung.parseSaldo(text) }) { d -> aendere { it.copy(startsaldo = d) } }

    /** Leer = keine Obergrenze. */
    fun setzeObergrenze(text: String): Boolean = mitWert({
        if (text.isBlank()) null else Formatierung.parseStunden(text, Duration.ofHours(10_000))!!.also { require(it > Duration.ZERO) }
    }) { d -> aendere { it.copy(saldoObergrenze = d) } }

    /**
     * Neuer Stichtag. Beginnt das älteste Arbeitszeitmodell später, wird es auf den Stichtag
     * vorgezogen, damit ab dem Stichtag ein Soll existiert.
     */
    fun setzeStichtag(datum: LocalDate) {
        aendere { it.copy(stichtag = datum) }
        val aeltestes = uiState.value.modelle.minByOrNull { it.modell.gueltigAb }?.modell ?: return
        if (aeltestes.gueltigAb.isAfter(datum)) {
            viewModelScope.launch { konfiguration.speichereModell(aeltestes.copy(gueltigAb = datum)) }
        }
    }

    // Urlaub
    fun setzeUrlaubsanspruch(text: String): Boolean =
        mitWert({ Formatierung.parseTage(text) }) { t -> aendere { it.copy(urlaubsanspruchJahr = t) } }

    fun setzeEintritt(datum: LocalDate?) = aendere { it.copy(eintrittsdatum = datum) }
    fun setzeVerfall(datum: LocalDate) = aendere { it.copy(verfallResturlaub = MonthDay.from(datum)) }

    fun setzeVorlauf(text: String): Boolean =
        mitWert({ text.trim().toInt().also { require(it in 0..365) } }) { t -> aendere { it.copy(verfallHinweisVorlaufTage = t) } }

    fun vorjahr() = jahr.update { it - 1 }
    fun folgejahr() = jahr.update { it + 1 }

    /** Leer = berechnen. */
    fun setzeJahresanspruch(text: String): Boolean =
        mitWert({ if (text.isBlank()) null else Formatierung.parseTage(text) }) { t -> aendereJahr { it.copy(urlaubsanspruch = t) } }

    /** Leer = aus dem Vorjahr berechnen. */
    fun setzeJahresuebertrag(text: String): Boolean =
        mitWert({ if (text.isBlank()) null else Formatierung.parseTage(text) }) { t -> aendereJahr { it.copy(uebertragVorjahr = t) } }

    fun setzeBereitsGenommen(text: String): Boolean =
        mitWert({ Formatierung.parseTage(text) }) { t -> aendereJahr { it.copy(bereitsGenommen = t) } }

    private fun aendereJahr(aenderung: (Jahreskonfig) -> Jahreskonfig) {
        val j = jahr.value
        viewModelScope.launch {
            schreibSperre.withLock {
                val basis = konfiguration.jahreskonfigs.first().firstOrNull { it.jahr == j } ?: Jahreskonfig(j)
                konfiguration.speichereJahreskonfig(aenderung(basis))
            }
        }
    }

    // Erinnerung
    fun setzeErinnerungAktiv(an: Boolean) {
        viewModelScope.launch { prefs.setzeErinnerung(uiState.value.app.erinnerungUhrzeit, an) }
    }

    fun setzeEintragErinnerungAktiv(an: Boolean) {
        viewModelScope.launch { prefs.setzeEintragErinnerung(an) }
    }

    fun setzeAppSperre(an: Boolean) {
        viewModelScope.launch { prefs.setzeAppSperre(an) }
    }

    fun setzeErinnerungUhrzeit(uhrzeit: LocalTime) {
        viewModelScope.launch { prefs.setzeErinnerung(uhrzeit, uiState.value.app.erinnerungAktiv) }
    }

    // Arbeitszeitmodelle
    fun neuesModell() {
        val aktuell = uiState.value.modelle.firstOrNull { it.aktuell }?.modell ?: uiState.value.modelle.firstOrNull()?.modell
        modellFormular.value = ModellFormular(
            gueltigAb = zeit.heute().plusDays(1),
            eingabe = aktuell?.let(ModellEingabe::aus) ?: ModellEingabe(),
        )
    }

    fun modellFormularAendern(aenderung: (ModellFormular) -> ModellFormular) {
        modellFormular.update { f -> f?.let(aenderung)?.copy(fehler = false, datumBelegt = false) }
    }

    fun modellFormularSchliessen() {
        modellFormular.value = null
    }

    fun modellSpeichern() {
        val f = modellFormular.value ?: return
        val stunden = f.eingabe.stundenJeTag()
        if (stunden == null) {
            modellFormular.update { it?.copy(fehler = true) }
            return
        }
        if (uiState.value.modelle.any { it.modell.gueltigAb == f.gueltigAb }) {
            modellFormular.update { it?.copy(datumBelegt = true) }
            return
        }
        viewModelScope.launch {
            konfiguration.speichereModell(Arbeitszeitmodell(ids.neu(), f.gueltigAb, stunden))
            modellFormular.value = null
        }
    }

    /** Das letzte verbleibende Modell kann nicht gelöscht werden. */
    fun modellLoeschen(id: String) {
        if (uiState.value.modelle.size <= 1) return
        viewModelScope.launch { konfiguration.loescheModell(id) }
    }

    private fun parseStundenPflicht(text: String): Duration =
        Formatierung.parseStunden(text)!!.also { require(it > Duration.ZERO) }

    private fun parseMinuten(text: String): Duration =
        Duration.ofMinutes(text.trim().toLong().also { require(it in 0..240) })
}
