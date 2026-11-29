package de.dsadm.zeitkonto.ui.einstellungen

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import de.dsadm.zeitkonto.BuildConfig
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.AuswahlDialog
import de.dsadm.zeitkonto.ui.common.DatumDialog
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.ModellEingabe
import de.dsadm.zeitkonto.ui.common.TextDialog
import de.dsadm.zeitkonto.ui.common.UhrzeitDialog
import de.dsadm.zeitkonto.ui.common.WochentagAuswahl
import de.dsadm.zeitkonto.ui.common.wochentagKurz
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.ListenAbschnitt
import de.dsadm.zeitkonto.ui.sperre.LocalAuthentifizierer
import de.dsadm.zeitkonto.ui.sperre.sperreVerfuegbar
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

/** Welcher Bearbeitungsdialog offen ist (reiner UI-Zustand). */
private enum class Dialog {
    BUNDESLAND, SONDERTAG, PAUSENSTUFEN, MAX_ARBEITSZEIT, STICHTAG, STARTSALDO, OBERGRENZE,
    URLAUBSANSPRUCH, EINTRITT, VERFALL, VORLAUF, JAHR_ANSPRUCH, JAHR_UEBERTRAG, JAHR_GENOMMEN, ERINNERUNG_UHRZEIT,
}

@Composable
fun EinstellungenRoute(onSicherung: () -> Unit = {}, onExport: () -> Unit = {}, viewModel: EinstellungenViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val berechtigung = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val context = LocalContext.current
    val auth = LocalAuthentifizierer.current
    val scope = rememberCoroutineScope()
    var sperreFehlt by rememberSaveable { mutableStateOf(false) }
    val sperreTitel = stringResource(R.string.sperre_einschalten_prompt)
    EinstellungenScreen(
        state = state,
        vm = viewModel,
        sperreNichtVerfuegbar = sperreFehlt,
        onAppSperre = { an ->
            when {
                !an -> viewModel.setzeAppSperre(false)
                !sperreVerfuegbar(context) -> sperreFehlt = true
                // Einschalten nur nach erfolgreicher Anmeldung – so ist sicher, dass Entsperren klappt
                else -> scope.launch { if (auth.authentifizieren(sperreTitel, null)) viewModel.setzeAppSperre(true) }
            }
        },
        onErinnerungAn = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) berechtigung.launch(Manifest.permission.POST_NOTIFICATIONS)
            viewModel.setzeErinnerungAktiv(true)
        },
        onSicherung = onSicherung,
        onExport = onExport,
    )
}

@Composable
fun EinstellungenScreen(
    state: EinstellungenUiState,
    vm: EinstellungenViewModel,
    onErinnerungAn: () -> Unit,
    onSicherung: () -> Unit = {},
    onExport: () -> Unit = {},
    onAppSperre: (Boolean) -> Unit = vm::setzeAppSperre,
    sperreNichtVerfuegbar: Boolean = false,
) {
    val e = state.einstellungen
    if (state.laden || e == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var dialog by rememberSaveable { mutableStateOf<Dialog?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Abschnitt(R.string.einst_abschnitt_arbeitszeit)
        state.modelle.forEach { zeile ->
            ListItem(
                supportingContent = { Text(modellBeschreibung(zeile.modell.stundenJeWochentag, zeile.modell.wochenstunden)) },
                trailingContent = {
                    if (state.modelle.size > 1) {
                        IconButton(onClick = { vm.modellLoeschen(zeile.modell.id) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.loeschen))
                        }
                    }
                },
            ) {
                Text(
                    stringResource(
                        if (zeile.aktuell) R.string.einst_modell_ab_aktuell else R.string.einst_modell_ab,
                        Formatierung.datum(zeile.modell.gueltigAb),
                    ),
                )
            }
        }
        TextButton(onClick = vm::neuesModell, modifier = Modifier.padding(horizontal = 8.dp).testTag("neues_modell")) {
            Icon(Icons.Outlined.Add, contentDescription = null)
            Text(stringResource(R.string.einst_modell_neu))
        }
        Schalter(R.string.einst_pausenautomatik, R.string.einst_pausenautomatik_hinweis, e.pausenRegel.aktiv, vm::setzePausenautomatik)
        Eintrag(
            R.string.einst_pausenstufen,
            e.pausenRegel.stufen.sortedBy { it.abMehrAls }.map {
                stringResource(R.string.einst_pausenstufe, Formatierung.dauer(it.abMehrAls), it.mindestpause.toMinutes())
            }.joinToString(" · "),
        ) { dialog = Dialog.PAUSENSTUFEN }
        Eintrag(R.string.einst_max_arbeitszeit, Formatierung.dauer(e.maxTagesarbeitszeit)) { dialog = Dialog.MAX_ARBEITSZEIT }

        Abschnitt(R.string.einst_abschnitt_feiertage)
        Eintrag(R.string.einst_bundesland, stringResource(e.bundesland.bezeichnung)) { dialog = Dialog.BUNDESLAND }
        RegionaleFeiertageSchalter(e.bundesland, e.regionaleFeiertage, vm::setzeRegional)
        Eintrag(R.string.einst_sondertag, stringResource(e.sondertagregel.bezeichnung)) { dialog = Dialog.SONDERTAG }

        Abschnitt(R.string.einst_abschnitt_zeitkonto)
        Eintrag(R.string.einst_stichtag, Formatierung.datum(e.stichtag)) { dialog = Dialog.STICHTAG }
        Eintrag(R.string.einr_startsaldo, Formatierung.dauer(e.startsaldo, vorzeichen = true)) { dialog = Dialog.STARTSALDO }
        Eintrag(
            R.string.einst_obergrenze,
            e.saldoObergrenze?.let { Formatierung.dauer(it) } ?: stringResource(R.string.einst_aus),
        ) { dialog = Dialog.OBERGRENZE }

        Abschnitt(R.string.einst_abschnitt_urlaub)
        Eintrag(R.string.einr_urlaubsanspruch, Formatierung.tage(e.urlaubsanspruchJahr)) { dialog = Dialog.URLAUBSANSPRUCH }
        ListItem(
            modifier = Modifier.clickable { dialog = Dialog.EINTRITT },
            supportingContent = { Text(e.eintrittsdatum?.let(Formatierung::datum) ?: stringResource(R.string.einst_kein_eintritt)) },
            trailingContent = {
                if (e.eintrittsdatum != null) {
                    IconButton(onClick = { vm.setzeEintritt(null) }) {
                        Icon(Icons.Outlined.Clear, contentDescription = stringResource(R.string.einst_eintritt_entfernen))
                    }
                }
            },
        ) { Text(stringResource(R.string.einst_eintritt)) }
        Eintrag(
            R.string.einst_verfall,
            stringResource(R.string.einst_verfall_wert, e.verfallResturlaub.dayOfMonth, e.verfallResturlaub.monthValue),
        ) { dialog = Dialog.VERFALL }
        Eintrag(R.string.einst_vorlauf, pluralStringResource(R.plurals.einst_vorlauf_wert, e.verfallHinweisVorlaufTage, e.verfallHinweisVorlaufTage)) { dialog = Dialog.VORLAUF }
        JahresWerte(state, vm, onBearbeiten = { dialog = it })

        Abschnitt(R.string.einst_abschnitt_erinnerung)
        Schalter(R.string.einst_erinnerung, R.string.einst_erinnerung_hinweis, state.app.erinnerungAktiv) { an ->
            if (an) onErinnerungAn() else vm.setzeErinnerungAktiv(false)
        }
        if (state.app.erinnerungAktiv) {
            Eintrag(R.string.einst_erinnerung_uhrzeit, Formatierung.uhrzeit(state.app.erinnerungUhrzeit)) {
                dialog = Dialog.ERINNERUNG_UHRZEIT
            }
        }

        Abschnitt(R.string.einst_abschnitt_schutz)
        Schalter(R.string.einst_app_sperre, R.string.einst_app_sperre_hinweis, state.app.appSperre, onAppSperre)
        if (sperreNichtVerfuegbar && !state.app.appSperre) {
            Text(
                stringResource(R.string.einst_app_sperre_fehlt),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Abschnitt(R.string.einst_abschnitt_sicherung)
        ListItem(
            modifier = Modifier.clickable(onClick = onSicherung).testTag("zur_sicherung"),
            supportingContent = { Text(stringResource(R.string.einst_sicherung_hinweis)) },
        ) { Text(stringResource(R.string.einst_sicherung)) }
        ListItem(
            modifier = Modifier.clickable(onClick = onExport).testTag("zum_export"),
            supportingContent = { Text(stringResource(R.string.einst_export_hinweis)) },
        ) { Text(stringResource(R.string.einst_export)) }

        Abschnitt(R.string.einst_abschnitt_ueber)
        Flaeche(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ueber_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.ueber_hinweis_privat), modifier = Modifier.testTag("hinweis_privat"))
                Text(stringResource(R.string.ueber_datenschutz), style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    state.modellFormular?.let { f ->
        ModellDialog(f, vm)
    }
    EinstellungenDialog(dialog, e, state, vm) { dialog = null }
}

@Composable
private fun EinstellungenDialog(
    dialog: Dialog?,
    e: Einstellungen,
    state: EinstellungenUiState,
    vm: EinstellungenViewModel,
    schliessen: () -> Unit,
) {
    val fehlerStunden = stringResource(R.string.fehler_stunden)
    val fehlerTage = stringResource(R.string.fehler_tage)
    when (dialog) {
        null -> Unit
        Dialog.BUNDESLAND -> AuswahlDialog(
            stringResource(R.string.einst_bundesland), Bundesland.entries, e.bundesland, { stringResource(it.bezeichnung) },
            { vm.setzeBundesland(it); schliessen() }, schliessen,
        )
        Dialog.SONDERTAG -> AuswahlDialog(
            stringResource(R.string.einst_sondertag), Sondertagregel.entries, e.sondertagregel, { stringResource(it.bezeichnung) },
            { vm.setzeSondertagregel(it); schliessen() }, schliessen,
        )
        Dialog.PAUSENSTUFEN -> PausenstufenDialog(e, vm, schliessen)
        Dialog.MAX_ARBEITSZEIT -> TextDialog(
            stringResource(R.string.einst_max_arbeitszeit), Formatierung.dauerEingabe(e.maxTagesarbeitszeit),
            fehlertext = fehlerStunden, tastatur = KeyboardType.Text, onSpeichern = vm::setzeMaxArbeitszeit, onSchliessen = schliessen,
        )
        Dialog.STICHTAG -> DatumDialog(e.stichtag, { vm.setzeStichtag(it); schliessen() }, schliessen)
        Dialog.STARTSALDO -> TextDialog(
            stringResource(R.string.einr_startsaldo), Formatierung.dauerEingabe(e.startsaldo),
            hinweis = stringResource(R.string.einr_startsaldo_hinweis), fehlertext = stringResource(R.string.fehler_saldo),
            onSpeichern = vm::setzeStartsaldo, onSchliessen = schliessen,
        )
        Dialog.OBERGRENZE -> TextDialog(
            stringResource(R.string.einst_obergrenze), e.saldoObergrenze?.let(Formatierung::dauerEingabe).orEmpty(),
            hinweis = stringResource(R.string.einst_obergrenze_hinweis), fehlertext = fehlerStunden,
            onSpeichern = vm::setzeObergrenze, onSchliessen = schliessen,
        )
        Dialog.URLAUBSANSPRUCH -> TextDialog(
            stringResource(R.string.einr_urlaubsanspruch), Formatierung.tageEingabe(e.urlaubsanspruchJahr),
            hinweis = stringResource(R.string.einr_urlaubsanspruch_hinweis), fehlertext = fehlerTage, tastatur = KeyboardType.Decimal,
            onSpeichern = vm::setzeUrlaubsanspruch, onSchliessen = schliessen,
        )
        Dialog.EINTRITT -> DatumDialog(e.eintrittsdatum ?: e.stichtag, { vm.setzeEintritt(it); schliessen() }, schliessen)
        Dialog.VERFALL -> DatumDialog(
            e.verfallResturlaub.atYear(state.jahr.coerceAtLeast(1)), { vm.setzeVerfall(it); schliessen() }, schliessen,
        )
        Dialog.VORLAUF -> TextDialog(
            stringResource(R.string.einst_vorlauf), e.verfallHinweisVorlaufTage.toString(),
            fehlertext = stringResource(R.string.fehler_zahl), tastatur = KeyboardType.Number,
            onSpeichern = vm::setzeVorlauf, onSchliessen = schliessen,
        )
        Dialog.JAHR_ANSPRUCH -> TextDialog(
            stringResource(R.string.einst_jahr_anspruch, state.jahr), state.jahreskonfig?.urlaubsanspruch?.let(Formatierung::tageEingabe).orEmpty(),
            hinweis = stringResource(R.string.einst_leer_berechnet), fehlertext = fehlerTage, tastatur = KeyboardType.Decimal,
            onSpeichern = vm::setzeJahresanspruch, onSchliessen = schliessen,
        )
        Dialog.JAHR_UEBERTRAG -> TextDialog(
            stringResource(R.string.einst_jahr_uebertrag, state.jahr), state.jahreskonfig?.uebertragVorjahr?.let(Formatierung::tageEingabe).orEmpty(),
            hinweis = stringResource(R.string.einst_leer_berechnet), fehlertext = fehlerTage, tastatur = KeyboardType.Decimal,
            onSpeichern = vm::setzeJahresuebertrag, onSchliessen = schliessen,
        )
        Dialog.JAHR_GENOMMEN -> TextDialog(
            stringResource(R.string.einst_jahr_genommen, state.jahr), Formatierung.tageEingabe(state.jahreskonfig?.bereitsGenommen ?: 0.0),
            hinweis = stringResource(R.string.einr_bereits_genommen_hinweis), fehlertext = fehlerTage, tastatur = KeyboardType.Decimal,
            onSpeichern = vm::setzeBereitsGenommen, onSchliessen = schliessen,
        )
        Dialog.ERINNERUNG_UHRZEIT -> UhrzeitDialog(
            stringResource(R.string.einst_erinnerung_uhrzeit), state.app.erinnerungUhrzeit,
            { vm.setzeErinnerungUhrzeit(it); schliessen() }, schliessen,
        )
    }
}

@Composable
private fun JahresWerte(state: EinstellungenUiState, vm: EinstellungenViewModel, onBearbeiten: (Dialog) -> Unit) {
    val jk = state.jahreskonfig
    val u = state.urlaub
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = vm::vorjahr) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = stringResource(R.string.url_vorjahr))
        }
        Text(stringResource(R.string.einst_jahreswerte, state.jahr), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        IconButton(onClick = vm::folgejahr) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.url_folgejahr))
        }
    }
    val berechnet = stringResource(R.string.einst_berechnet)
    Eintrag(
        R.string.url_anspruch,
        jk?.urlaubsanspruch?.let(Formatierung::tage) ?: "${u?.anspruch?.let(Formatierung::tage) ?: "–"} ($berechnet)",
    ) { onBearbeiten(Dialog.JAHR_ANSPRUCH) }
    Eintrag(
        R.string.url_uebertrag,
        jk?.uebertragVorjahr?.let(Formatierung::tage) ?: "${u?.uebertrag?.let(Formatierung::tage) ?: "–"} ($berechnet)",
    ) { onBearbeiten(Dialog.JAHR_UEBERTRAG) }
    Eintrag(R.string.einr_bereits_genommen, Formatierung.tage(jk?.bereitsGenommen ?: 0.0)) { onBearbeiten(Dialog.JAHR_GENOMMEN) }
}

@Composable
private fun PausenstufenDialog(e: Einstellungen, vm: EinstellungenViewModel, schliessen: () -> Unit) {
    val stufen = e.pausenRegel.stufen.sortedBy { it.abMehrAls }
    var ab1 by rememberSaveable { mutableStateOf(Formatierung.dauerEingabe(stufen[0].abMehrAls)) }
    var p1 by rememberSaveable { mutableStateOf(stufen[0].mindestpause.toMinutes().toString()) }
    var ab2 by rememberSaveable { mutableStateOf(Formatierung.dauerEingabe(stufen[1].abMehrAls)) }
    var p2 by rememberSaveable { mutableStateOf(stufen[1].mindestpause.toMinutes().toString()) }
    var fehler by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = schliessen,
        title = { Text(stringResource(R.string.einst_pausenstufen)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.einst_pausenstufen_hinweis), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Feld(ab1, R.string.einst_stufe_ab, Modifier.weight(1f)) { ab1 = it; fehler = false }
                    Feld(p1, R.string.einst_stufe_minuten, Modifier.weight(1f), KeyboardType.Number) { p1 = it; fehler = false }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Feld(ab2, R.string.einst_stufe_ab, Modifier.weight(1f)) { ab2 = it; fehler = false }
                    Feld(p2, R.string.einst_stufe_minuten, Modifier.weight(1f), KeyboardType.Number) { p2 = it; fehler = false }
                }
                if (fehler) Text(stringResource(R.string.fehler_pausenstufen), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (vm.setzePausenstufen(ab1, p1, ab2, p2)) schliessen() else fehler = true }) {
                Text(stringResource(R.string.speichern))
            }
        },
        dismissButton = { TextButton(onClick = schliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
}

@Composable
private fun ModellDialog(f: ModellFormular, vm: EinstellungenViewModel) {
    var datumWahl by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = vm::modellFormularSchliessen,
        title = { Text(stringResource(R.string.einst_modell_neu)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { datumWahl = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.einst_modell_gueltig_ab, Formatierung.datum(f.gueltigAb)))
                }
                Text(stringResource(R.string.einst_modell_hinweis), style = MaterialTheme.typography.bodySmall)
                ModellEingabeFelder(f.eingabe, f.fehler) { neu -> vm.modellFormularAendern { it.copy(eingabe = neu) } }
                if (f.datumBelegt) Text(stringResource(R.string.fehler_modell_datum), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = vm::modellSpeichern) { Text(stringResource(R.string.speichern)) } },
        dismissButton = { TextButton(onClick = vm::modellFormularSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
    if (datumWahl) {
        DatumDialog(
            f.gueltigAb,
            { d -> vm.modellFormularAendern { it.copy(gueltigAb = d) }; datumWahl = false },
            { datumWahl = false },
        )
    }
}

/** Arbeitstage + Wochenstunden bzw. Stunden je Tag. */
@Composable
fun ModellEingabeFelder(eingabe: ModellEingabe, fehler: Boolean, onAendern: (ModellEingabe) -> Unit) {
    Text(stringResource(R.string.einr_arbeitstage), style = MaterialTheme.typography.labelLarge)
    WochentagAuswahl(eingabe.arbeitstage, { onAendern(eingabe.mitArbeitstag(it)) })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.einr_individuell), modifier = Modifier.weight(1f))
        Switch(eingabe.individuell, onCheckedChange = { onAendern(eingabe.mitIndividuell(it)) })
    }
    if (!eingabe.individuell) {
        Feld(eingabe.wochenstundenText, R.string.einr_wochenstunden, Modifier.fillMaxWidth(), fehler = fehler) {
            onAendern(eingabe.copy(wochenstundenText = it))
        }
    } else {
        eingabe.arbeitstage.sorted().forEach { tag ->
            OutlinedTextField(
                value = eingabe.tagesstundenText[tag].orEmpty(),
                onValueChange = { onAendern(eingabe.copy(tagesstundenText = eingabe.tagesstundenText + (tag to it))) },
                label = { Text(wochentagKurz(tag)) },
                singleLine = true,
                isError = fehler,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (fehler) Text(stringResource(R.string.fehler_modell), color = MaterialTheme.colorScheme.error)
}

/** Schalter für regionale Feiertage – nur die für das Bundesland relevanten. */
@Composable
fun RegionaleFeiertageSchalter(bundesland: Bundesland, regional: RegionaleFeiertage, onAendern: (RegionaleFeiertage) -> Unit) {
    if (bundesland == Bundesland.BAYERN) {
        Schalter(R.string.einst_mariae_himmelfahrt, R.string.einst_mariae_himmelfahrt_hinweis, regional.mariaeHimmelfahrtBayern) {
            onAendern(regional.copy(mariaeHimmelfahrtBayern = it))
        }
        Schalter(R.string.einst_augsburg, R.string.einst_augsburg_hinweis, regional.augsburgerFriedensfest) {
            onAendern(regional.copy(augsburgerFriedensfest = it))
        }
    }
    if (bundesland == Bundesland.SACHSEN || bundesland == Bundesland.THUERINGEN) {
        Schalter(R.string.einst_fronleichnam, R.string.einst_fronleichnam_hinweis, regional.fronleichnamSachsenThueringen) {
            onAendern(regional.copy(fronleichnamSachsenThueringen = it))
        }
    }
}

@Composable
private fun modellBeschreibung(stunden: Map<java.time.DayOfWeek, java.time.Duration>, woche: java.time.Duration): String {
    val tage = stunden.filterValues { it > java.time.Duration.ZERO }.toSortedMap()
        .entries.joinToString(" ") { "${wochentagKurz(it.key)} ${Formatierung.dauer(it.value)}" }
    return stringResource(R.string.einst_modell_beschreibung, Formatierung.dauer(woche), tage)
}

@Composable
private fun Abschnitt(titel: Int) = ListenAbschnitt(titel)

@Composable
private fun Eintrag(titel: Int, wert: String, onClick: () -> Unit) {
    ListItem(modifier = Modifier.clickable(onClick = onClick), supportingContent = { Text(wert) }) { Text(stringResource(titel)) }
}

@Composable
private fun Schalter(titel: Int, hinweis: Int?, wert: Boolean, onAendern: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onAendern(!wert) },
        supportingContent = hinweis?.let { { Text(stringResource(it)) } },
        trailingContent = { Switch(wert, onCheckedChange = onAendern) },
    ) { Text(stringResource(titel)) }
}

@Composable
private fun Feld(
    wert: String,
    label: Int,
    modifier: Modifier,
    tastatur: KeyboardType = KeyboardType.Text,
    fehler: Boolean = false,
    onAendern: (String) -> Unit,
) {
    OutlinedTextField(
        value = wert,
        onValueChange = onAendern,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = fehler,
        keyboardOptions = KeyboardOptions(keyboardType = tastatur),
        modifier = modifier,
    )
}
