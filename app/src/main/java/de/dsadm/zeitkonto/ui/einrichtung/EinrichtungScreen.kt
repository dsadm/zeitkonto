package de.dsadm.zeitkonto.ui.einrichtung

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import android.Manifest
import android.os.Build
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
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.AuswahlDialog
import de.dsadm.zeitkonto.ui.common.DatumDialog
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.WochentagAuswahl
import de.dsadm.zeitkonto.ui.common.wochentagKurz
import de.dsadm.zeitkonto.ui.einstellungen.RegionaleFeiertageSchalter
import java.time.DayOfWeek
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
    val abschliessen: () -> Unit = {},
)

@Composable
fun EinrichtungScreen(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    if (state.laden) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp)) {
        Text(stringResource(R.string.einr_titel), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.padding(4.dp))
        LinearProgressIndicator(progress = { state.fortschritt }, modifier = Modifier.fillMaxWidth())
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
                EinrichtungSchritt.ZUSAMMENFASSUNG -> Zusammenfassung(state)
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
                Button(onClick = aktionen.weiter, modifier = Modifier.weight(1f).testTag("weiter")) { Text(stringResource(R.string.einr_weiter)) }
            }
        }
    }
}

@Composable
private fun Willkommen() {
    Logo()
    Text(stringResource(R.string.einr_willkommen_titel), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.einr_willkommen_text))
    Flaeche { Text(stringResource(R.string.ueber_hinweis_privat), modifier = Modifier.padding(16.dp)) }
}

/** App-Logo wie im Launcher: Vordergrund des Adaptive Icons auf Graphit, mittig beschnitten. */
@Composable
private fun Logo() {
    androidx.compose.foundation.layout.Box(
        Modifier.size(72.dp).clip(MaterialTheme.shapes.large)
            .background(androidx.compose.ui.res.colorResource(R.color.ic_launcher_background)),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(108.dp),
        )
    }
}

@Composable
private fun Fehler(sichtbar: Boolean, text: Int) {
    if (sichtbar) Text(stringResource(text), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Arbeitszeit(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    val f = state.formular
    Text(stringResource(R.string.einr_arbeitszeit_titel), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.einr_arbeitstage))
    WochentagAuswahl(f.modell.arbeitstage, aktionen.arbeitstag)
    Fehler(EinrichtungFehler.KEINE_ARBEITSTAGE in state.fehler, R.string.fehler_keine_arbeitstage_gewaehlt)
    ListItem(trailingContent = { Switch(f.modell.individuell, onCheckedChange = aktionen.individuell) }) {
        Text(stringResource(R.string.einr_individuell))
    }
    if (!f.modell.individuell) {
        OutlinedTextField(
            value = f.modell.wochenstundenText,
            onValueChange = { t -> aktionen.aendern { it.copy(modell = it.modell.copy(wochenstundenText = t)) } },
            label = { Text(stringResource(R.string.einr_wochenstunden)) },
            singleLine = true,
            isError = EinrichtungFehler.WOCHENSTUNDEN in state.fehler,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().testTag("wochenstunden"),
        )
        Fehler(EinrichtungFehler.WOCHENSTUNDEN in state.fehler, R.string.fehler_stunden)
    } else {
        f.modell.arbeitstage.sorted().forEach { tag ->
            OutlinedTextField(
                value = f.modell.tagesstundenText[tag].orEmpty(),
                onValueChange = { t -> aktionen.aendern { it.copy(modell = it.modell.copy(tagesstundenText = it.modell.tagesstundenText + (tag to t))) } },
                label = { Text(wochentagKurz(tag)) },
                singleLine = true,
                isError = EinrichtungFehler.TAGESSTUNDEN in state.fehler,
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
    Text(stringResource(R.string.einr_bundesland_titel), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.einr_bundesland_text))
    OutlinedButton(onClick = { auswahl = true }, modifier = Modifier.fillMaxWidth().testTag("bundesland")) {
        Text(stringResource(f.bundesland.bezeichnung))
    }
    RegionaleFeiertageSchalter(f.bundesland, f.regional) { r -> aktionen.aendern { it.copy(regional = r) } }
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
    Text(stringResource(R.string.einr_urlaub_titel), style = MaterialTheme.typography.titleLarge)
    TageFeld(f.urlaubsanspruchText, R.string.einr_urlaubsanspruch, EinrichtungFehler.URLAUBSANSPRUCH in state.fehler) { t ->
        aktionen.aendern { it.copy(urlaubsanspruchText = t) }
    }
    Text(stringResource(R.string.einr_urlaubsanspruch_hinweis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    ListItem(
        trailingContent = {
            Switch(f.eintrittImJahr, onCheckedChange = { an -> aktionen.aendern { it.copy(eintrittImJahr = an) } })
        },
        supportingContent = { Text(stringResource(R.string.einr_eintritt_hinweis)) },
    ) { Text(stringResource(R.string.einr_eintritt, f.stichtag.year)) }
    if (f.eintrittImJahr) {
        OutlinedButton(onClick = { datumWahl = true }, modifier = Modifier.fillMaxWidth()) {
            Text(f.eintrittsdatum?.let(Formatierung::datum) ?: stringResource(R.string.einr_eintrittsdatum_waehlen))
        }
        Fehler(EinrichtungFehler.EINTRITTSDATUM in state.fehler, R.string.fehler_eintrittsdatum)
        state.vorschau?.anspruchEinstiegsjahr?.let {
            Text(stringResource(R.string.einr_anspruch_anteilig, Formatierung.tage(it), f.stichtag.year))
        }
    }
    TageFeld(f.uebertragText, R.string.einr_uebertrag, EinrichtungFehler.UEBERTRAG in state.fehler) { t ->
        aktionen.aendern { it.copy(uebertragText = t) }
    }
    TageFeld(f.bereitsGenommenText, R.string.einr_bereits_genommen, EinrichtungFehler.BEREITS_GENOMMEN in state.fehler) { t ->
        aktionen.aendern { it.copy(bereitsGenommenText = t) }
    }
    Text(stringResource(R.string.einr_bereits_genommen_hinweis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun TageFeld(wert: String, label: Int, fehler: Boolean, onAendern: (String) -> Unit) {
    OutlinedTextField(
        value = wert,
        onValueChange = onAendern,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = fehler,
        supportingText = { if (fehler) Text(stringResource(R.string.fehler_tage)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ZeitkontoSchritt(state: EinrichtungUiState, aktionen: EinrichtungAktionen) {
    val f = state.formular
    var datumWahl by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.einr_zeitkonto_titel), style = MaterialTheme.typography.titleLarge)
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
            Text(stringResource(if (EinrichtungFehler.STARTSALDO in state.fehler) R.string.fehler_saldo else R.string.einr_startsaldo_hinweis))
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
private fun Zusammenfassung(state: EinrichtungUiState) {
    val f = state.formular
    val v = state.vorschau
    Text(stringResource(R.string.einr_zusammenfassung_titel), style = MaterialTheme.typography.titleLarge)
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Zeile(stringResource(R.string.einr_wochenstunden), v?.let { Formatierung.dauer(it.wochenstunden) } ?: "–")
            Zeile(stringResource(R.string.einr_arbeitstage), f.modell.arbeitstage.sorted().joinToString(", ") { wochentagKurz(it) })
            Zeile(stringResource(R.string.einst_bundesland), stringResource(f.bundesland.bezeichnung))
            Zeile(stringResource(R.string.einr_urlaubsanspruch), v?.anspruchEinstiegsjahr?.let(Formatierung::tage) ?: f.urlaubsanspruchText)
            Zeile(stringResource(R.string.einr_uebertrag), f.uebertragText)
            Zeile(stringResource(R.string.einr_bereits_genommen), f.bereitsGenommenText)
            Zeile(stringResource(R.string.einr_stichtag_kurz), Formatierung.datum(f.stichtag))
            Zeile(stringResource(R.string.einr_startsaldo), f.startsaldoText)
        }
    }
    Text(stringResource(R.string.einr_zusammenfassung_hinweis), style = MaterialTheme.typography.bodySmall)
    if (state.fehler.isNotEmpty()) {
        Text(stringResource(R.string.einr_fehler_vorhanden), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun Zeile(label: String, wert: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(wert, style = MaterialTheme.typography.titleSmall)
    }
}
