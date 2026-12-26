package de.dsadm.zeitkonto.ui.einrichtung

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import javax.inject.Inject

enum class EinrichtungSchritt { WILLKOMMEN, ARBEITSZEIT, BUNDESLAND, URLAUB, ZEITKONTO, ZUSAMMENFASSUNG }

/** [schritt]: wo sich der Fehler beheben lässt. */
enum class EinrichtungFehler(val schritt: EinrichtungSchritt) {
    WOCHENSTUNDEN(EinrichtungSchritt.ARBEITSZEIT),
    KEINE_ARBEITSTAGE(EinrichtungSchritt.ARBEITSZEIT),
    TAGESSTUNDEN(EinrichtungSchritt.ARBEITSZEIT),
    URLAUBSANSPRUCH(EinrichtungSchritt.URLAUB),
    BEREITS_GENOMMEN(EinrichtungSchritt.URLAUB),
    UEBERTRAG(EinrichtungSchritt.URLAUB),
    EINTRITTSDATUM(EinrichtungSchritt.URLAUB),
    STARTSALDO(EinrichtungSchritt.ZEITKONTO),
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

/**
 * Schritt und Eingaben des Assistenten für den SavedStateHandle: überleben so das Beenden des Prozesses
 * (z. B. während man in der Lohnabrechnung nachschaut). Nur einfache Typen, als JSON gespeichert.
 */
@Serializable
internal data class EinrichtungEntwurf(
    val schritt: String,
    val ausZusammenfassung: Boolean,
    val wochenstundenText: String,
    val arbeitstage: List<String>,
    val individuell: Boolean,
    val tagesstundenText: Map<String, String>,
    val bundesland: String,
    val mariaeHimmelfahrtBayern: Boolean,
    val augsburgerFriedensfest: Boolean,
    val fronleichnamSachsenThueringen: Boolean,
    val urlaubsanspruchText: String,
    val eintrittImJahr: Boolean,
    val eintrittsdatum: String?,
    val bereitsGenommenText: String,
    val uebertragText: String,
    val stichtag: String,
    val startsaldoText: String,
) {
    fun formular() = EinrichtungFormular(
        modell = ModellEingabe(
            wochenstundenText = wochenstundenText,
            arbeitstage = arbeitstage.map(DayOfWeek::valueOf).toSet(),
            individuell = individuell,
            tagesstundenText = tagesstundenText.mapKeys { DayOfWeek.valueOf(it.key) },
        ),
        bundesland = Bundesland.valueOf(bundesland),
        regional = RegionaleFeiertage(mariaeHimmelfahrtBayern, augsburgerFriedensfest, fronleichnamSachsenThueringen),
        urlaubsanspruchText = urlaubsanspruchText,
        eintrittImJahr = eintrittImJahr,
        eintrittsdatum = eintrittsdatum?.let(LocalDate::parse),
        bereitsGenommenText = bereitsGenommenText,
        uebertragText = uebertragText,
        stichtag = LocalDate.parse(stichtag),
        startsaldoText = startsaldoText,
    )

    companion object {
        fun aus(s: EinrichtungUiState): EinrichtungEntwurf {
            val f = s.formular
            return EinrichtungEntwurf(
                schritt = s.schritt.name,
                ausZusammenfassung = s.ausZusammenfassung,
                wochenstundenText = f.modell.wochenstundenText,
                arbeitstage = f.modell.arbeitstage.map { it.name },
                individuell = f.modell.individuell,
                tagesstundenText = f.modell.tagesstundenText.mapKeys { it.key.name },
                bundesland = f.bundesland.name,
                mariaeHimmelfahrtBayern = f.regional.mariaeHimmelfahrtBayern,
                augsburgerFriedensfest = f.regional.augsburgerFriedensfest,
                fronleichnamSachsenThueringen = f.regional.fronleichnamSachsenThueringen,
                urlaubsanspruchText = f.urlaubsanspruchText,
                eintrittImJahr = f.eintrittImJahr,
                eintrittsdatum = f.eintrittsdatum?.toString(),
                bereitsGenommenText = f.bereitsGenommenText,
                uebertragText = f.uebertragText,
                stichtag = f.stichtag.toString(),
                startsaldoText = f.startsaldoText,
            )
        }
    }
}

@HiltViewModel
class EinrichtungViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val konfiguration: KonfigurationRepository,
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
            // Nach einem Prozessende: Schritt und Eingaben von vorher statt der Ausgangswerte
            val entwurf = savedStateHandle.get<String>(ENTWURF)
                ?.let { runCatching { Json.decodeFromString<EinrichtungEntwurf>(it) }.getOrNull() }
            zustand.value = if (entwurf != null) {
                val ef = runCatching { entwurf.formular() }.getOrNull() ?: f
                EinrichtungUiState(
                    laden = false,
                    schritt = runCatching { EinrichtungSchritt.valueOf(entwurf.schritt) }.getOrDefault(EinrichtungSchritt.WILLKOMMEN),
                    formular = ef,
                    vorschau = vorschau(ef),
                    fehler = if (entwurf.schritt == EinrichtungSchritt.ZUSAMMENFASSUNG.name) pruefeAlle(ef) else emptySet(),
                    ausZusammenfassung = entwurf.ausZusammenfassung,
                )
            } else {
                EinrichtungUiState(laden = false, formular = f, vorschau = vorschau(f))
            }
            // Ab jetzt jede Änderung von Schritt und Eingaben sichern
            zustand.collect { st ->
                if (!st.laden && !st.fertig) savedStateHandle[ENTWURF] = Json.encodeToString(EinrichtungEntwurf.aus(st))
            }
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
        // Die Zusammenfassung markiert gleich, was nicht (mehr) passt – etwa nach einem späteren Stichtag
        val offen = if (naechster == EinrichtungSchritt.ZUSAMMENFASSUNG) pruefeAlle(s.formular) else emptySet()
        zustand.update { it.copy(schritt = naechster, fehler = offen, ausZusammenfassung = false) }
    }

    /** Springt aus der Zusammenfassung zu einem Schritt; „Weiter“ führt danach direkt zurück. */
    fun zuSchritt(schritt: EinrichtungSchritt) {
        zustand.update {
            // Markierte Fehler des Ziels bleiben sichtbar
            val fehler = it.fehler intersect pruefe(schritt, it.formular)
            it.copy(schritt = schritt, fehler = fehler, ausZusammenfassung = schritt != EinrichtungSchritt.ZUSAMMENFASSUNG)
        }
    }

    fun zurueck() {
        val s = zustand.value
        if (!s.ersterSchritt) zustand.update { it.copy(schritt = EinrichtungSchritt.entries[s.schritt.ordinal - 1], fehler = emptySet()) }
    }

    fun abschliessen() {
        val s = zustand.value
        // Vor dem Laden stünden im Formular nur Standardwerte – die dürfen nicht gespeichert werden
        if (s.laden) return
        val alleFehler = pruefeAlle(s.formular)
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
                uebertragVorjahr = Formatierung.parseTage(f.uebertragText, negativErlaubt = true),
                bereitsGenommen = Formatierung.parseTage(f.bereitsGenommenText),
            )
            konfiguration.einrichtungAbschliessen(einstellungen, modell, jahreskonfig)
            zustand.update { it.copy(speichert = false, fertig = true) }
        }
    }

    private fun pruefeAlle(f: EinrichtungFormular): Set<EinrichtungFehler> =
        EinrichtungSchritt.entries.flatMap { pruefe(it, f) }.toSet()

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
                if (!gueltigeTage(f.uebertragText, negativErlaubt = true)) add(EinrichtungFehler.UEBERTRAG)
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

    private companion object {
        const val ENTWURF = "einrichtung_entwurf"
    }

    private fun gueltigeTage(text: String, negativErlaubt: Boolean = false) =
        runCatching { Formatierung.parseTage(text, negativErlaubt = negativErlaubt) }.isSuccess

    private fun vorschau(f: EinrichtungFormular): EinrichtungVorschau {
        val tage = f.modell.stundenJeTag().orEmpty()
        val anspruch = runCatching { Formatierung.parseTage(f.urlaubsanspruchText) }.getOrNull()
        val eintritt = f.eintrittsdatum
        val anteilig = if (anspruch != null && f.eintrittImJahr && eintritt != null) UrlaubsRechner.anteilig(anspruch, eintritt) else anspruch
        return EinrichtungVorschau(tage, tage.values.fold(Duration.ZERO) { a, d -> a + d }, anteilig)
    }
}
