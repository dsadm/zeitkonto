package de.dsadm.zeitkonto.ui.einstellungen

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.AuswahlDialog
import de.dsadm.zeitkonto.ui.common.DatumDialog
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.ModellEingabe
import de.dsadm.zeitkonto.ui.common.TextDialog
import de.dsadm.zeitkonto.ui.common.UhrzeitDialog
import de.dsadm.zeitkonto.ui.common.WochentagAuswahl
import de.dsadm.zeitkonto.ui.common.wochentagKurz
import de.dsadm.zeitkonto.ui.sperre.LocalAuthentifizierer
import de.dsadm.zeitkonto.ui.sperre.sperreVerfuegbar
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration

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

/**
 * Einstellungen als gruppierte Flächen: oben das, was man öfter braucht (Sicherung, Export),
 * danach die einmalig eingerichteten Regeln in fachlicher Reihenfolge.
 */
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
    var loeschenId by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Gruppe(R.string.einst_abschnitt_daten) {
            Zeile(
                stringResource(R.string.einst_sicherung), stringResource(R.string.einst_sicherung_hinweis), Icons.Outlined.Backup,
                Modifier.testTag("zur_sicherung"), weiter = true, onClick = onSicherung,
            )
            Trenner()
            Zeile(
                stringResource(R.string.einst_export), stringResource(R.string.einst_export_hinweis), Icons.Outlined.Description,
                Modifier.testTag("zum_export"), weiter = true, onClick = onExport,
            )
        }

        Gruppe(R.string.einst_abschnitt_arbeitszeit) {
            state.modelle.forEachIndexed { i, zeile ->
                ModellZeileAnzeige(
                    zeile = zeile,
                    neuere = state.modelle.getOrNull(i - 1),
                    aktuellAb = state.modelle.firstOrNull { it.aktuell }?.modell?.gueltigAb,
                    loeschbar = state.modelle.size > 1,
                    onLoeschen = { loeschenId = zeile.modell.id },
                )
                Trenner()
            }
            Zeile(
                stringResource(R.string.einst_modell_neu), icon = Icons.Outlined.Add, akzent = true,
                modifier = Modifier.testTag("neues_modell"), onClick = vm::neuesModell,
            )
        }

        Gruppe(R.string.einst_abschnitt_pausen) {
            Schalter(R.string.einst_pausenautomatik, R.string.einst_pausenautomatik_hinweis, e.pausenRegel.aktiv, Icons.Outlined.Coffee, onAendern = vm::setzePausenautomatik)
            if (e.pausenRegel.aktiv) {
                Zeile(
                    stringResource(R.string.einst_pausenstufen),
                    e.pausenRegel.stufen.sortedBy { it.abMehrAls }.map {
                        stringResource(R.string.einst_pausenstufe_kurz, Formatierung.dauer(it.abMehrAls), it.mindestpause.toMinutes())
                    }.joinToString(" · "),
                    eingerueckt = true,
                ) { dialog = Dialog.PAUSENSTUFEN }
            }
            Trenner()
            Zeile(
                stringResource(R.string.einst_max_arbeitszeit),
                stringResource(R.string.einst_max_wert, Formatierung.dauer(e.maxTagesarbeitszeit)), Icons.Outlined.Timer,
            ) { dialog = Dialog.MAX_ARBEITSZEIT }
        }

        Gruppe(R.string.einst_abschnitt_zeitkonto) {
            Zeile(
                stringResource(R.string.einst_stichtag), stringResource(R.string.einst_stichtag_wert, Formatierung.datum(e.stichtag)),
                Icons.Outlined.Event,
            ) { dialog = Dialog.STICHTAG }
            Trenner()
            Zeile(
                stringResource(R.string.einr_startsaldo), Formatierung.dauer(e.startsaldo, vorzeichen = true), Icons.Outlined.AccountBalance,
            ) { dialog = Dialog.STARTSALDO }
            Trenner()
            Zeile(
                stringResource(R.string.einst_obergrenze),
                e.saldoObergrenze?.let { stringResource(R.string.einst_obergrenze_wert, Formatierung.dauer(it)) } ?: stringResource(R.string.einst_aus),
                Icons.Outlined.Speed,
            ) { dialog = Dialog.OBERGRENZE }
        }

        Gruppe(R.string.einst_abschnitt_urlaub) {
            Zeile(
                stringResource(R.string.einr_urlaubsanspruch).substringBefore(" pro"),
                stringResource(R.string.einst_anspruch_wert, tageText(e.urlaubsanspruchJahr)), Icons.Outlined.BeachAccess,
            ) { dialog = Dialog.URLAUBSANSPRUCH }
            Trenner()
            Zeile(
                stringResource(R.string.einst_eintritt),
                e.eintrittsdatum?.let(Formatierung::datum) ?: stringResource(R.string.einst_eintritt_leer),
                Icons.Outlined.PersonAdd,
                rechts = if (e.eintrittsdatum != null) {
                    {
                        IconButton(onClick = { vm.setzeEintritt(null) }) {
                            Icon(Icons.Outlined.Clear, contentDescription = stringResource(R.string.einst_eintritt_entfernen))
                        }
                    }
                } else null,
            ) { dialog = Dialog.EINTRITT }
            Trenner()
            Zeile(
                stringResource(R.string.einst_verfall),
                stringResource(R.string.einst_verfall_wert, e.verfallResturlaub.dayOfMonth, e.verfallResturlaub.monthValue),
                Icons.Outlined.EventBusy,
            ) { dialog = Dialog.VERFALL }
            Trenner()
            Zeile(
                stringResource(R.string.einst_vorlauf),
                pluralStringResource(R.plurals.einst_vorlauf_wert, e.verfallHinweisVorlaufTage, e.verfallHinweisVorlaufTage),
                Icons.Outlined.Notifications,
            ) { dialog = Dialog.VORLAUF }
        }
        JahresWerte(state, vm, onBearbeiten = { dialog = it })

        Gruppe(R.string.einst_abschnitt_feiertage) {
            Zeile(stringResource(R.string.einst_bundesland), stringResource(e.bundesland.bezeichnung), Icons.Outlined.Map) {
                dialog = Dialog.BUNDESLAND
            }
            RegionaleFeiertageSchalter(e.bundesland, e.regionaleFeiertage, eingerueckt = true, onAendern = vm::setzeRegional)
            Trenner()
            Zeile(stringResource(R.string.einst_sondertag), stringResource(e.sondertagregel.bezeichnung), Icons.Outlined.Celebration) {
                dialog = Dialog.SONDERTAG
            }
        }

        Gruppe(R.string.einst_abschnitt_benachrichtigung) {
            Schalter(R.string.einst_erinnerung, R.string.einst_erinnerung_hinweis, state.app.erinnerungAktiv, Icons.Outlined.NotificationsActive) { an ->
                if (an) onErinnerungAn() else vm.setzeErinnerungAktiv(false)
            }
            if (state.app.erinnerungAktiv) {
                Zeile(
                    stringResource(R.string.einst_erinnerung_uhrzeit),
                    stringResource(R.string.einst_erinnerung_um, Formatierung.uhrzeit(state.app.erinnerungUhrzeit)),
                    eingerueckt = true,
                ) { dialog = Dialog.ERINNERUNG_UHRZEIT }
            }
            Trenner()
            Schalter(R.string.einst_app_sperre, R.string.einst_app_sperre_kurz, state.app.appSperre, Icons.Outlined.Fingerprint, onAendern = onAppSperre)
            if (sperreNichtVerfuegbar && !state.app.appSperre) {
                Text(
                    stringResource(R.string.einst_app_sperre_fehlt),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 12.dp),
                )
            }
        }

        Ueber()
    }

    state.modellFormular?.let { f ->
        ModellDialog(f, vm)
    }
    loeschenId?.let { id ->
        val modell = state.modelle.firstOrNull { it.modell.id == id }?.modell
        if (modell == null) {
            loeschenId = null
        } else {
            AlertDialog(
                onDismissRequest = { loeschenId = null },
                title = { Text(stringResource(R.string.einst_modell_loeschen_frage)) },
                text = { Text(stringResource(R.string.einst_modell_loeschen_text, Formatierung.datum(modell.gueltigAb))) },
                confirmButton = {
                    TextButton(onClick = { vm.modellLoeschen(id); loeschenId = null }, modifier = Modifier.testTag("modell_loeschen_ok")) {
                        Text(stringResource(R.string.loeschen))
                    }
                },
                dismissButton = { TextButton(onClick = { loeschenId = null }) { Text(stringResource(R.string.abbrechen)) } },
            )
        }
    }
    EinstellungenDialog(dialog, e, state, vm) { dialog = null }
}

/** Ein Arbeitszeitmodell: Wochenstunden als Titel, Verteilung darunter, Gültigkeit als Zeile darüber. */
@Composable
private fun ModellZeileAnzeige(zeile: ModellZeile, neuere: ModellZeile?, aktuellAb: java.time.LocalDate?, loeschbar: Boolean, onLoeschen: () -> Unit) {
    val m = zeile.modell
    val ab = Formatierung.datum(m.gueltigAb)
    val status = when {
        zeile.aktuell -> stringResource(R.string.einst_modell_status_aktuell, ab)
        aktuellAb != null && m.gueltigAb.isAfter(aktuellAb) -> stringResource(R.string.einst_modell_status_geplant, ab)
        neuere != null -> stringResource(R.string.einst_modell_status_frueher, ab, Formatierung.datum(neuere.modell.gueltigAb.minusDays(1)))
        else -> stringResource(R.string.einst_modell_ab, ab)
    }
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(Icons.Outlined.Work, contentDescription = null, tint = if (zeile.aktuell) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
        overlineContent = {
            Text(status, color = if (zeile.aktuell) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        },
        supportingContent = { Text(verteilung(m.stundenJeWochentag)) },
        trailingContent = if (loeschbar) {
            {
                IconButton(onClick = onLoeschen) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.einst_modell_loeschen))
                }
            }
        } else null,
    ) { Text(stringResource(R.string.einst_modell_woche, Formatierung.dauer(m.wochenstunden))) }
}

/**
 * „Mo–Fr je 8:00“ bzw. „Mo–Do je 8:30 · Fr 6:00“: Tage mit gleicher Stundenzahl werden
 * zusammengefasst, aufeinanderfolgende Tage als Spanne geschrieben.
 */
@Composable
private fun verteilung(stunden: Map<DayOfWeek, Duration>): String {
    val tage = DayOfWeek.entries.filter { (stunden[it] ?: Duration.ZERO) > Duration.ZERO }
    if (tage.isEmpty()) return stringResource(R.string.einst_modell_frei)
    val gruppen = tage.groupBy { stunden.getValue(it) }
    return gruppen.entries.map { (dauer, gruppe) ->
        val spannen = mutableListOf<MutableList<DayOfWeek>>()
        gruppe.forEach { tag ->
            val letzte = spannen.lastOrNull()
            if (letzte != null && letzte.last().value + 1 == tag.value) letzte += tag else spannen += mutableListOf(tag)
        }
        val text = spannen.joinToString(", ") { s ->
            when (s.size) {
                1 -> wochentagKurz(s.first())
                2 -> "${wochentagKurz(s.first())}, ${wochentagKurz(s.last())}"
                else -> "${wochentagKurz(s.first())}–${wochentagKurz(s.last())}"
            }
        }
        if (gruppe.size == 1) "$text ${Formatierung.dauer(dauer)}" else stringResource(R.string.einst_modell_je, text, Formatierung.dauer(dauer))
    }.joinToString(" · ")
}

/** „1 Tag“, „0,5 Tage“, „30 Tage“. */
@Composable
private fun tageText(wert: Double): String =
    if (wert == 1.0) stringResource(R.string.einst_tag_eins) else stringResource(R.string.einst_tage, Formatierung.tage(wert))

@Composable
private fun Ueber() {
    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.ueber_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.ueber_hinweis_privat),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("hinweis_privat"),
        )
        Text(
            stringResource(R.string.ueber_datenschutz),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Jahresbezogene Urlaubswerte als eigene Fläche mit Jahreswechsler im Kopf. */
@Composable
private fun JahresWerte(state: EinstellungenUiState, vm: EinstellungenViewModel, onBearbeiten: (Dialog) -> Unit) {
    val jk = state.jahreskonfig
    val u = state.urlaub
    Flaeche(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::vorjahr) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = stringResource(R.string.url_vorjahr))
            }
            Text(
                stringResource(R.string.einst_jahr_titel, state.jahr),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).testTag("jahr_titel"),
            )
            IconButton(onClick = vm::folgejahr) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.url_folgejahr))
            }
        }
        Text(
            stringResource(R.string.einst_jahr_hinweis),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        )
        @Composable
        fun wert(manuell: Double?, berechnet: Double?): String = when {
            manuell != null -> stringResource(R.string.einst_wert_manuell, tageText(manuell))
            berechnet != null -> stringResource(R.string.einst_wert_automatisch, tageText(berechnet))
            else -> "–"
        }
        Zeile(stringResource(R.string.url_anspruch), wert(jk?.urlaubsanspruch, u?.anspruch)) { onBearbeiten(Dialog.JAHR_ANSPRUCH) }
        Trenner(einzug = 16.dp)
        Zeile(stringResource(R.string.url_uebertrag), wert(jk?.uebertragVorjahr, u?.uebertrag)) { onBearbeiten(Dialog.JAHR_UEBERTRAG) }
        Trenner(einzug = 16.dp)
        Zeile(
            stringResource(R.string.einr_bereits_genommen),
            stringResource(R.string.einst_genommen_wert, tageText(jk?.bereitsGenommen ?: 0.0)),
        ) { onBearbeiten(Dialog.JAHR_GENOMMEN) }
    }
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
fun RegionaleFeiertageSchalter(
    bundesland: Bundesland,
    regional: RegionaleFeiertage,
    eingerueckt: Boolean = false,
    onAendern: (RegionaleFeiertage) -> Unit,
) {
    if (bundesland == Bundesland.BAYERN) {
        Schalter(R.string.einst_mariae_himmelfahrt, R.string.einst_mariae_himmelfahrt_hinweis, regional.mariaeHimmelfahrtBayern, eingerueckt = eingerueckt) {
            onAendern(regional.copy(mariaeHimmelfahrtBayern = it))
        }
        Schalter(R.string.einst_augsburg, R.string.einst_augsburg_hinweis, regional.augsburgerFriedensfest, eingerueckt = eingerueckt) {
            onAendern(regional.copy(augsburgerFriedensfest = it))
        }
    }
    if (bundesland == Bundesland.SACHSEN || bundesland == Bundesland.THUERINGEN) {
        Schalter(R.string.einst_fronleichnam, R.string.einst_fronleichnam_hinweis, regional.fronleichnamSachsenThueringen, eingerueckt = eingerueckt) {
            onAendern(regional.copy(fronleichnamSachsenThueringen = it))
        }
    }
}

/* ---------- Bausteine der Einstellungsliste ---------- */

private val IconBreite = 24.dp

/** Abschnittsüberschrift plus Fläche, in der die Zeilen einer Gruppe liegen. */
@Composable
private fun Gruppe(titel: Int, inhalt: @Composable ColumnScope.() -> Unit) {
    Column {
        Abschnitt(stringResource(titel), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp))
        Flaeche(Modifier.fillMaxWidth()) { Column(Modifier.padding(vertical = 4.dp), content = inhalt) }
    }
}

/** Feine Trennlinie, bündig mit dem Text (nicht unter dem Icon). */
@Composable
private fun Trenner(einzug: androidx.compose.ui.unit.Dp = 56.dp) {
    HorizontalDivider(Modifier.padding(start = einzug), color = LocalZusatzFarben.current.flaecheRand)
}

/**
 * Eine Einstellung: Titel, aktueller Wert darunter, optional Icon links und Pfeil (führt zu
 * einer eigenen Seite) oder eigenes Element rechts. [eingerueckt] ordnet die Zeile der
 * vorherigen unter (kein Icon, Text bündig mit dem Titel darüber).
 */
// Wert und Icon stehen bewusst vor dem Modifier: so lesen sich die vielen Aufrufe positionell.
@Suppress("ModifierParameter")
@Composable
private fun Zeile(
    titel: String,
    wert: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    weiter: Boolean = false,
    akzent: Boolean = false,
    eingerueckt: Boolean = false,
    rechts: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val farbe = if (akzent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leitIcon(icon, eingerueckt, if (akzent) farbe else null),
        supportingContent = wert?.let { { Text(it) } },
        trailingContent = rechts ?: if (weiter) {
            { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else null,
    ) { Text(titel, color = farbe) }
}

@Composable
private fun Schalter(
    titel: Int,
    hinweis: Int?,
    wert: Boolean,
    icon: ImageVector? = null,
    eingerueckt: Boolean = false,
    onAendern: (Boolean) -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable { onAendern(!wert) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leitIcon(icon, eingerueckt, null),
        supportingContent = hinweis?.let { { Text(stringResource(it)) } },
        trailingContent = { Switch(wert, onCheckedChange = onAendern) },
    ) { Text(stringResource(titel)) }
}

private fun leitIcon(icon: ImageVector?, eingerueckt: Boolean, farbe: Color?): (@Composable () -> Unit)? = when {
    icon != null -> {
        { Icon(icon, contentDescription = null, tint = farbe ?: MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    eingerueckt -> {
        { Spacer(Modifier.size(IconBreite)) }
    }
    else -> null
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
