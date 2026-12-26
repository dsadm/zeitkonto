package de.dsadm.zeitkonto.ui.sicherung

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import de.dsadm.zeitkonto.ui.theme.AbschnittStil
import de.dsadm.zeitkonto.ui.common.Zeile
import de.dsadm.zeitkonto.ui.common.Trenner
import de.dsadm.zeitkonto.ui.common.Schalter
import de.dsadm.zeitkonto.ui.common.Gruppe
import de.dsadm.zeitkonto.ui.common.Flaeche
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import de.dsadm.zeitkonto.ui.common.Fusszeile
import de.dsadm.zeitkonto.ui.common.VollbildDialog
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.ui.common.fehlerAnsage
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.data.backup.BackupQuelle
import de.dsadm.zeitkonto.data.backup.FehlerGrund
import de.dsadm.zeitkonto.data.backup.Heimnetz
import de.dsadm.zeitkonto.data.backup.FehlerInfo
import de.dsadm.zeitkonto.data.backup.ZielTyp
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.TextDialog

@Composable
fun SicherungRoute(viewModel: SicherungViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ordnerWahl = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::ordnerGewaehlt)
    }
    val importWahl = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::fremdImportGewaehlt)
    }
    SicherungScreen(
        state, viewModel,
        onOrdnerWaehlen = { ordnerWahl.launch(null) },
        onImportWaehlen = { importWahl.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
    )
}

@Composable
fun fehlerText(info: FehlerInfo): String {
    val text = stringResource(
        when (info.grund) {
            FehlerGrund.KEIN_ZUGRIFF -> R.string.sich_fehler_kein_zugriff
            FehlerGrund.NICHT_ERREICHBAR -> R.string.sich_fehler_nicht_erreichbar
            FehlerGrund.ZERTIFIKAT -> R.string.sich_fehler_zertifikat
            FehlerGrund.ANMELDUNG -> R.string.sich_fehler_anmeldung
            FehlerGrund.SERVER -> R.string.sich_fehler_server
            FehlerGrund.DATEI -> R.string.sich_fehler_datei
            FehlerGrund.WEBDAV_PASSWORT -> R.string.sich_fehler_webdav_passwort
            FehlerGrund.SCHLUESSEL -> R.string.sich_fehler_schluessel
            FehlerGrund.KEIN_ZIEL -> R.string.sich_kein_ziel
            FehlerGrund.UNSICHER -> R.string.sich_fehler_unsicher
            FehlerGrund.ZU_GROSS -> R.string.sich_fehler_zu_gross
            FehlerGrund.PASSWORT_NOETIG -> R.string.sich_passwort_noetig
            FehlerGrund.FALSCHES_PASSWORT -> R.string.sich_fehler_falsches_passwort
            FehlerGrund.NEUERE_VERSION -> R.string.sich_fehler_neuere_version
            FehlerGrund.UNBEKANNT -> R.string.sich_fehler_unbekannt
            FehlerGrund.HEIMNETZ -> R.string.sich_fehler_heimnetz
        },
    )
    return info.detail?.let { "$text ($it)" } ?: text
}

private enum class SDialog { VERSIONEN, ZIEL_ENTFERNEN, VERSCHLUESSELUNG_AUS }

@Composable
fun SicherungScreen(state: SicherungUiState, aktionen: SicherungAktionen, onOrdnerWaehlen: () -> Unit, onImportWaehlen: () -> Unit = {}) {
    // Bis die Einstellungen gelesen sind, nichts zeigen – sonst stünde kurz „kein Ziel“ da
    if (state.laden) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val k = state.konfig
    val aus = stringResource(R.string.einst_aus)
    val an = stringResource(R.string.zustand_an)
    var dialog by rememberSaveable { mutableStateOf<SDialog?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.arbeitet) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.meldung?.let { Meldung(it, aktionen::meldungGelesen) }

        // Das Wichtigste zuerst: Stand der Sicherung und die beiden Hauptaktionen
        StatusKarte(state, onSichern = aktionen::jetztSichern, onWiederherstellen = aktionen::wiederherstellungOeffnen)

        Gruppe(R.string.sich_abschnitt_ziel) {
            Zeile(
                stringResource(R.string.sich_ordner_waehlen),
                if (k.zielTyp == ZielTyp.ORDNER && k.zielKonfiguriert) stringResource(R.string.sich_aktiv, k.ordnerName ?: k.ordnerUri.orEmpty())
                else stringResource(R.string.sich_ordner_kurz),
                Icons.Outlined.Folder,
                Modifier.testTag("ordner"),
                rechts = { if (k.zielTyp == ZielTyp.ORDNER && k.zielKonfiguriert) AktivHaken() },
                onClick = onOrdnerWaehlen,
            )
            Trenner()
            Zeile(
                stringResource(R.string.sich_webdav),
                if (k.zielTyp == ZielTyp.WEBDAV && k.zielKonfiguriert) stringResource(R.string.sich_aktiv, k.webdavUrl.orEmpty())
                else stringResource(R.string.sich_webdav_kurz),
                Icons.Outlined.CloudUpload,
                Modifier.testTag("webdav"),
                rechts = { if (k.zielTyp == ZielTyp.WEBDAV && k.zielKonfiguriert) AktivHaken() },
                onClick = aktionen::webDavOeffnen,
            )
            if (k.zielKonfiguriert) {
                Trenner()
                Zeile(stringResource(R.string.sich_ziel_entfernen), icon = Icons.Outlined.LinkOff, onClick = { dialog = SDialog.ZIEL_ENTFERNEN })
            }
        }

        Gruppe(R.string.sich_abschnitt_automatisch) {
            Schalter(
                R.string.sich_automatisch, if (k.automatisch) stringResource(R.string.sich_automatisch_an) else aus, k.automatisch,
                Icons.Outlined.Schedule, onAendern = aktionen::setzeAutomatisch,
            )
            Trenner()
            Zeile(
                stringResource(R.string.sich_versionen),
                pluralStringResource(R.plurals.sich_versionen_wert, k.versionen, k.versionen),
                eingerueckt = true,
                onClick = { dialog = SDialog.VERSIONEN },
            )
            Trenner()
            Schalter(R.string.sich_verschluesseln, if (k.verschluesselt) an else aus, k.verschluesselt, Icons.Outlined.Lock) { ein ->
                if (ein) aktionen.verschluesselungDialog(true) else dialog = SDialog.VERSCHLUESSELUNG_AUS
            }
            Fusszeile(stringResource(R.string.sich_fuss_automatisch))
        }

        Gruppe(R.string.imp_abschnitt) {
            Zeile(
                stringResource(R.string.imp_workinghours),
                icon = Icons.Outlined.FileOpen,
                modifier = Modifier.testTag("fremd_import"),
                weiter = true,
                aktiv = !state.arbeitet,
                onClick = onImportWaehlen,
            )
            Fusszeile(stringResource(R.string.imp_hinweis))
        }

        Gruppe(R.string.sich_abschnitt_android) {
            Schalter(
                R.string.sich_android_backup, if (state.androidAutoBackup) an else aus, state.androidAutoBackup,
                Icons.Outlined.PhoneAndroid, onAendern = aktionen::setzeAndroidAutoBackup,
            )
            Fusszeile(stringResource(R.string.sich_fuss_android))
        }
    }

    when (dialog) {
        SDialog.VERSIONEN -> TextDialog(
            titel = stringResource(R.string.sich_versionen),
            wert = k.versionen.toString(),
            fehlertext = stringResource(R.string.sich_fehler_versionen),
            tastatur = KeyboardType.Number,
            onSpeichern = aktionen::setzeVersionen,
            onSchliessen = { dialog = null },
        )
        SDialog.ZIEL_ENTFERNEN -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.sich_ziel_entfernen)) },
            text = { Text(stringResource(R.string.sich_ziel_entfernen_text)) },
            confirmButton = { TextButton(onClick = { aktionen.zielEntfernen(); dialog = null }) { Text(stringResource(R.string.sich_ziel_entfernen_ok)) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.abbrechen)) } },
        )
        SDialog.VERSCHLUESSELUNG_AUS -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.sich_verschluesselung_aus_titel)) },
            text = { Text(stringResource(R.string.sich_verschluesselung_aus_text)) },
            confirmButton = {
                TextButton(onClick = { aktionen.verschluesselungEntfernen(); dialog = null }, modifier = Modifier.testTag("verschluesselung_aus_ok")) {
                    Text(stringResource(R.string.sich_verschluesselung_aus_ok))
                }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.abbrechen)) } },
        )
        null -> Unit
    }
    state.webdav?.let { WebDavDialog(it, k, aktionen) }
    if (state.passwortDialog) VerschluesselungDialog(state.passwortFehler, aktionen)
    state.wiederherstellung?.let { WiederherstellungDialog(it, aktionen) }
    state.fremdImport?.let { FremdImportDialog(it, aktionen) }
}

@Composable
private fun Meldung(m: SicherungMeldung, onGelesen: () -> Unit) {
    val (text, fehler) = when (m) {
        is SicherungMeldung.Gesichert -> stringResource(R.string.sich_meldung_gesichert, m.name) to false
        SicherungMeldung.Unveraendert -> stringResource(R.string.sich_meldung_unveraendert) to false
        SicherungMeldung.KeinZiel -> stringResource(R.string.sich_kein_ziel) to true
        SicherungMeldung.Wiederhergestellt -> stringResource(R.string.sich_meldung_wiederhergestellt) to false
        SicherungMeldung.VerschluesselungAktiv -> stringResource(R.string.sich_meldung_verschluesselt) to false
        is SicherungMeldung.Importiert -> pluralStringResource(R.plurals.imp_meldung, m.anzahl, m.anzahl) to false
        is SicherungMeldung.Fehler -> fehlerText(m.info) to true
    }
    Card(
        Modifier.fillMaxWidth().testTag("meldung").fehlerAnsage(),
        shape = MaterialTheme.shapes.large,
        colors = if (fehler) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)
        } else {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
        },
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (fehler) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 12.dp))
            TextButton(onClick = onGelesen) { Text(stringResource(R.string.ok)) }
        }
    }
}

@Composable
private fun WebDavDialog(f: WebDavFormular, k: SicherungKonfig, aktionen: SicherungAktionen) {
    // Passwörter bewusst nicht saveable: sie landen so nie im gesicherten Zustand der Activity
    val passwort = remember { TextFieldState() }
    // Vollbild statt AlertDialog: drei Felder und Hinweise brauchen Platz, und Tippen daneben verwirft nichts
    VollbildDialog(
        titel = stringResource(R.string.sich_webdav),
        onSchliessen = aktionen::webDavSchliessen,
        onSpeichern = { aktionen.webDavSpeichern(passwort.text.toString()) },
        geaendert = f.url != k.webdavUrl.orEmpty() || f.benutzer != k.webdavBenutzer.orEmpty() || passwort.text.isNotEmpty(),
        speichernTag = "webdav_speichern",
        speichernAktiv = !f.testet,
    ) {
        OutlinedTextField(
            value = f.url, onValueChange = { t -> aktionen.webDavAendern { it.copy(url = t) } },
            label = { Text(stringResource(R.string.sich_webdav_url)) }, singleLine = true, isError = f.urlUngueltig,
            supportingText = {
                if (f.urlUngueltig) Text(stringResource(R.string.sich_fehler_url), Modifier.fehlerAnsage()) else Text(stringResource(R.string.sich_webdav_url_hinweis))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().testTag("webdav_url"),
        )
        OutlinedTextField(
            value = f.benutzer, onValueChange = { t -> aktionen.webDavAendern { it.copy(benutzer = t) } },
            label = { Text(stringResource(R.string.sich_webdav_benutzer)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        PasswortFeld(passwort, R.string.sich_webdav_passwort)
        Text(stringResource(R.string.sich_webdav_keystore), style = MaterialTheme.typography.bodySmall)
        f.fehler?.let { Text(fehlerText(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.fehlerAnsage()) }
        if (f.fehler?.grund == FehlerGrund.HEIMNETZ && !f.testet) HeimnetzErlauben(onErlaubt = { aktionen.webDavSpeichern(passwort.text.toString()) })
        if (f.testet) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.padding(4.dp))
            Text(stringResource(R.string.sich_webdav_test))
        }
    }
}

/**
 * Erfragt die Heimnetz-Berechtigung ([Heimnetz]) und wiederholt danach den Vorgang ([onErlaubt]).
 * Nach einer Ablehnung fragt Android oft nicht mehr nach – dann führt der Knopf in die App-Einstellungen.
 */
@Composable
private fun HeimnetzErlauben(onErlaubt: () -> Unit) {
    val context = LocalContext.current
    var abgelehnt by rememberSaveable { mutableStateOf(false) }
    val anfrage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { erlaubt ->
        if (erlaubt) onErlaubt() else abgelehnt = true
    }
    if (!abgelehnt) {
        Button(onClick = { anfrage.launch(Heimnetz.BERECHTIGUNG) }, modifier = Modifier.testTag("heimnetz_erlauben")) {
            Text(stringResource(R.string.sich_heimnetz_erlauben))
        }
    } else {
        OutlinedButton(
            onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            },
            modifier = Modifier.testTag("heimnetz_einstellungen"),
        ) { Text(stringResource(R.string.sich_heimnetz_einstellungen)) }
    }
}

@Composable
private fun VerschluesselungDialog(fehler: PasswortFehler?, aktionen: SicherungAktionen) {
    val pw = remember { TextFieldState() }
    val pw2 = remember { TextFieldState() }
    AlertDialog(
        onDismissRequest = { aktionen.verschluesselungDialog(false) },
        title = { Text(stringResource(R.string.sich_verschluesseln)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sich_passwort_hinweis))
                PasswortFeld(pw, R.string.sich_passwort)
                PasswortFeld(pw2, R.string.sich_passwort_wiederholen)
                fehler?.let {
                    Text(
                        stringResource(if (it == PasswortFehler.ZU_KURZ) R.string.sich_fehler_passwort_kurz else R.string.sich_fehler_passwort_ungleich),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fehlerAnsage(),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { aktionen.verschluesselungEinrichten(pw.text.toString(), pw2.text.toString()) }) { Text(stringResource(R.string.speichern)) } },
        dismissButton = { TextButton(onClick = { aktionen.verschluesselungDialog(false) }) { Text(stringResource(R.string.abbrechen)) } },
    )
}

@Composable
private fun PasswortFeld(state: TextFieldState, label: Int) {
    OutlinedSecureTextField(state = state, label = { Text(stringResource(label)) }, modifier = Modifier.fillMaxWidth().testTag("passwort_$label"))
}

@Composable
private fun WiederherstellungDialog(w: Wiederherstellung, aktionen: SicherungAktionen) {
    val passwort = remember { TextFieldState() }
    val vorschau = w.vorschau
    AlertDialog(
        onDismissRequest = aktionen::wiederherstellungSchliessen,
        title = { Text(stringResource(if (vorschau != null) R.string.sich_vorschau_titel else R.string.sich_wiederherstellen)) },
        text = {
            // Die Liste scrollt selbst; Vorschau und Passwort scrollen als Ganzes (Tastatur, große Schrift)
            val scrollen = if (vorschau != null || w.passwortNoetig) Modifier.verticalScroll(rememberScrollState()) else Modifier
            Column(scrollen, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    w.laedt -> CircularProgressIndicator()
                    vorschau != null -> {
                        Text(stringResource(R.string.sich_vorschau_erstellt, Formatierung.zeitpunkt(vorschau.erstelltAm), vorschau.geraetName))
                        Text(
                            pluralStringResource(R.plurals.sich_vorschau_buchungen, vorschau.anzahlBuchungen, vorschau.anzahlBuchungen) + ", " +
                                pluralStringResource(R.plurals.sich_vorschau_abwesenheiten, vorschau.anzahlAbwesenheiten, vorschau.anzahlAbwesenheiten),
                        )
                        if (vorschau.von != null && vorschau.bis != null) {
                            Text(stringResource(R.string.sich_vorschau_zeitraum, Formatierung.zeitraum(vorschau.von, vorschau.bis)))
                        }
                        Text(stringResource(R.string.sich_vorschau_version, vorschau.appVersion, vorschau.schemaVersion), style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Text(stringResource(R.string.sich_vorschau_warnung), color = MaterialTheme.colorScheme.error)
                    }
                    w.passwortNoetig -> {
                        Text(stringResource(R.string.sich_passwort_noetig))
                        PasswortFeld(passwort, R.string.sich_passwort)
                        if (w.fehler == VorschauFehler.FALSCHES_PASSWORT) {
                            Text(stringResource(R.string.sich_fehler_falsches_passwort), color = MaterialTheme.colorScheme.error, modifier = Modifier.fehlerAnsage())
                        }
                    }
                    else -> {
                        w.fehler?.let {
                            Text(
                                stringResource(if (it == VorschauFehler.NEUERE_VERSION) R.string.sich_fehler_neuere_version else R.string.sich_fehler_unlesbar),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        w.listeFehler?.let { Text(fehlerText(it), color = MaterialTheme.colorScheme.error) }
                        val liste = w.liste.orEmpty()
                        if (liste.isEmpty()) Text(stringResource(R.string.sich_keine_backups))
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            items(liste, key = { "${it.quelle}/${it.name}" }) { e ->
                                ListItem(
                                    modifier = Modifier.clickable { aktionen.auswaehlen(e) }.testTag("backup_${e.name}"),
                                    leadingContent = {
                                        Icon(if (e.quelle == BackupQuelle.LOKAL) Icons.Outlined.PhoneAndroid else Icons.Outlined.Restore, contentDescription = null)
                                    },
                                    supportingContent = {
                                        Text(
                                            listOfNotNull(
                                                e.geraet,
                                                stringResource(if (e.quelle == BackupQuelle.LOKAL) R.string.sich_quelle_lokal else R.string.sich_quelle_ziel),
                                            ).joinToString(" · "),
                                        )
                                    },
                                ) { Text(e.erstelltAm?.let { Formatierung.zeitpunkt(it) } ?: e.name) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                vorschau != null -> TextButton(onClick = aktionen::wiederherstellen, modifier = Modifier.testTag("bestaetigen")) {
                    Text(stringResource(R.string.sich_wiederherstellen))
                }
                w.passwortNoetig -> TextButton(onClick = { aktionen.passwortEingeben(passwort.text.toString()) }) { Text(stringResource(R.string.ok)) }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = { if (w.auswahl != null) aktionen.auswahlZurueck() else aktionen.wiederherstellungSchliessen() }) {
                Text(stringResource(if (w.auswahl != null) R.string.zurueck else R.string.abbrechen))
            }
        },
    )
}

@Composable
private fun FremdImportDialog(z: FremdImportZustand, aktionen: SicherungAktionen) {
    val plan = z.plan
    AlertDialog(
        onDismissRequest = aktionen::fremdImportSchliessen,
        title = { Text(stringResource(R.string.imp_workinghours)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    z.laedt -> CircularProgressIndicator()
                    plan == null -> Text(stringResource(R.string.imp_unlesbar), color = MaterialTheme.colorScheme.error)
                    else -> {
                        Text(pluralStringResource(R.plurals.imp_neu, plan.neu.size, plan.neu.size), style = MaterialTheme.typography.titleSmall)
                        val von = plan.von
                        val bis = plan.bis
                        if (von != null && bis != null) {
                            Text(stringResource(R.string.sich_vorschau_zeitraum, Formatierung.zeitraum(von, bis)))
                        }
                        if (plan.vorhanden > 0) Text(pluralStringResource(R.plurals.imp_vorhanden, plan.vorhanden, plan.vorhanden))
                        if (plan.ueberschneidungen.isNotEmpty()) {
                            val tage = plan.ueberschneidungen.take(5).joinToString(", ") { Formatierung.datum(it) } +
                                if (plan.ueberschneidungen.size > 5) ", …" else ""
                            Text(
                                pluralStringResource(R.plurals.imp_ueberschneidung, plan.ueberschneidungen.size, plan.ueberschneidungen.size, tage),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (plan.ungueltig > 0) {
                            Text(pluralStringResource(R.plurals.imp_ungueltig, plan.ungueltig, plan.ungueltig), color = MaterialTheme.colorScheme.error)
                        }
                        if (plan.ueberMitternacht > 0) {
                            Text(pluralStringResource(R.plurals.imp_mitternacht, plan.ueberMitternacht, plan.ueberMitternacht))
                        }
                        val stichtag = plan.stichtag
                        if (stichtag != null && plan.vorStichtag > 0) {
                            Text(
                                pluralStringResource(R.plurals.imp_vor_stichtag, plan.vorStichtag, plan.vorStichtag, Formatierung.datum(stichtag)),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        HorizontalDivider()
                        Text(stringResource(R.string.imp_hinweis_abwesenheit), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.imp_hinweis_kopie), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (plan != null && plan.neu.isNotEmpty()) {
                TextButton(onClick = aktionen::fremdImportBestaetigen, modifier = Modifier.testTag("import_bestaetigen")) {
                    Text(stringResource(R.string.imp_importieren))
                }
            }
        },
        dismissButton = { TextButton(onClick = aktionen::fremdImportSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
}

@Composable
private fun AktivHaken() {
    Icon(Icons.Outlined.CheckCircle, contentDescription = stringResource(R.string.sich_aktiv_kurz), tint = MaterialTheme.colorScheme.primary)
}

/** Kopf der Seite: wann zuletzt gesichert, wohin, ob es Probleme gab – und die Hauptaktionen. */
@Composable
private fun StatusKarte(state: SicherungUiState, onSichern: () -> Unit, onWiederherstellen: () -> Unit) {
    val k = state.konfig
    val farben = MaterialTheme.colorScheme
    val fehler = k.letzterFehler
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.sich_letzte).let(Formatierung::gross), style = AbschnittStil, color = farben.onSurfaceVariant)
            Text(
                k.letzteSicherung?.let { Formatierung.zeitpunkt(it) } ?: stringResource(R.string.sich_noch_keine_lang),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testTag("letzte_sicherung"),
            )
            Text(
                when {
                    !k.zielKonfiguriert -> stringResource(R.string.sich_kein_ziel)
                    k.zielTyp == ZielTyp.ORDNER -> stringResource(R.string.sich_ziel_ordner, k.ordnerName ?: k.ordnerUri.orEmpty())
                    else -> stringResource(R.string.sich_ziel_webdav, k.webdavUrl.orEmpty())
                } + if (k.zielKonfiguriert && k.verschluesselt) " · " + stringResource(R.string.sich_verschluesselt_kurz) else "",
                style = MaterialTheme.typography.bodyMedium,
                color = if (k.zielKonfiguriert) farben.onSurfaceVariant else farben.error,
            )
            if (fehler != null) {
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = farben.error, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                    Text(
                        stringResource(
                            R.string.sich_fehler_zeile,
                            k.letzterFehlerAm?.let { Formatierung.zeitpunkt(it) }.orEmpty(),
                            fehlerText(FehlerInfo.ausText(fehler)),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = farben.error,
                        modifier = Modifier.padding(start = 6.dp).testTag("letzter_fehler"),
                    )
                }
                if (FehlerInfo.ausText(fehler).grund == FehlerGrund.HEIMNETZ && !state.arbeitet) HeimnetzErlauben(onErlaubt = onSichern)
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSichern, enabled = k.zielKonfiguriert && !state.arbeitet, modifier = Modifier.weight(1f).testTag("jetzt_sichern")) {
                    Text(stringResource(R.string.sich_jetzt))
                }
                OutlinedButton(onClick = onWiederherstellen, enabled = !state.arbeitet, modifier = Modifier.weight(1f).testTag("wiederherstellen")) {
                    Text(stringResource(R.string.sich_wiederherstellen))
                }
            }
        }
    }
}
