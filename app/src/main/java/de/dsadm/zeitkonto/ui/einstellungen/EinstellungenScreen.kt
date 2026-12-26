package de.dsadm.zeitkonto.ui.einstellungen

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import de.dsadm.zeitkonto.erinnerung.benachrichtigungenBlockiert
import de.dsadm.zeitkonto.erinnerung.benachrichtigungsEinstellungen
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Language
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
import androidx.compose.runtime.remember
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
import de.dsadm.zeitkonto.domain.rechner.Stempeln
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Wortmarke
import de.dsadm.zeitkonto.ui.common.Gruppe
import de.dsadm.zeitkonto.ui.common.Schalter
import de.dsadm.zeitkonto.ui.common.SchalterZeile
import de.dsadm.zeitkonto.ui.common.Fusszeile
import de.dsadm.zeitkonto.ui.common.VollbildDialog
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.ZielTyp
import de.dsadm.zeitkonto.ui.common.Trenner
import de.dsadm.zeitkonto.ui.common.Zeile
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.AuswahlDialog
import de.dsadm.zeitkonto.ui.common.DatumDialog
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.ModellEingabe
import de.dsadm.zeitkonto.ui.common.TextDialog
import de.dsadm.zeitkonto.ui.common.WochentagAuswahl
import de.dsadm.zeitkonto.ui.common.wochentagKurz
import de.dsadm.zeitkonto.ui.sperre.LocalAuthentifizierer
import de.dsadm.zeitkonto.ui.sperre.displaysperreEinrichten
import de.dsadm.zeitkonto.ui.sperre.sperreVerfuegbar
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import de.dsadm.zeitkonto.ui.common.fehlerAnsage

/** Welcher Bearbeitungsdialog offen ist (reiner UI-Zustand). */
internal enum class Dialog {
    BUNDESLAND, SONDERTAG, PAUSENSTUFEN, MAX_ARBEITSZEIT, STICHTAG, STARTSALDO, OBERGRENZE,
    URLAUBSANSPRUCH, EINTRITT, VERFALL, VORLAUF,
}

@Composable
fun EinstellungenRoute(
    onSicherung: () -> Unit = {},
    onExport: () -> Unit = {},
    onAnleitung: () -> Unit = {},
    viewModel: EinstellungenViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Ob Erinnerungen ankommen: geprüft beim Öffnen, nach der Berechtigungsabfrage und bei jeder Rückkehr
    var blockiert by remember { mutableStateOf(benachrichtigungenBlockiert(context)) }
    // Displaysperre fehlte: nach der Rückkehr aus den Android-Einstellungen neu prüfen
    var sperreFehlt by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        blockiert = benachrichtigungenBlockiert(context)
        if (sperreFehlt && sperreVerfuegbar(context)) sperreFehlt = false
        onPauseOrDispose {}
    }
    val berechtigung = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        blockiert = benachrichtigungenBlockiert(context)
    }
    val auth = LocalAuthentifizierer.current
    val scope = rememberCoroutineScope()
    val sperreTitel = stringResource(R.string.sperre_einschalten_prompt)
    EinstellungenScreen(
        state = state,
        aktionen = viewModel,
        sperreNichtVerfuegbar = sperreFehlt,
        onDisplaysperreEinrichten = { displaysperreEinrichten(context) },
        benachrichtigungenBlockiert = blockiert,
        onBenachrichtigungenErlauben = { context.startActivity(benachrichtigungsEinstellungen(context)) },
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
        onEintragErinnerungAn = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) berechtigung.launch(Manifest.permission.POST_NOTIFICATIONS)
            viewModel.setzeEintragErinnerungAktiv(true)
        },
        onSicherung = onSicherung,
        onExport = onExport,
        onAnleitung = onAnleitung,
    )
}

/**
 * Einstellungen auf einer Seite: oben das Arbeitsprofil als Satz (Werte antippbar), dann was man
 * öfter braucht (Daten, Erinnerung und Schutz, Sprache). Selten Geändertes liegt zugeklappt in der
 * Grundeinrichtung.
 */
@Composable
fun EinstellungenScreen(
    state: EinstellungenUiState,
    aktionen: EinstellungenAktionen,
    onErinnerungAn: () -> Unit,
    onEintragErinnerungAn: () -> Unit = { aktionen.setzeEintragErinnerungAktiv(true) },
    onSicherung: () -> Unit = {},
    onExport: () -> Unit = {},
    onAnleitung: () -> Unit = {},
    onAppSperre: (Boolean) -> Unit = aktionen::setzeAppSperre,
    sperreNichtVerfuegbar: Boolean = false,
    onDisplaysperreEinrichten: () -> Unit = {},
    /** Benachrichtigungen aus oder Kanal stumm: Erinnerungen zeigen dann den Hinweis statt ihres Zustands. */
    benachrichtigungenBlockiert: Boolean = false,
    onBenachrichtigungenErlauben: () -> Unit = {},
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
        ProfilKarte(e, state, onDialog = { dialog = it }, onNeuesModell = aktionen::neuesModell)

        Gruppe(R.string.einst_abschnitt_daten) {
            val (sicherungStand, sicherungFehler) = sicherungZustand(state.sicherung)
            Zeile(
                stringResource(R.string.einst_sicherung), sicherungStand, Icons.Outlined.Backup,
                Modifier.testTag("zur_sicherung"), weiter = true,
                wertFarbe = if (sicherungFehler) MaterialTheme.colorScheme.error else Color.Unspecified,
                onClick = onSicherung,
            )
            Trenner()
            Zeile(
                stringResource(R.string.einst_export), icon = Icons.Outlined.Description,
                modifier = Modifier.testTag("zum_export"), weiter = true, onClick = onExport,
            )
        }

        Gruppe(R.string.einst_abschnitt_benachrichtigung) {
            val aus = stringResource(R.string.einst_aus)
            val blockiertText = stringResource(R.string.einst_benachrichtigungen_blockiert)
            val fehlerFarbe = MaterialTheme.colorScheme.error
            // Eingeschaltet, aber Benachrichtigungen blockiert: Hinweis statt Zustand, Tippen führt zu den Android-Einstellungen
            if (state.app.erinnerungAktiv && benachrichtigungenBlockiert) {
                SchalterZeile(
                    R.string.einst_erinnerung, blockiertText, true, Icons.Outlined.NotificationsActive, Modifier.testTag("erinnerung"),
                    zustandFarbe = fehlerFarbe,
                    onAendern = { an -> if (!an) aktionen.setzeErinnerungAktiv(false) },
                    onClick = onBenachrichtigungenErlauben,
                )
            } else {
                // Zeitpunkt: so lange, wie eine Arbeitsbuchung offen sein darf (Höchstarbeitszeit plus Puffer)
                val nach = state.einstellungen?.let { Formatierung.dauer(Stempeln.grenze(it)) }
                Schalter(
                    R.string.einst_erinnerung,
                    if (state.app.erinnerungAktiv && nach != null) stringResource(R.string.einst_erinnerung_nach, nach) else aus,
                    state.app.erinnerungAktiv, Icons.Outlined.NotificationsActive,
                ) { an -> if (an) onErinnerungAn() else aktionen.setzeErinnerungAktiv(false) }
            }
            Trenner()
            if (state.app.eintragErinnerungAktiv && benachrichtigungenBlockiert) {
                SchalterZeile(
                    R.string.einst_eintrag_erinnerung, blockiertText, true, Icons.Outlined.EventBusy, Modifier.testTag("eintrag_erinnerung"),
                    zustandFarbe = fehlerFarbe,
                    onAendern = { an -> if (!an) aktionen.setzeEintragErinnerungAktiv(false) },
                    onClick = onBenachrichtigungenErlauben,
                )
            } else {
                Schalter(
                    R.string.einst_eintrag_erinnerung,
                    if (state.app.eintragErinnerungAktiv) stringResource(R.string.einst_eintrag_erinnerung_hinweis) else aus,
                    state.app.eintragErinnerungAktiv, Icons.Outlined.EventBusy,
                ) { an -> if (an) onEintragErinnerungAn() else aktionen.setzeEintragErinnerungAktiv(false) }
            }
            Trenner()
            Schalter(
                R.string.einst_app_sperre,
                if (state.app.appSperre) stringResource(R.string.einst_app_sperre_kurz) else aus,
                state.app.appSperre, Icons.Outlined.Fingerprint, onAendern = onAppSperre,
            )
            if (sperreNichtVerfuegbar && !state.app.appSperre) {
                Column(Modifier.padding(start = 56.dp, end = 16.dp, bottom = 4.dp)) {
                    Text(
                        stringResource(R.string.einst_app_sperre_fehlt),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fehlerAnsage(),
                    )
                    TextButton(onClick = onDisplaysperreEinrichten, modifier = Modifier.testTag("displaysperre_einrichten")) {
                        Text(stringResource(R.string.sperre_displaysperre_einrichten))
                    }
                }
            }
            // Eigene App-Sprache gibt es ab Android 13; die Auswahl übernimmt die Systemseite.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val context = LocalContext.current
                Trenner()
                Zeile(
                    stringResource(R.string.einst_sprache),
                    Formatierung.locale.let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.titlecase(it) } },
                    Icons.Outlined.Language, Modifier.testTag("zur_sprache"), weiter = true,
                ) {
                    context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }
            }
            Fusszeile(stringResource(R.string.einst_allgemein_fuss))
        }

        var grundOffen by rememberSaveable { mutableStateOf(false) }
        Grundeinrichtung(grundOffen, onUmschalten = { grundOffen = !grundOffen }) {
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
                    modifier = Modifier.testTag("neues_modell"), onClick = aktionen::neuesModell,
                )
            }

            Gruppe(R.string.einst_abschnitt_pausen) {
                Schalter(
                    R.string.einst_pausenautomatik,
                    stringResource(if (e.pausenRegel.aktiv) R.string.zustand_an else R.string.einst_aus),
                    e.pausenRegel.aktiv, Icons.Outlined.Coffee, onAendern = aktionen::setzePausenautomatik,
                )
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
                    stringResource(R.string.profil_stunden, Formatierung.dauer(e.maxTagesarbeitszeit)),
                    Icons.Outlined.Timer,
                    Modifier.testTag("max_arbeitszeit"),
                ) { dialog = Dialog.MAX_ARBEITSZEIT }
                Fusszeile(stringResource(R.string.einst_fuss_pausen))
            }

            Gruppe(R.string.einst_abschnitt_zeitkonto) {
                Zeile(
                    stringResource(R.string.einst_obergrenze),
                    e.saldoObergrenze?.let { stringResource(R.string.einst_obergrenze_wert, Formatierung.dauer(it)) } ?: stringResource(R.string.einst_aus),
                    Icons.Outlined.Speed,
                ) { dialog = Dialog.OBERGRENZE }
            }

            Gruppe(R.string.einst_abschnitt_urlaub) {
                Zeile(
                    stringResource(R.string.einst_eintritt),
                    e.eintrittsdatum?.let(Formatierung::datum) ?: stringResource(R.string.einst_eintritt_leer),
                    Icons.Outlined.PersonAdd,
                    rechts = if (e.eintrittsdatum != null) {
                        {
                            IconButton(onClick = { aktionen.setzeEintritt(null) }) {
                                Icon(Icons.Outlined.Clear, contentDescription = stringResource(R.string.einst_eintritt_entfernen))
                            }
                        }
                    } else null,
                ) { dialog = Dialog.EINTRITT }
                Trenner()
                Zeile(
                    stringResource(R.string.einst_vorlauf),
                    pluralStringResource(R.plurals.einst_vorlauf_wert, e.verfallHinweisVorlaufTage, e.verfallHinweisVorlaufTage),
                    Icons.Outlined.Notifications,
                ) { dialog = Dialog.VORLAUF }
                Fusszeile(stringResource(R.string.einst_urlaub_fuss))
            }

            Gruppe(R.string.einst_abschnitt_feiertage) {
                Zeile(stringResource(R.string.einst_sondertag), stringResource(e.sondertagregel.bezeichnung), Icons.Outlined.Celebration) {
                    dialog = Dialog.SONDERTAG
                }
                RegionaleFeiertageSchalter(e.bundesland, e.regionaleFeiertage, eingerueckt = true, onAendern = aktionen::setzeRegional)
                regionaleFeiertageHinweis(e.bundesland)?.let { Fusszeile(it) }
            }
        }

        Ueber(onAnleitung)
    }

    state.modellFormular?.let { f ->
        ModellDialog(f, aktionen)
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
                    TextButton(onClick = { aktionen.modellLoeschen(id); loeschenId = null }, modifier = Modifier.testTag("modell_loeschen_ok")) {
                        Text(stringResource(R.string.loeschen))
                    }
                },
                dismissButton = { TextButton(onClick = { loeschenId = null }) { Text(stringResource(R.string.abbrechen)) } },
            )
        }
    }
    EinstellungenDialog(dialog, e, state, aktionen) { dialog = null }
}

/**
 * Stand der Sicherung als Untertitel: Ziel und letzte Sicherung, ohne Ziel der Hinweis darauf.
 * Das zweite Feld sagt, ob der Text als Fehler gefärbt wird.
 */
@Composable
private fun sicherungZustand(k: SicherungKonfig): Pair<String, Boolean> {
    if (!k.zielKonfiguriert) return stringResource(R.string.sich_kein_ziel) to true
    if (k.letzterFehler != null) return stringResource(R.string.einst_sicherung_fehler) to true
    val ziel = stringResource(if (k.zielTyp == ZielTyp.ORDNER) R.string.einst_ziel_ordner else R.string.einst_ziel_webdav)
    val text = k.letzteSicherung?.let { stringResource(R.string.einst_sicherung_status, ziel, Formatierung.zeitpunkt(it)) }
        ?: stringResource(R.string.einst_sicherung_status_keine, ziel)
    return text to false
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
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.a11y_modell_loeschen, ab))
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
internal fun verteilung(stunden: Map<DayOfWeek, Duration>): String {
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
internal fun tageText(wert: Double): String =
    pluralStringResource(R.plurals.tage_wert, Formatierung.pluralAnzahl(wert), Formatierung.tage(wert))

/**
 * „Über Zeitkonto“: Logo mit Wortmarke, Version, ein Augenzwinkern, Anleitung und wer die App gebaut hat.
 * Darunter die Hinweise zu Datenschutz und Zweck.
 */
@Composable
private fun Ueber(onAnleitung: () -> Unit) {
    val uri = LocalUriHandler.current
    Gruppe(R.string.ueber_titel) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(colorResource(R.color.ic_launcher_background)),
            ) {
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Wortmarke(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onSurface, hoehe = 20.dp, modifier = Modifier.padding(bottom = 4.dp))
                Text(
                    stringResource(R.string.ueber_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.ueber_spruch),
                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("ueber_spruch"),
                )
            }
        }
        Trenner()
        Zeile(
            stringResource(R.string.menue_anleitung), stringResource(R.string.anleitung_titel), Icons.AutoMirrored.Outlined.MenuBook,
            Modifier.testTag("zur_anleitung"), weiter = true, onClick = onAnleitung,
        )
        Trenner()
        Zeile(
            stringResource(R.string.ueber_entwickler), stringResource(R.string.ueber_quellcode), Icons.Outlined.Code,
            Modifier.testTag("zum_repo"),
            rechts = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        ) { uri.openUri(REPO_URL) }
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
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

private const val REPO_URL = "https://github.com/dsadm/zeitkonto"

@Composable
private fun EinstellungenDialog(
    dialog: Dialog?,
    e: Einstellungen,
    state: EinstellungenUiState,
    aktionen: EinstellungenAktionen,
    schliessen: () -> Unit,
) {
    val fehlerStunden = stringResource(R.string.fehler_stunden)
    val fehlerTage = stringResource(R.string.fehler_tage)
    when (dialog) {
        null -> Unit
        Dialog.BUNDESLAND -> AuswahlDialog(
            stringResource(R.string.einst_bundesland), Bundesland.entries, e.bundesland, { stringResource(it.bezeichnung) },
            { aktionen.setzeBundesland(it); schliessen() }, schliessen,
        )
        Dialog.SONDERTAG -> AuswahlDialog(
            stringResource(R.string.einst_sondertag), Sondertagregel.entries, e.sondertagregel, { stringResource(it.bezeichnung) },
            { aktionen.setzeSondertagregel(it); schliessen() }, schliessen,
        )
        Dialog.PAUSENSTUFEN -> PausenstufenDialog(e, aktionen, schliessen)
        Dialog.MAX_ARBEITSZEIT -> TextDialog(
            stringResource(R.string.einst_max_arbeitszeit), Formatierung.dauerEingabe(e.maxTagesarbeitszeit),
            fehlertext = fehlerStunden, tastatur = KeyboardType.Text, onSpeichern = aktionen::setzeMaxArbeitszeit, onSchliessen = schliessen,
        )
        Dialog.STICHTAG -> DatumDialog(e.stichtag, { aktionen.setzeStichtag(it); schliessen() }, schliessen)
        Dialog.STARTSALDO -> TextDialog(
            stringResource(R.string.einr_startsaldo), Formatierung.dauerEingabe(e.startsaldo),
            hinweis = stringResource(R.string.einr_startsaldo_hinweis), fehlertext = stringResource(R.string.fehler_saldo),
            onSpeichern = aktionen::setzeStartsaldo, onSchliessen = schliessen,
        )
        Dialog.OBERGRENZE -> TextDialog(
            stringResource(R.string.einst_obergrenze), e.saldoObergrenze?.let(Formatierung::dauerEingabe).orEmpty(),
            hinweis = stringResource(R.string.einst_obergrenze_hinweis), fehlertext = fehlerStunden,
            onSpeichern = aktionen::setzeObergrenze, onSchliessen = schliessen,
        )
        Dialog.URLAUBSANSPRUCH -> TextDialog(
            stringResource(R.string.einr_urlaubsanspruch), Formatierung.tageEingabe(e.urlaubsanspruchJahr),
            hinweis = stringResource(R.string.einr_urlaubsanspruch_hinweis), fehlertext = fehlerTage, tastatur = KeyboardType.Decimal,
            onSpeichern = aktionen::setzeUrlaubsanspruch, onSchliessen = schliessen,
        )
        Dialog.EINTRITT -> DatumDialog(e.eintrittsdatum ?: e.stichtag, { aktionen.setzeEintritt(it); schliessen() }, schliessen)
        Dialog.VERFALL -> DatumDialog(
            e.verfallResturlaub.atYear(state.jahr.coerceAtLeast(1)), { aktionen.setzeVerfall(it); schliessen() }, schliessen,
        )
        Dialog.VORLAUF -> TextDialog(
            stringResource(R.string.einst_vorlauf), e.verfallHinweisVorlaufTage.toString(),
            fehlertext = stringResource(R.string.fehler_zahl), tastatur = KeyboardType.Number,
            onSpeichern = aktionen::setzeVorlauf, onSchliessen = schliessen,
        )
    }
}


@Composable
private fun PausenstufenDialog(e: Einstellungen, aktionen: EinstellungenAktionen, schliessen: () -> Unit) {
    val stufen = e.pausenRegel.stufen.sortedBy { it.abMehrAls }
    var ab1 by rememberSaveable { mutableStateOf(Formatierung.dauerEingabe(stufen[0].abMehrAls)) }
    var p1 by rememberSaveable { mutableStateOf(stufen[0].mindestpause.toMinutes().toString()) }
    var ab2 by rememberSaveable { mutableStateOf(Formatierung.dauerEingabe(stufen[1].abMehrAls)) }
    var p2 by rememberSaveable { mutableStateOf(stufen[1].mindestpause.toMinutes().toString()) }
    var fehler by rememberSaveable { mutableStateOf(false) }
    val anfang = remember(stufen) {
        listOf(
            Formatierung.dauerEingabe(stufen[0].abMehrAls), stufen[0].mindestpause.toMinutes().toString(),
            Formatierung.dauerEingabe(stufen[1].abMehrAls), stufen[1].mindestpause.toMinutes().toString(),
        )
    }
    VollbildDialog(
        titel = stringResource(R.string.einst_pausenstufen),
        onSchliessen = schliessen,
        onSpeichern = { if (aktionen.setzePausenstufen(ab1, p1, ab2, p2)) schliessen() else fehler = true },
        geaendert = listOf(ab1, p1, ab2, p2) != anfang,
        speichernTag = "pausenstufen_speichern",
    ) {
        Text(
            stringResource(R.string.einst_pausenstufen_hinweis),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Feld(ab1, R.string.einst_stufe_ab, Modifier.weight(1f)) { ab1 = it; fehler = false }
            Feld(p1, R.string.einst_stufe_minuten, Modifier.weight(1f), KeyboardType.Number) { p1 = it; fehler = false }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Feld(ab2, R.string.einst_stufe_ab, Modifier.weight(1f)) { ab2 = it; fehler = false }
            Feld(p2, R.string.einst_stufe_minuten, Modifier.weight(1f), KeyboardType.Number) { p2 = it; fehler = false }
        }
        if (fehler) Text(stringResource(R.string.fehler_pausenstufen), color = MaterialTheme.colorScheme.error, modifier = Modifier.fehlerAnsage())
    }
}

@Composable
private fun ModellDialog(f: ModellFormular, aktionen: EinstellungenAktionen) {
    var datumWahl by rememberSaveable { mutableStateOf(false) }
    VollbildDialog(
        titel = stringResource(R.string.einst_modell_neu),
        onSchliessen = aktionen::modellFormularSchliessen,
        onSpeichern = aktionen::modellSpeichern,
        geaendert = f.geaendert,
        speichernTag = "modell_speichern",
    ) {
        OutlinedButton(onClick = { datumWahl = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.einst_modell_gueltig_ab, Formatierung.datum(f.gueltigAb)))
        }
        Text(
            stringResource(R.string.einst_modell_hinweis),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ModellEingabeFelder(f.eingabe, f.fehler) { neu -> aktionen.modellFormularAendern { it.copy(eingabe = neu) } }
        if (f.datumBelegt) Text(stringResource(R.string.fehler_modell_datum), color = MaterialTheme.colorScheme.error, modifier = Modifier.fehlerAnsage())
    }
    if (datumWahl) {
        DatumDialog(
            f.gueltigAb,
            { d -> aktionen.modellFormularAendern { it.copy(gueltigAb = d) }; datumWahl = false },
            { datumWahl = false },
        )
    }
}

/** Arbeitstage + Wochenstunden bzw. Stunden je Tag. */
@Composable
fun ModellEingabeFelder(eingabe: ModellEingabe, fehler: Boolean, onAendern: (ModellEingabe) -> Unit) {
    Text(stringResource(R.string.einr_arbeitstage), style = MaterialTheme.typography.labelLarge)
    WochentagAuswahl(eingabe.arbeitstage, { onAendern(eingabe.mitArbeitstag(it)) })
    Row(
        Modifier.toggleable(value = eingabe.individuell, role = Role.Switch, onValueChange = { onAendern(eingabe.mitIndividuell(it)) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.einr_individuell), modifier = Modifier.weight(1f))
        Switch(eingabe.individuell, onCheckedChange = null)
    }
    if (!eingabe.individuell) {
        Feld(eingabe.wochenstundenText, R.string.einr_wochenstunden, Modifier.fillMaxWidth(), fehler = fehler, fehlertext = R.string.fehler_modell) {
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
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    // Bei Stunden je Tag betrifft der Fehler mehrere Felder: dann gemeinsam darunter
    if (fehler && eingabe.individuell) {
        Text(stringResource(R.string.fehler_modell), color = MaterialTheme.colorScheme.error, modifier = Modifier.fehlerAnsage())
    }
}

/** Schalter für regionale Feiertage – nur die für das Bundesland relevanten; Untertitel ist der Zustand. */
@Composable
fun RegionaleFeiertageSchalter(
    bundesland: Bundesland,
    regional: RegionaleFeiertage,
    eingerueckt: Boolean = false,
    onAendern: (RegionaleFeiertage) -> Unit,
) {
    @Composable
    fun zustand(frei: Boolean) = stringResource(if (frei) R.string.regional_arbeitsfrei else R.string.regional_arbeitstag)
    if (bundesland == Bundesland.BAYERN) {
        Schalter(R.string.einst_mariae_himmelfahrt, zustand(regional.mariaeHimmelfahrtBayern), regional.mariaeHimmelfahrtBayern, eingerueckt = eingerueckt) {
            onAendern(regional.copy(mariaeHimmelfahrtBayern = it))
        }
        Schalter(R.string.einst_augsburg, zustand(regional.augsburgerFriedensfest), regional.augsburgerFriedensfest, eingerueckt = eingerueckt) {
            onAendern(regional.copy(augsburgerFriedensfest = it))
        }
    }
    if (bundesland == Bundesland.SACHSEN || bundesland == Bundesland.THUERINGEN) {
        Schalter(R.string.einst_fronleichnam, zustand(regional.fronleichnamSachsenThueringen), regional.fronleichnamSachsenThueringen, eingerueckt = eingerueckt) {
            onAendern(regional.copy(fronleichnamSachsenThueringen = it))
        }
    }
}

/** Wo die regionalen Feiertage gelten – als Erklärung unter den Schaltern; `null` ohne regionale Feiertage. */
@Composable
fun regionaleFeiertageHinweis(bundesland: Bundesland): String? = when (bundesland) {
    Bundesland.BAYERN -> stringResource(R.string.regional_fuss_bayern)
    Bundesland.SACHSEN, Bundesland.THUERINGEN -> stringResource(R.string.regional_fuss_fronleichnam)
    else -> null
}

@Composable
private fun Feld(
    wert: String,
    label: Int,
    modifier: Modifier,
    tastatur: KeyboardType = KeyboardType.Text,
    fehler: Boolean = false,
    /** Fehlertext direkt unter dem Feld (nur wenn [fehler]). */
    fehlertext: Int? = null,
    onAendern: (String) -> Unit,
) {
    OutlinedTextField(
        value = wert,
        onValueChange = onAendern,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = fehler,
        supportingText = if (fehler && fehlertext != null) {
            { Text(stringResource(fehlertext), Modifier.fehlerAnsage()) }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = tastatur),
        modifier = modifier,
    )
}
