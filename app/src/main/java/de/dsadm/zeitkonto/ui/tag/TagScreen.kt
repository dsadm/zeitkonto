package de.dsadm.zeitkonto.ui.tag

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Work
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitDialog
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.UhrzeitDialog
import de.dsadm.zeitkonto.ui.heute.HinweisKarte
import de.dsadm.zeitkonto.ui.common.Flaeche

@Composable
fun TagRoute(viewModel: TagViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TagScreen(state, viewModel)
}

@Composable
fun TagScreen(state: TagUiState, vm: TagViewModel) {
    if (state.laden) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("tagesliste"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Flaeche(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(Formatierung.datumLang(state.datum), style = MaterialTheme.typography.titleMedium)
                    state.feiertag?.let { Text(stringResource(R.string.heute_feiertag, stringResource(it.bezeichnung)), color = MaterialTheme.colorScheme.primary) }
                    Text(stringResource(R.string.zk_soll_ist, Formatierung.dauer(state.soll), Formatierung.dauer(state.ist)))
                    Text(
                        stringResource(R.string.heute_tagessaldo, Formatierung.dauer(state.saldo, vorzeichen = true)),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val az = state.arbeitszeit
                    if (az.pauseGesamt > java.time.Duration.ZERO || az.unterbrechungen > java.time.Duration.ZERO) {
                        val gesamt = Formatierung.dauer(az.pauseGestempelt + az.unterbrechungen + az.pauseAutomatisch)
                        Text(
                            if (az.pauseAutomatisch > java.time.Duration.ZERO) {
                                stringResource(R.string.tag_pausen, gesamt, Formatierung.dauer(az.pauseAutomatisch))
                            } else {
                                stringResource(R.string.heute_pause_info_ohne_auto, gesamt)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.vorStichtag) {
                        Text(stringResource(R.string.tag_vor_stichtag), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in state.warnungen) {
            item { HinweisKarte(stringResource(R.string.tag_warnung_hoechst)) }
        }
        if (TagesWarnung.OFFENE_BUCHUNG in state.warnungen) {
            item { HinweisKarte(stringResource(R.string.tag_warnung_offen)) }
        }
        item {
            ListItem(trailingContent = { Switch(state.homeoffice, onCheckedChange = vm::setzeHomeoffice) }) {
                Text(stringResource(R.string.heute_homeoffice))
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tag_buchungen), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.buchungNeu(BuchungsTyp.ARBEIT) }, modifier = Modifier.testTag("neu_arbeit")) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text(stringResource(R.string.buchung_arbeit))
                }
                TextButton(onClick = { vm.buchungNeu(BuchungsTyp.PAUSE) }) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text(stringResource(R.string.buchung_pause))
                }
            }
        }
        if (state.buchungen.isEmpty()) {
            item { Text(stringResource(R.string.heute_keine_buchungen), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(state.buchungen, key = { it.id }) { b ->
            val ende = b.ende?.let { Formatierung.uhrzeit(it) + if (b.endeFolgetag) " (+1)" else "" } ?: stringResource(R.string.tag_offen)
            ListItem(
                modifier = Modifier.clickable { vm.buchungBearbeiten(b.id) }.testTag("buchung_${b.id}"),
                leadingContent = { Icon(if (b.typ == BuchungsTyp.ARBEIT) Icons.Outlined.Work else Icons.Outlined.Coffee, contentDescription = null) },
                supportingContent = {
                    Text(listOfNotNull(stringResource(if (b.typ == BuchungsTyp.ARBEIT) R.string.buchung_arbeit else R.string.buchung_pause), b.notiz).joinToString(" · "))
                },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (b.ende != null) Text(Formatierung.dauer(b.dauer))
                        IconButton(onClick = { vm.buchungLoeschenAnfragen(b.id) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.loeschen))
                        }
                    }
                },
            ) { Text(stringResource(R.string.buchung_zeitraum, Formatierung.uhrzeit(b.beginn), ende)) }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.url_abwesenheiten), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::abwesenheitNeu, modifier = Modifier.testTag("neu_abwesenheit")) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text(stringResource(R.string.tag_abwesenheit_neu))
                }
            }
        }
        items(state.abwesenheiten, key = { it.abwesenheit.id }) { a ->
            val typ = stringResource(a.abwesenheit.typ.bezeichnung)
            ListItem(
                leadingContent = { Icon(Icons.Outlined.EventBusy, contentDescription = null) },
                supportingContent = {
                    val teile = listOfNotNull(
                        if (a.abwesenheit.umfang == Umfang.HALB) stringResource(R.string.umfang_halb) else null,
                        a.abwesenheit.stunden?.let { Formatierung.dauer(it) },
                        if (!a.gewertet) stringResource(R.string.tag_nicht_gewertet) else null,
                        a.abwesenheit.notiz,
                    )
                    if (teile.isNotEmpty()) Text(teile.joinToString(" · "))
                },
                trailingContent = {
                    IconButton(onClick = { vm.abwesenheitLoeschenAnfragen(a.abwesenheit) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.loeschen))
                    }
                },
            ) { Text(typ) }
        }
    }

    state.editor?.let { BuchungEditorDialog(it, vm) }
    state.formular?.let { AbwesenheitDialog(it, vm::formularAendern, vm::formularSpeichern, vm::formularSchliessen) }
    state.loeschen?.let {
        AlertDialog(
            onDismissRequest = vm::loeschenAbbrechen,
            title = { Text(stringResource(R.string.tag_loeschen_titel)) },
            text = { Text(stringResource(R.string.tag_loeschen_text)) },
            confirmButton = { TextButton(onClick = vm::loeschenBestaetigen, modifier = Modifier.testTag("loeschen_ok")) { Text(stringResource(R.string.loeschen)) } },
            dismissButton = { TextButton(onClick = vm::loeschenAbbrechen) { Text(stringResource(R.string.abbrechen)) } },
        )
    }
}

private enum class ZeitFeld { BEGINN, ENDE }

@Composable
private fun BuchungEditorDialog(e: BuchungEditor, vm: TagViewModel) {
    var zeitWahl by rememberSaveable { mutableStateOf<ZeitFeld?>(null) }
    AlertDialog(
        onDismissRequest = vm::editorSchliessen,
        title = {
            Text(
                stringResource(
                    when {
                        e.id == null && e.typ == BuchungsTyp.ARBEIT -> R.string.tag_neue_arbeit
                        e.id == null -> R.string.tag_neue_pause
                        else -> R.string.tag_buchung_bearbeiten
                    },
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { zeitWahl = ZeitFeld.BEGINN }, modifier = Modifier.fillMaxWidth().testTag("beginn")) {
                    Text(stringResource(R.string.tag_beginn, Formatierung.uhrzeit(e.beginn)))
                }
                OutlinedButton(onClick = { zeitWahl = ZeitFeld.ENDE }, modifier = Modifier.fillMaxWidth().testTag("ende")) {
                    val text = e.ende?.let { Formatierung.uhrzeit(it) + if (e.endeFolgetag) " " + stringResource(R.string.tag_folgetag) else "" }
                        ?: stringResource(R.string.tag_offen)
                    Text(stringResource(R.string.tag_ende, text))
                }
                if (e.offenErlaubt && e.ende != null) {
                    TextButton(onClick = { vm.editorAendern { it.copy(ende = null) } }) { Text(stringResource(R.string.tag_offen_lassen)) }
                }
                OutlinedTextField(
                    value = e.notiz,
                    onValueChange = { t -> vm.editorAendern { it.copy(notiz = t) } },
                    label = { Text(stringResource(R.string.abw_notiz)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                e.fehler?.let {
                    Text(
                        stringResource(
                            when (it) {
                                EditorFehler.ENDE_FEHLT -> R.string.fehler_ende_fehlt
                                EditorFehler.ENDE_GLEICH_BEGINN -> R.string.fehler_ende_gleich
                                EditorFehler.BEREITS_OFFEN -> R.string.fehler_bereits_offen
                            },
                        ),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (e.endeFolgetag) {
                    Text(stringResource(R.string.tag_hinweis_mitternacht), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::editorSpeichern, modifier = Modifier.testTag("editor_speichern")) { Text(stringResource(R.string.speichern)) } },
        dismissButton = { TextButton(onClick = vm::editorSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
    when (zeitWahl) {
        ZeitFeld.BEGINN -> UhrzeitDialog(stringResource(R.string.tag_beginn_titel), e.beginn, { t ->
            vm.editorAendern { it.copy(beginn = t) }
            zeitWahl = null
        }, { zeitWahl = null })
        ZeitFeld.ENDE -> UhrzeitDialog(stringResource(R.string.tag_ende_titel), e.ende ?: e.beginn, { t ->
            vm.editorAendern { it.copy(ende = t) }
            zeitWahl = null
        }, { zeitWahl = null })
        null -> Unit
    }
}
