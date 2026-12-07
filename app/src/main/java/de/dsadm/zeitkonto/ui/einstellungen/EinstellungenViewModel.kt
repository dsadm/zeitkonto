package de.dsadm.zeitkonto.ui.einstellungen

import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import androidx.lifecycle.SavedStateHandle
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import de.dsadm.zeitkonto.ui.common.Entwurf
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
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
    /** Etwas wurde geändert: Schließen fragt erst nach. */
    val geaendert: Boolean = false,
)

/** Eingaben des Formulars „Neues Arbeitszeitmodell“ für den SavedStateHandle. */
@Serializable
internal data class ModellFormularEntwurf(
    val gueltigAb: String,
    val wochenstundenText: String,
    val arbeitstage: List<String>,
    val individuell: Boolean,
    val tagesstundenText: Map<String, String>,
    val geaendert: Boolean = false,
) {
    fun formular() = ModellFormular(
        gueltigAb = LocalDate.parse(gueltigAb),
        eingabe = ModellEingabe(
            wochenstundenText = wochenstundenText,
            arbeitstage = arbeitstage.map(DayOfWeek::valueOf).toSet(),
            individuell = individuell,
            tagesstundenText = tagesstundenText.mapKeys { DayOfWeek.valueOf(it.key) },
        ),
        geaendert = geaendert,
    )

    companion object {
        fun aus(f: ModellFormular) = ModellFormularEntwurf(
            gueltigAb = f.gueltigAb.toString(),
            wochenstundenText = f.eingabe.wochenstundenText,
            arbeitstage = f.eingabe.arbeitstage.map { it.name },
            individuell = f.eingabe.individuell,
            tagesstundenText = f.eingabe.tagesstundenText.mapKeys { it.key.name },
            geaendert = f.geaendert,
        )
    }
}

data class EinstellungenUiState(
    val laden: Boolean = true,
    val einstellungen: Einstellungen? = null,
    val app: AppEinstellungen = AppEinstellungen(),
    val modelle: List<ModellZeile> = emptyList(),
    val jahr: Int = 0,
    /** Berechnete Werte des gewählten Jahres (Anzeige „berechnet: …“). */
    val urlaub: UrlaubsKonto? = null,
    val modellFormular: ModellFormular? = null,
    /** Stand der Sicherung für die Zusammenfassung in der Liste. */
    val sicherung: SicherungKonfig = SicherungKonfig(),
)

@HiltViewModel
class EinstellungenViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    kontoRepository: KontoRepository,
    private val konfiguration: KonfigurationRepository,
    private val prefs: AppPreferences,
    sicherungPrefs: SicherungPreferences,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) : ViewModel(), EinstellungenAktionen {

    private val jahr = MutableStateFlow(zeit.heute().year)
    // Übersteht das Beenden des Prozesses
    private val modellFormular = Entwurf(
        savedStateHandle, MODELL_FORMULAR, ModellFormularEntwurf.serializer(), ModellFormularEntwurf::aus, ModellFormularEntwurf::formular,
    )

    val uiState: StateFlow<EinstellungenUiState> = combine(
        kontoRepository.konto.filterNotNull(),
        prefs.einstellungen,
        jahr,
        modellFormular.fluss,
        sicherungPrefs.konfig,
    ) { konto, app, j, formular, sicherung ->
        val heute = zeit.heute()
        val daten = konto.daten
        val aktuell = konto.sollRechner.modellAm(heute)
        EinstellungenUiState(
            laden = false,
            einstellungen = daten.einstellungen,
            app = app,
            modelle = daten.modelle.sortedByDescending { it.gueltigAb }.map { ModellZeile(it, it.id == aktuell?.id) },
            jahr = j,
            urlaub = konto.urlaub(j, heute),
            modellFormular = formular,
            sicherung = sicherung,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EinstellungenUiState())

    /** Das Repository wendet die Änderung auf den zuletzt gespeicherten Stand an (keine verlorenen Updates). */
    private fun aendere(aenderung: (Einstellungen) -> Einstellungen) {
        viewModelScope.launch { konfiguration.aendereEinstellungen(aenderung) }
    }

    /** Führt [anwenden] mit dem geparsten Wert aus; `false` bei ungültiger Eingabe. */
    private fun <T> mitWert(parse: () -> T, anwenden: (T) -> Unit): Boolean {
        val wert = runCatching(parse).getOrElse { return false }
        anwenden(wert)
        return true
    }

    // Feiertage
    override fun setzeBundesland(b: Bundesland) = aendere { it.copy(bundesland = b) }
    override fun setzeRegional(r: RegionaleFeiertage) = aendere { it.copy(regionaleFeiertage = r) }
    override fun setzeSondertagregel(r: Sondertagregel) = aendere { it.copy(sondertagregel = r) }

    // Arbeitszeit und Pausen
    override fun setzePausenautomatik(an: Boolean) = aendere { it.copy(pausenRegel = it.pausenRegel.copy(aktiv = an)) }

    override fun setzePausenstufen(ab1: String, pause1: String, ab2: String, pause2: String): Boolean = mitWert({
        val s1 = PausenStufe(parseStundenPflicht(ab1), parseMinuten(pause1))
        val s2 = PausenStufe(parseStundenPflicht(ab2), parseMinuten(pause2))
        require(s2.abMehrAls > s1.abMehrAls && s2.mindestpause >= s1.mindestpause)
        listOf(s1, s2)
    }) { stufen -> aendere { it.copy(pausenRegel = it.pausenRegel.copy(stufen = stufen)) } }

    override fun setzeMaxArbeitszeit(text: String): Boolean =
        mitWert({ parseStundenPflicht(text) }) { d -> aendere { it.copy(maxTagesarbeitszeit = d) } }

    // Zeitkonto
    override fun setzeStartsaldo(text: String): Boolean =
        mitWert({ Formatierung.parseSaldo(text) }) { d -> aendere { it.copy(startsaldo = d) } }

    /** Leer = keine Obergrenze. */
    override fun setzeObergrenze(text: String): Boolean = mitWert({
        if (text.isBlank()) null else Formatierung.parseStunden(text, Duration.ofHours(10_000))!!.also { require(it > Duration.ZERO) }
    }) { d -> aendere { it.copy(saldoObergrenze = d) } }

    /** Neuer Stichtag; ein später beginnendes ältestes Modell zieht das Repository mit vor. */
    override fun setzeStichtag(datum: LocalDate) {
        viewModelScope.launch { konfiguration.setzeStichtag(datum) }
    }

    // Urlaub
    override fun setzeUrlaubsanspruch(text: String): Boolean =
        mitWert({ Formatierung.parseTage(text) }) { t -> aendere { it.copy(urlaubsanspruchJahr = t) } }

    override fun setzeEintritt(datum: LocalDate?) = aendere { it.copy(eintrittsdatum = datum) }
    override fun setzeVerfall(datum: LocalDate) = aendere { it.copy(verfallResturlaub = MonthDay.from(datum)) }

    override fun setzeVorlauf(text: String): Boolean =
        mitWert({ text.trim().toInt().also { require(it in 0..365) } }) { t -> aendere { it.copy(verfallHinweisVorlaufTage = t) } }

    // Erinnerung
    override fun setzeErinnerungAktiv(an: Boolean) {
        viewModelScope.launch { prefs.setzeErinnerung(uiState.value.app.erinnerungUhrzeit, an) }
    }

    override fun setzeEintragErinnerungAktiv(an: Boolean) {
        viewModelScope.launch { prefs.setzeEintragErinnerung(an) }
    }

    override fun setzeAppSperre(an: Boolean) {
        viewModelScope.launch { prefs.setzeAppSperre(an) }
    }

    override fun setzeErinnerungUhrzeit(uhrzeit: LocalTime) {
        viewModelScope.launch { prefs.setzeErinnerung(uhrzeit, uiState.value.app.erinnerungAktiv) }
    }

    // Arbeitszeitmodelle
    override fun neuesModell() {
        val aktuell = uiState.value.modelle.firstOrNull { it.aktuell }?.modell ?: uiState.value.modelle.firstOrNull()?.modell
        modellFormular.wert = ModellFormular(
            gueltigAb = zeit.heute().plusDays(1),
            eingabe = aktuell?.let(ModellEingabe::aus) ?: ModellEingabe(),
        )
    }

    override fun modellFormularAendern(aenderung: (ModellFormular) -> ModellFormular) {
        modellFormular.aendern { f -> f?.let(aenderung)?.copy(fehler = false, datumBelegt = false, geaendert = true) }
    }

    override fun modellFormularSchliessen() {
        modellFormular.wert = null
    }

    override fun modellSpeichern() {
        val f = modellFormular.wert ?: return
        val stunden = f.eingabe.stundenJeTag()
        if (stunden == null) {
            modellFormular.aendern { it?.copy(fehler = true) }
            return
        }
        viewModelScope.launch {
            if (konfiguration.modellHinzufuegen(Arbeitszeitmodell(ids.neu(), f.gueltigAb, stunden))) {
                modellFormular.wert = null
            } else {
                modellFormular.aendern { it?.copy(datumBelegt = true) }
            }
        }
    }

    /** Das letzte verbleibende Modell lässt das Repository stehen. */
    override fun modellLoeschen(id: String) {
        viewModelScope.launch { konfiguration.loescheModell(id) }
    }

    private fun parseStundenPflicht(text: String): Duration =
        Formatierung.parseStunden(text)!!.also { require(it > Duration.ZERO) }

    private fun parseMinuten(text: String): Duration =
        Duration.ofMinutes(text.trim().toLong().also { require(it in 0..240) })

    private companion object {
        const val MODELL_FORMULAR = "modell_formular"
    }
}
