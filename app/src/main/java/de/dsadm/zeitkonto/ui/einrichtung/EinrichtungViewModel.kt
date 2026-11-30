package de.dsadm.zeitkonto.ui.einrichtung

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.rechner.UrlaubsRechner
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.ModellEingabe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import javax.inject.Inject

enum class EinrichtungSchritt { WILLKOMMEN, ARBEITSZEIT, BUNDESLAND, URLAUB, ZEITKONTO, ZUSAMMENFASSUNG }

enum class EinrichtungFehler {
    WOCHENSTUNDEN, KEINE_ARBEITSTAGE, TAGESSTUNDEN, URLAUBSANSPRUCH, BEREITS_GENOMMEN, UEBERTRAG, EINTRITTSDATUM, STARTSALDO
}

data class EinrichtungFormular(
    val modell: ModellEingabe = ModellEingabe(),
    val bundesland: Bundesland = Bundesland.BADEN_WUERTTEMBERG,
    val regional: RegionaleFeiertage = RegionaleFeiertage(),
    val urlaubsanspruchText: String = "30",
    val eintrittImJahr: Boolean = false,
    val eintrittsdatum: LocalDate? = null,
    val bereitsGenommenText: String = "0",
    val uebertragText: String = "0",
    val stichtag: LocalDate = LocalDate.MIN,
    val startsaldoText: String = "0:00",
)

/** Abgeleitete Werte zur Anzeige (Tagessoll, anteiliger Anspruch). */
data class EinrichtungVorschau(
    val stundenJeTag: Map<DayOfWeek, Duration>,
    val wochenstunden: Duration,
    /** Anspruch im Einstiegsjahr (bei Eintritt im Jahr anteilig). */
    val anspruchEinstiegsjahr: Double?,
)

data class EinrichtungUiState(
    val laden: Boolean = true,
    val schritt: EinrichtungSchritt = EinrichtungSchritt.WILLKOMMEN,
    val formular: EinrichtungFormular = EinrichtungFormular(),
    val fehler: Set<EinrichtungFehler> = emptySet(),
    val vorschau: EinrichtungVorschau? = null,
    val speichert: Boolean = false,
    val fertig: Boolean = false,
    /** Aus der Zusammenfassung zum Ändern geöffnet: „Weiter“ führt direkt zurück zur Übersicht. */
    val ausZusammenfassung: Boolean = false,
) {
    val ersterSchritt: Boolean get() = schritt == EinrichtungSchritt.WILLKOMMEN
    val letzterSchritt: Boolean get() = schritt == EinrichtungSchritt.ZUSAMMENFASSUNG
    val fortschritt: Float get() = (schritt.ordinal + 1f) / EinrichtungSchritt.entries.size
}

@HiltViewModel
class EinrichtungViewModel @Inject constructor(
    private val konfiguration: KonfigurationRepository,
    private val prefs: AppPreferences,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) : ViewModel() {

    private val zustand = MutableStateFlow(EinrichtungUiState())
    val uiState: StateFlow<EinrichtungUiState> = zustand.asStateFlow()

    /** Bereits vorhandene Einstellungen (z. B. aus einer früheren Version) als Basis. */
    private var basis: Einstellungen? = null

    init {
        viewModelScope.launch {
            val vorhanden = konfiguration.einstellungen.first()
            val modell = konfiguration.modelle.first().lastOrNull()
            val jk = vorhanden?.let { e -> konfiguration.jahreskonfigs.first().firstOrNull { it.jahr == e.stichtag.year } }
            basis = vorhanden
            var f = EinrichtungFormular(stichtag = vorhanden?.stichtag ?: zeit.heute())
            if (vorhanden != null) {
                f = f.copy(
                    bundesland = vorhanden.bundesland,
                    regional = vorhanden.regionaleFeiertage,
                    urlaubsanspruchText = Formatierung.tageEingabe(vorhanden.urlaubsanspruchJahr),
                    eintrittImJahr = vorhanden.eintrittsdatum != null,
                    eintrittsdatum = vorhanden.eintrittsdatum,
                    startsaldoText = Formatierung.dauerEingabe(vorhanden.startsaldo),
                )
            }
            if (modell != null) f = f.copy(modell = ModellEingabe.aus(modell))
            if (jk != null) {
                f = f.copy(
                    bereitsGenommenText = Formatierung.tageEingabe(jk.bereitsGenommen),
                    uebertragText = Formatierung.tageEingabe(jk.uebertragVorjahr ?: 0.0),
                )
            }
            zustand.value = EinrichtungUiState(laden = false, formular = f, vorschau = vorschau(f))
        }
    }

    fun aendern(aenderung: (EinrichtungFormular) -> EinrichtungFormular) {
        zustand.update { s ->
            val f = aenderung(s.formular)
            // Fehler nach Korrektur neu bewerten, damit Hinweise verschwinden
            s.copy(formular = f, vorschau = vorschau(f), fehler = if (s.fehler.isEmpty()) emptySet() else pruefe(s.schritt, f))
        }
    }

    /** Wechsel auf individuelle Tagesstunden übernimmt die aktuelle gleichmäßige Verteilung. */
    fun individuellUmschalten(an: Boolean) = aendern { it.copy(modell = it.modell.mitIndividuell(an)) }

    fun arbeitstagUmschalten(tag: DayOfWeek) = aendern { it.copy(modell = it.modell.mitArbeitstag(tag)) }

    fun weiter() {
        val s = zustand.value
        val fehler = pruefe(s.schritt, s.formular)
        if (fehler.isNotEmpty()) {
            zustand.update { it.copy(fehler = fehler) }
            return
        }
        if (s.letzterSchritt) return
        val naechster = if (s.ausZusammenfassung) EinrichtungSchritt.ZUSAMMENFASSUNG else EinrichtungSchritt.entries[s.schritt.ordinal + 1]
        zustand.update { it.copy(schritt = naechster, fehler = emptySet(), ausZusammenfassung = false) }
    }

    /** Springt aus der Zusammenfassung zu einem Schritt; „Weiter“ führt danach direkt zurück. */
    fun zuSchritt(schritt: EinrichtungSchritt) {
        zustand.update { it.copy(schritt = schritt, fehler = emptySet(), ausZusammenfassung = schritt != EinrichtungSchritt.ZUSAMMENFASSUNG) }
    }

    fun zurueck() {
        val s = zustand.value
        if (!s.ersterSchritt) zustand.update { it.copy(schritt = EinrichtungSchritt.entries[s.schritt.ordinal - 1], fehler = emptySet()) }
    }

    fun abschliessen() {
        val s = zustand.value
        val alleFehler = EinrichtungSchritt.entries.flatMap { pruefe(it, s.formular) }.toSet()
        if (alleFehler.isNotEmpty() || s.speichert) {
            zustand.update { it.copy(fehler = alleFehler) }
            return
        }
        zustand.update { it.copy(speichert = true) }
        viewModelScope.launch {
            val f = s.formular
            val einstellungen = (basis ?: Einstellungen(stichtag = f.stichtag)).copy(
                bundesland = f.bundesland,
                regionaleFeiertage = f.regional,
                stichtag = f.stichtag,
                startsaldo = Formatierung.parseSaldo(f.startsaldoText),
                urlaubsanspruchJahr = Formatierung.parseTage(f.urlaubsanspruchText),
                eintrittsdatum = if (f.eintrittImJahr) f.eintrittsdatum else null,
            )
            val modell = Arbeitszeitmodell(ids.neu(), f.stichtag, f.modell.stundenJeTag()!!)
            val jahreskonfig = Jahreskonfig(
                jahr = f.stichtag.year,
                urlaubsanspruch = null,
                uebertragVorjahr = Formatierung.parseTage(f.uebertragText),
                bereitsGenommen = Formatierung.parseTage(f.bereitsGenommenText),
            )
            konfiguration.einrichtungAbschliessen(einstellungen, modell, jahreskonfig)
            prefs.setzeEinrichtungAbgeschlossen()
            zustand.update { it.copy(speichert = false, fertig = true) }
        }
    }

    private fun pruefe(schritt: EinrichtungSchritt, f: EinrichtungFormular): Set<EinrichtungFehler> = buildSet {
        when (schritt) {
            EinrichtungSchritt.ARBEITSZEIT -> {
                if (f.modell.arbeitstage.isEmpty()) add(EinrichtungFehler.KEINE_ARBEITSTAGE)
                else if (f.modell.stundenJeTag() == null) {
                    add(if (f.modell.individuell) EinrichtungFehler.TAGESSTUNDEN else EinrichtungFehler.WOCHENSTUNDEN)
                }
            }
            EinrichtungSchritt.URLAUB -> {
                if (!gueltigeTage(f.urlaubsanspruchText)) add(EinrichtungFehler.URLAUBSANSPRUCH)
                if (!gueltigeTage(f.bereitsGenommenText)) add(EinrichtungFehler.BEREITS_GENOMMEN)
                if (!gueltigeTage(f.uebertragText)) add(EinrichtungFehler.UEBERTRAG)
                if (f.eintrittImJahr && (f.eintrittsdatum == null || f.eintrittsdatum.year != f.stichtag.year)) {
                    add(EinrichtungFehler.EINTRITTSDATUM)
                }
            }
            EinrichtungSchritt.ZEITKONTO -> {
                if (runCatching { Formatierung.parseSaldo(f.startsaldoText) }.isFailure) add(EinrichtungFehler.STARTSALDO)
            }
            else -> Unit
        }
    }

    private fun gueltigeTage(text: String) = runCatching { Formatierung.parseTage(text) }.isSuccess

    private fun vorschau(f: EinrichtungFormular): EinrichtungVorschau {
        val tage = f.modell.stundenJeTag().orEmpty()
        val anspruch = runCatching { Formatierung.parseTage(f.urlaubsanspruchText) }.getOrNull()
        val eintritt = f.eintrittsdatum
        val anteilig = if (anspruch != null && f.eintrittImJahr && eintritt != null) UrlaubsRechner.anteilig(anspruch, eintritt) else anspruch
        return EinrichtungVorschau(tage, tage.values.fold(Duration.ZERO) { a, d -> a + d }, anteilig)
    }
}
