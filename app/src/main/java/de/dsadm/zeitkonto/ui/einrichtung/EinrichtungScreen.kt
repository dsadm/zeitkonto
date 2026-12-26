package de.dsadm.zeitkonto.ui.einrichtung

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.fehlerAnsage
import de.dsadm.zeitkonto.ui.common.AuswahlDialog
import de.dsadm.zeitkonto.ui.common.DatumDialog
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.WochentagAuswahl
import de.dsadm.zeitkonto.ui.common.wochentagKurz
import de.dsadm.zeitkonto.ui.einstellungen.RegionaleFeiertageSchalter
import de.dsadm.zeitkonto.ui.einstellungen.regionaleFeiertageHinweis
import java.time.DayOfWeek
import de.dsadm.zeitkonto.ui.common.AppLogo
import de.dsadm.zeitkonto.ui.common.Flaeche

@Composable
fun EinrichtungRoute(onFertig: () -> Unit, viewModel: EinrichtungViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.fertig) { if (state.fertig) onFertig() }
    // Benachrichtigungen für die Erinnerung „Ausstempeln vergessen?“ beim Abschluss erfragen
    val berechtigung = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.abschliessen() }
    EinrichtungScreen(
        state = state,
        aktionen = EinrichtungAktionen(
            aendern = viewModel::aendern,
            individuell = viewModel::individuellUmschalten,
            arbeitstag = viewModel::arbeitstagUmschalten,
            weiter = viewModel::weiter,
            zurueck = viewModel::zurueck,
            zuSchritt = viewModel::zuSchritt,
            abschliessen = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    berechtigung.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.abschliessen()
                }
            },
        ),
    )
}

data class EinrichtungAktionen(
    val aendern: ((EinrichtungFormular) -> EinrichtungFormular) -> Unit = {},
    val individuell: (Boolean) -> Unit = {},
    val arbeitstag: (DayOfWeek) -> Unit = {},
    val weiter: () -> Unit = {},
    val zurueck: () -> Unit = {},
    val zuSchritt: (EinrichtungSchritt) -> Unit = {},
    val abschliessen: () -> Unit = {},
)

@Composable
fun EinrichtungScreen(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    if (state.laden) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    // Zurück-Geste und -Taste gehen einen Schritt zurück; nur im ersten Schritt verlassen sie die App
    BackHandler(enabled = !state.ersterSchritt, onBack = aktionen.zurueck)
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(stringResource(R.string.einr_titel), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.einr_schritt_von, state.schritt.ordinal + 1, EinrichtungSchritt.entries.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp).testTag("schritt"),
            )
        }
        LinearProgressIndicator(
            progress = { state.fortschritt },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(6.dp),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state.schritt) {
                EinrichtungSchritt.WILLKOMMEN -> Willkommen()
                EinrichtungSchritt.ARBEITSZEIT -> Arbeitszeit(state, aktionen)
                EinrichtungSchritt.BUNDESLAND -> BundeslandSchritt(state, aktionen)
                EinrichtungSchritt.URLAUB -> UrlaubSchritt(state, aktionen)
                EinrichtungSchritt.ZEITKONTO -> ZeitkontoSchritt(state, aktionen)
                EinrichtungSchritt.ZUSAMMENFASSUNG -> Zusammenfassung(state, aktionen.zuSchritt)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!state.ersterSchritt) {
                OutlinedButton(onClick = aktionen.zurueck, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.zurueck)) }
            }
            if (state.letzterSchritt) {
                Button(onClick = aktionen.abschliessen, enabled = !state.speichert, modifier = Modifier.weight(1f).testTag("fertig")) {
                    Text(stringResource(R.string.einr_fertig))
                }
            } else {
                Button(onClick = aktionen.weiter, modifier = Modifier.weight(1f).testTag("weiter")) {
                    Text(stringResource(if (state.ausZusammenfassung) R.string.einr_zur_uebersicht else R.string.einr_weiter))
                }
            }
        }
    }
}

@Composable
private fun Willkommen() {
    AppLogo()
    SchrittTitel(R.string.einr_willkommen_titel)
    Text(stringResource(R.string.einr_willkommen_text))
    Flaeche { Text(stringResource(R.string.ueber_hinweis_privat), modifier = Modifier.padding(16.dp)) }
}


/** Titel eines Schritts – für TalkBack als Überschrift, damit man direkt dorthin springen kann. */
@Composable
private fun SchrittTitel(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Fehler(sichtbar: Boolean, text: Int) {
    if (sichtbar) Text(stringResource(text), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fehlerAnsage())
}

@Composable
private fun Arbeitszeit(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    val f = state.formular
    SchrittTitel(R.string.einr_arbeitszeit_titel)
    Unterzeile(stringResource(R.string.einr_arbeitstage))
    WochentagAuswahl(f.modell.arbeitstage, aktionen.arbeitstag)
    Fehler(EinrichtungFehler.KEINE_ARBEITSTAGE in state.fehler, R.string.fehler_keine_arbeitstage_gewaehlt)
    SchalterZeile(stringResource(R.string.einr_individuell), null, f.modell.individuell, aktionen.individuell)
    if (!f.modell.individuell) {
        OutlinedTextField(
            value = f.modell.wochenstundenText,
            onValueChange = { t -> aktionen.aendern { it.copy(modell = it.modell.copy(wochenstundenText = t)) } },
            label = { Text(stringResource(R.string.einr_wochenstunden)) },
            singleLine = true,
            isError = EinrichtungFehler.WOCHENSTUNDEN in state.fehler,
            // Fehler direkt am Feld wie bei den übrigen Eingaben
            supportingText = if (EinrichtungFehler.WOCHENSTUNDEN in state.fehler) {
                { Text(stringResource(R.string.fehler_stunden), Modifier.fehlerAnsage()) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().testTag("wochenstunden"),
        )
    } else {
        f.modell.arbeitstage.sorted().forEach { tag ->
            OutlinedTextField(
                value = f.modell.tagesstundenText[tag].orEmpty(),
                onValueChange = { t -> aktionen.aendern { it.copy(modell = it.modell.copy(tagesstundenText = it.modell.tagesstundenText + (tag to t))) } },
                label = { Text(wochentagKurz(tag)) },
                singleLine = true,
                isError = EinrichtungFehler.TAGESSTUNDEN in state.fehler,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Fehler(EinrichtungFehler.TAGESSTUNDEN in state.fehler, R.string.fehler_stunden)
    }
    state.vorschau?.takeIf { it.stundenJeTag.isNotEmpty() }?.let { v ->
        Text(
            stringResource(
                R.string.einr_verteilung,
                v.stundenJeTag.entries.sortedBy { it.key }.joinToString(" · ") { "${wochentagKurz(it.key)} ${Formatierung.dauer(it.value)}" },
                Formatierung.dauer(v.wochenstunden),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BundeslandSchritt(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    val f = state.formular
    var auswahl by rememberSaveable { mutableStateOf(false) }
    SchrittTitel(R.string.einr_bundesland_titel)
    Text(stringResource(R.string.einr_bundesland_text))
    OutlinedButton(onClick = { auswahl = true }, modifier = Modifier.fillMaxWidth().testTag("bundesland")) {
        Text(stringResource(f.bundesland.bezeichnung))
    }
    RegionaleFeiertageSchalter(f.bundesland, f.regional) { r -> aktionen.aendern { it.copy(regional = r) } }
    regionaleFeiertageHinweis(f.bundesland)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (auswahl) {
        AuswahlDialog(
            titel = stringResource(R.string.einst_bundesland),
            optionen = Bundesland.entries,
            gewaehlt = f.bundesland,
            bezeichnung = { stringResource(it.bezeichnung) },
            onAuswahl = { b ->
                aktionen.aendern { it.copy(bundesland = b) }
                auswahl = false
            },
            onSchliessen = { auswahl = false },
        )
    }
}

@Composable
private fun UrlaubSchritt(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    val f = state.formular
    var datumWahl by rememberSaveable { mutableStateOf(false) }
    SchrittTitel(R.string.einr_urlaub_titel)
    TageFeld(
        f.urlaubsanspruchText, R.string.einr_urlaubsanspruch, EinrichtungFehler.URLAUBSANSPRUCH in state.fehler, R.string.einr_urlaubsanspruch_hinweis,
    ) { t -> aktionen.aendern { it.copy(urlaubsanspruchText = t) } }
    SchalterZeile(
        stringResource(R.string.einr_eintritt, f.stichtag.year),
        stringResource(R.string.einr_eintritt_hinweis),
        f.eintrittImJahr,
    ) { an -> aktionen.aendern { it.copy(eintrittImJahr = an) } }
    if (f.eintrittImJahr) {
        OutlinedButton(onClick = { datumWahl = true }, modifier = Modifier.fillMaxWidth()) {
            Text(f.eintrittsdatum?.let(Formatierung::datum) ?: stringResource(R.string.einr_eintrittsdatum_waehlen))
        }
        Fehler(EinrichtungFehler.EINTRITTSDATUM in state.fehler, R.string.fehler_eintrittsdatum)
        state.vorschau?.anspruchEinstiegsjahr?.let {
            Text(pluralStringResource(R.plurals.einr_anspruch_anteilig_tage, Formatierung.pluralAnzahl(it), Formatierung.tage(it), f.stichtag.year))
        }
    }
    TageFeld(
        f.uebertragText, R.string.einr_uebertrag, EinrichtungFehler.UEBERTRAG in state.fehler,
        fehlertext = R.string.fehler_tage_vorzeichen, tastatur = KeyboardType.Text,
    ) { t ->
        aktionen.aendern { it.copy(uebertragText = t) }
    }
    TageFeld(
        f.bereitsGenommenText, R.string.einr_bereits_genommen, EinrichtungFehler.BEREITS_GENOMMEN in state.fehler, R.string.einr_bereits_genommen_hinweis,
    ) { t -> aktionen.aendern { it.copy(bereitsGenommenText = t) } }
    if (datumWahl) {
        DatumDialog(
            datum = f.eintrittsdatum ?: f.stichtag,
            onAuswahl = { d ->
                aktionen.aendern { it.copy(eintrittsdatum = d) }
                datumWahl = false
            },
            onSchliessen = { datumWahl = false },
        )
    }
}

@Composable
private fun TageFeld(
    wert: String,
    label: Int,
    fehler: Boolean,
    hinweis: Int? = null,
    fehlertext: Int = R.string.fehler_tage,
    tastatur: KeyboardType = KeyboardType.Decimal,
    onAendern: (String) -> Unit,
) {
    OutlinedTextField(
        value = wert,
        onValueChange = onAendern,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = fehler,
        supportingText = when {
            fehler -> { { Text(stringResource(fehlertext), Modifier.fehlerAnsage()) } }
            hinweis != null -> { { Text(stringResource(hinweis)) } }
            else -> null
        },
        keyboardOptions = KeyboardOptions(keyboardType = tastatur),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ZeitkontoSchritt(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    val f = state.formular
    var datumWahl by rememberSaveable { mutableStateOf(false) }
    SchrittTitel(R.string.einr_zeitkonto_titel)
    Text(stringResource(R.string.einr_stichtag_text))
    OutlinedButton(onClick = { datumWahl = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.einr_stichtag, Formatierung.datum(f.stichtag)))
    }
    OutlinedTextField(
        value = f.startsaldoText,
        onValueChange = { t -> aktionen.aendern { it.copy(startsaldoText = t) } },
        label = { Text(stringResource(R.string.einr_startsaldo)) },
        singleLine = true,
        isError = EinrichtungFehler.STARTSALDO in state.fehler,
        supportingText = {
            if (EinrichtungFehler.STARTSALDO in state.fehler) {
                Text(stringResource(R.string.fehler_saldo), Modifier.fehlerAnsage())
            } else {
                Text(stringResource(R.string.einr_startsaldo_hinweis))
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("startsaldo"),
    )
    if (datumWahl) {
        DatumDialog(
            datum = f.stichtag,
            onAuswahl = { d ->
                aktionen.aendern { it.copy(stichtag = d) }
                datumWahl = false
            },
            onSchliessen = { datumWahl = false },
        )
    }
}

@Composable
private fun Zusammenfassung(state: EinrichtungUiState, onAendern: (EinrichtungSchritt) -> Unit) {
    val f = state.formular
    val v = state.vorschau
    SchrittTitel(R.string.einr_zusammenfassung_titel)
    Text(stringResource(R.string.einr_zusammenfassung_aendern), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // Gruppiert nach Schritten; Tippen auf eine Gruppe öffnet den Schritt, „Weiter“ führt zurück hierher
    val gruppen = listOf(
        EinrichtungSchritt.ARBEITSZEIT to listOf(
            stringResource(R.string.einr_wochenstunden) to (v?.let { Formatierung.dauer(it.wochenstunden) } ?: "–"),
            stringResource(R.string.einr_arbeitstage) to f.modell.arbeitstage.sorted().joinToString(", ") { wochentagKurz(it) },
        ),
        EinrichtungSchritt.BUNDESLAND to listOf(stringResource(R.string.einst_bundesland) to stringResource(f.bundesland.bezeichnung)),
        EinrichtungSchritt.URLAUB to listOf(
            stringResource(R.string.einr_urlaubsanspruch) to (v?.anspruchEinstiegsjahr?.let(Formatierung::tage) ?: f.urlaubsanspruchText),
            stringResource(R.string.einr_uebertrag) to f.uebertragText,
            stringResource(R.string.einr_bereits_genommen) to f.bereitsGenommenText,
        ),
        EinrichtungSchritt.ZEITKONTO to listOf(
            stringResource(R.string.einr_stichtag_kurz) to Formatierung.datum(f.stichtag),
            stringResource(R.string.einr_startsaldo) to f.startsaldoText,
        ),
    )
    Flaeche(Modifier.fillMaxWidth()) {
        gruppen.forEachIndexed { i, (schritt, zeilen) ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClickLabel = stringResource(R.string.einr_aendern)) { onAendern(schritt) }
                    .testTag("aendern_${schritt.name.lowercase()}")
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fehler = state.fehler.filter { it.schritt == schritt }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    zeilen.forEach { (label, wert) -> Zeile(label, wert) }
                    fehler.forEach {
                        Text(
                            stringResource(it.meldung),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("fehler_${schritt.name.lowercase()}"),
                        )
                    }
                }
                Icon(
                    if (fehler.isEmpty()) Icons.Outlined.Edit else Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = if (fehler.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 12.dp).size(18.dp),
                )
            }
        }
    }
    Text(stringResource(R.string.einr_zusammenfassung_hinweis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (state.fehler.isNotEmpty()) {
        Text(stringResource(R.string.einr_fehler_vorhanden), color = MaterialTheme.colorScheme.error, modifier = Modifier.fehlerAnsage())
    }
}

/** Text eines Fehlers, wie ihn auch der zugehörige Schritt am Feld zeigt. */
private val EinrichtungFehler.meldung: Int
    get() = when (this) {
        EinrichtungFehler.WOCHENSTUNDEN, EinrichtungFehler.TAGESSTUNDEN -> R.string.fehler_stunden
        EinrichtungFehler.KEINE_ARBEITSTAGE -> R.string.fehler_keine_arbeitstage_gewaehlt
        EinrichtungFehler.URLAUBSANSPRUCH, EinrichtungFehler.BEREITS_GENOMMEN -> R.string.fehler_tage
        EinrichtungFehler.UEBERTRAG -> R.string.fehler_tage_vorzeichen
        EinrichtungFehler.EINTRITTSDATUM -> R.string.fehler_eintrittsdatum
        EinrichtungFehler.STARTSALDO -> R.string.fehler_saldo
    }

@Composable
private fun Zeile(label: String, wert: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).alignByBaseline(),
        )
        Spacer(Modifier.width(8.dp))
        Text(wert, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alignByBaseline())
    }
}

/** Kleine Zwischenüberschrift innerhalb eines Schritts. */
@Composable
private fun Unterzeile(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Schalter bündig mit den Eingabefeldern (ohne den Einzug eines ListItems); die ganze Zeile ist antippbar. */
@Composable
private fun SchalterZeile(titel: String, hinweis: String?, wert: Boolean, onAendern: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = wert, role = Role.Switch, onValueChange = onAendern).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(titel, style = MaterialTheme.typography.bodyLarge)
            hinweis?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(wert, onCheckedChange = null)
    }
}
