package de.dsadm.zeitkonto.ui.sicherung

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.data.backup.BackupQuelle
import de.dsadm.zeitkonto.data.backup.FehlerGrund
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
            FehlerGrund.ANMELDUNG -> R.string.sich_fehler_anmeldung
            FehlerGrund.SERVER -> R.string.sich_fehler_server
            FehlerGrund.DATEI -> R.string.sich_fehler_datei
            FehlerGrund.WEBDAV_PASSWORT -> R.string.sich_fehler_webdav_passwort
            FehlerGrund.SCHLUESSEL -> R.string.sich_fehler_schluessel
            FehlerGrund.KEIN_ZIEL -> R.string.sich_kein_ziel
            FehlerGrund.UNBEKANNT -> R.string.sich_fehler_unbekannt
        },
    )
    return info.detail?.let { "$text ($it)" } ?: text
}

private enum class SDialog { VERSIONEN, ZIEL_ENTFERNEN }

@Composable
fun SicherungScreen(state: SicherungUiState, vm: SicherungViewModel, onOrdnerWaehlen: () -> Unit, onImportWaehlen: () -> Unit = {}) {
    val k = state.konfig
    var dialog by rememberSaveable { mutableStateOf<SDialog?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        if (state.arbeitet) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.meldung?.let { Meldung(it, vm::meldungGelesen) }

        Ueberschrift(R.string.sich_abschnitt_ziel)
        ListItem(
            leadingContent = {
                Icon(if (k.zielTyp == ZielTyp.WEBDAV) Icons.Outlined.CloudUpload else Icons.Outlined.Folder, contentDescription = null)
            },
            supportingContent = {
                Text(
                    when {
                        !k.zielKonfiguriert -> stringResource(R.string.sich_kein_ziel)
                        k.zielTyp == ZielTyp.ORDNER -> stringResource(R.string.sich_ziel_ordner, k.ordnerName ?: k.ordnerUri.orEmpty())
                        else -> stringResource(R.string.sich_ziel_webdav, k.webdavUrl.orEmpty())
                    },
                )
            },
        ) { Text(stringResource(R.string.sich_ziel)) }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOrdnerWaehlen, modifier = Modifier.weight(1f).testTag("ordner")) { Text(stringResource(R.string.sich_ordner_waehlen)) }
            OutlinedButton(onClick = vm::webDavOeffnen, modifier = Modifier.weight(1f).testTag("webdav")) { Text(stringResource(R.string.sich_webdav)) }
        }
        Text(
            stringResource(R.string.sich_ordner_hinweis),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (k.zielKonfiguriert) {
            TextButton(onClick = { dialog = SDialog.ZIEL_ENTFERNEN }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.sich_ziel_entfernen))
            }
        }

        Ueberschrift(R.string.sich_abschnitt_automatisch)
        Schalter(R.string.sich_automatisch, R.string.sich_automatisch_hinweis, k.automatisch, vm::setzeAutomatisch)
        ListItem(
            modifier = Modifier.clickable { dialog = SDialog.VERSIONEN },
            supportingContent = { Text(pluralStringResource(R.plurals.sich_versionen_wert, k.versionen, k.versionen)) },
        ) { Text(stringResource(R.string.sich_versionen)) }
        Schalter(R.string.sich_verschluesseln, R.string.sich_verschluesseln_hinweis, k.verschluesselt) { an ->
            if (an) vm.verschluesselungDialog(true) else vm.verschluesselungEntfernen()
        }

        Ueberschrift(R.string.sich_abschnitt_status)
        ListItem(
            supportingContent = {
                Text(k.letzteSicherung?.let { Formatierung.zeitpunkt(it) } ?: stringResource(R.string.sich_noch_keine))
            },
        ) { Text(stringResource(R.string.sich_letzte)) }
        val fehler = k.letzterFehler
        if (fehler != null) {
            ListItem(
                supportingContent = {
                    Text(
                        listOfNotNull(k.letzterFehlerAm?.let { Formatierung.zeitpunkt(it) }, fehlerText(FehlerInfo.ausText(fehler))).joinToString(" · "),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
            ) { Text(stringResource(R.string.sich_letzter_fehler)) }
        }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::jetztSichern, enabled = k.zielKonfiguriert && !state.arbeitet, modifier = Modifier.weight(1f).testTag("jetzt_sichern")) {
                Text(stringResource(R.string.sich_jetzt))
            }
            OutlinedButton(onClick = vm::wiederherstellungOeffnen, enabled = !state.arbeitet, modifier = Modifier.weight(1f).testTag("wiederherstellen")) {
                Text(stringResource(R.string.sich_wiederherstellen))
            }
        }

        Ueberschrift(R.string.imp_abschnitt)
        Text(
            stringResource(R.string.imp_hinweis),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        OutlinedButton(
            onClick = onImportWaehlen,
            enabled = !state.arbeitet,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().testTag("fremd_import"),
        ) { Text(stringResource(R.string.imp_workinghours)) }

        Ueberschrift(R.string.sich_abschnitt_android)
        Schalter(R.string.sich_android_backup, R.string.sich_android_backup_hinweis, state.androidAutoBackup, vm::setzeAndroidAutoBackup)
    }

    when (dialog) {
        SDialog.VERSIONEN -> TextDialog(
            titel = stringResource(R.string.sich_versionen),
            wert = k.versionen.toString(),
            fehlertext = stringResource(R.string.sich_fehler_versionen),
            tastatur = KeyboardType.Number,
            onSpeichern = vm::setzeVersionen,
            onSchliessen = { dialog = null },
        )
        SDialog.ZIEL_ENTFERNEN -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.sich_ziel_entfernen)) },
            text = { Text(stringResource(R.string.sich_ziel_entfernen_text)) },
            confirmButton = { TextButton(onClick = { vm.zielEntfernen(); dialog = null }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.abbrechen)) } },
        )
        null -> Unit
    }
    state.webdav?.let { WebDavDialog(it, vm) }
    if (state.passwortDialog) VerschluesselungDialog(state.passwortFehler, vm)
    state.wiederherstellung?.let { WiederherstellungDialog(it, vm) }
    state.fremdImport?.let { FremdImportDialog(it, vm) }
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
        Modifier.fillMaxWidth().padding(16.dp).testTag("meldung"),
        colors = if (fehler) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer) else CardDefaults.cardColors(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f))
            TextButton(onClick = onGelesen) { Text(stringResource(R.string.ok)) }
        }
    }
}

@Composable
private fun WebDavDialog(f: WebDavFormular, vm: SicherungViewModel) {
    val passwort = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = vm::webDavSchliessen,
        title = { Text(stringResource(R.string.sich_webdav)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = f.url, onValueChange = { t -> vm.webDavAendern { it.copy(url = t) } },
                    label = { Text(stringResource(R.string.sich_webdav_url)) }, singleLine = true, isError = f.urlUngueltig,
                    supportingText = { Text(stringResource(if (f.urlUngueltig) R.string.sich_fehler_url else R.string.sich_webdav_url_hinweis)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth().testTag("webdav_url"),
                )
                OutlinedTextField(
                    value = f.benutzer, onValueChange = { t -> vm.webDavAendern { it.copy(benutzer = t) } },
                    label = { Text(stringResource(R.string.sich_webdav_benutzer)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                PasswortFeld(passwort, R.string.sich_webdav_passwort)
                if (f.unsicher) Text(stringResource(R.string.sich_webdav_unsicher), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.sich_webdav_keystore), style = MaterialTheme.typography.bodySmall)
                f.fehler?.let { Text(fehlerText(it), color = MaterialTheme.colorScheme.error) }
                if (f.testet) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.padding(4.dp))
                    Text(stringResource(R.string.sich_webdav_test))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.webDavSpeichern(passwort.text.toString()) }, enabled = !f.testet) { Text(stringResource(R.string.sich_webdav_speichern)) }
        },
        dismissButton = { TextButton(onClick = vm::webDavSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
}

@Composable
private fun VerschluesselungDialog(fehler: PasswortFehler?, vm: SicherungViewModel) {
    val pw = rememberTextFieldState()
    val pw2 = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = { vm.verschluesselungDialog(false) },
        title = { Text(stringResource(R.string.sich_verschluesseln)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sich_passwort_hinweis))
                PasswortFeld(pw, R.string.sich_passwort)
                PasswortFeld(pw2, R.string.sich_passwort_wiederholen)
                fehler?.let {
                    Text(
                        stringResource(if (it == PasswortFehler.ZU_KURZ) R.string.sich_fehler_passwort_kurz else R.string.sich_fehler_passwort_ungleich),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.verschluesselungEinrichten(pw.text.toString(), pw2.text.toString()) }) { Text(stringResource(R.string.speichern)) } },
        dismissButton = { TextButton(onClick = { vm.verschluesselungDialog(false) }) { Text(stringResource(R.string.abbrechen)) } },
    )
}

@Composable
private fun PasswortFeld(state: TextFieldState, label: Int) {
    OutlinedSecureTextField(state = state, label = { Text(stringResource(label)) }, modifier = Modifier.fillMaxWidth().testTag("passwort_$label"))
}

@Composable
private fun WiederherstellungDialog(w: Wiederherstellung, vm: SicherungViewModel) {
    val passwort = rememberTextFieldState()
    val vorschau = w.vorschau
    AlertDialog(
        onDismissRequest = vm::wiederherstellungSchliessen,
        title = { Text(stringResource(if (vorschau != null) R.string.sich_vorschau_titel else R.string.sich_wiederherstellen)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            Text(stringResource(R.string.sich_fehler_falsches_passwort), color = MaterialTheme.colorScheme.error)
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
                                    modifier = Modifier.clickable { vm.auswaehlen(e) }.testTag("backup_${e.name}"),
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
                vorschau != null -> TextButton(onClick = vm::wiederherstellen, modifier = Modifier.testTag("bestaetigen")) {
                    Text(stringResource(R.string.sich_wiederherstellen))
                }
                w.passwortNoetig -> TextButton(onClick = { vm.passwortEingeben(passwort.text.toString()) }) { Text(stringResource(R.string.ok)) }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = { if (w.auswahl != null) vm.auswahlZurueck() else vm.wiederherstellungSchliessen() }) {
                Text(stringResource(if (w.auswahl != null) R.string.zurueck else R.string.abbrechen))
            }
        },
    )
}

@Composable
private fun FremdImportDialog(z: FremdImportZustand, vm: SicherungViewModel) {
    val plan = z.plan
    AlertDialog(
        onDismissRequest = vm::fremdImportSchliessen,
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
                TextButton(onClick = vm::fremdImportBestaetigen, modifier = Modifier.testTag("import_bestaetigen")) {
                    Text(stringResource(R.string.imp_importieren))
                }
            }
        },
        dismissButton = { TextButton(onClick = vm::fremdImportSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
}

@Composable
private fun Ueberschrift(titel: Int) {
    Column {
        HorizontalDivider(Modifier.padding(top = 8.dp))
        Text(
            stringResource(titel),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun Schalter(titel: Int, hinweis: Int, wert: Boolean, onAendern: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onAendern(!wert) },
        supportingContent = { Text(stringResource(hinweis)) },
        trailingContent = { Switch(wert, onCheckedChange = onAendern) },
    ) { Text(stringResource(titel)) }
}
