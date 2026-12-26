package de.dsadm.zeitkonto.ui.tag

import de.dsadm.zeitkonto.ui.common.vorgelesenAls
import de.dsadm.zeitkonto.ui.common.mitGesprochenemFolgetag
import androidx.compose.foundation.clickable
import java.time.Duration
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import de.dsadm.zeitkonto.ui.common.Kennzahl
import de.dsadm.zeitkonto.ui.common.Abschnitt
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.outlined.Home
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.dsadm.zeitkonto.ui.common.fehlerAnsage
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitDialog
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.Schalter
import de.dsadm.zeitkonto.ui.common.UhrzeitDialog
import de.dsadm.zeitkonto.ui.common.VollbildDialog
import de.dsadm.zeitkonto.ui.heute.HinweisKarte
import de.dsadm.zeitkonto.ui.common.Flaeche

@Composable
fun TagRoute(viewModel: TagViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TagScreen(state, viewModel)
}

@Composable
fun TagScreen(state: TagUiState, aktionen: TagAktionen) {
    if (state.laden) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("tagesliste"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { TagesKarte(state, aktionen::setzeHomeoffice) }
        if (TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in state.warnungen) {
            item { HinweisKarte(stringResource(R.string.tag_warnung_hoechst)) }
        }
        if (TagesWarnung.OFFENE_BUCHUNG in state.warnungen) {
            item { HinweisKarte(stringResource(R.string.tag_warnung_offen)) }
        }

        // Buchungen: wie auf „Heute“ eine Fläche mit Trennlinien; Tippen öffnet den Editor (dort auch Löschen)
        item {
            AbschnittMitAktionen(stringResource(R.string.tag_buchungen)) {
                val arbeitNeu = stringResource(R.string.a11y_arbeit_hinzufuegen)
                val pauseNeu = stringResource(R.string.a11y_pause_hinzufuegen)
                TextButton(
                    onClick = { aktionen.buchungNeu(BuchungsTyp.ARBEIT) },
                    modifier = Modifier.semantics { contentDescription = arbeitNeu }.testTag("neu_arbeit"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.buchung_arbeit), modifier = Modifier.padding(start = 4.dp))
                }
                TextButton(
                    onClick = { aktionen.buchungNeu(BuchungsTyp.PAUSE) },
                    modifier = Modifier.semantics { contentDescription = pauseNeu }.testTag("neu_pause"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.buchung_pause), modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        item {
            Flaeche(Modifier.fillMaxWidth()) {
                if (state.buchungen.isEmpty()) {
                    LeerText(stringResource(R.string.tag_keine_buchungen))
                }
                state.buchungen.forEachIndexed { i, b ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    BuchungsZeile(b) { aktionen.buchungBearbeiten(b.id) }
                }
            }
        }

        item {
            AbschnittMitAktionen(stringResource(R.string.url_abwesenheiten)) {
                val abwesenheitNeu = stringResource(R.string.a11y_abwesenheit_eintragen)
                TextButton(
                    onClick = aktionen::abwesenheitNeu,
                    modifier = Modifier.semantics { contentDescription = abwesenheitNeu }.testTag("neu_abwesenheit"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.tag_abwesenheit_neu), modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        item {
            Flaeche(Modifier.fillMaxWidth()) {
                if (state.abwesenheiten.isEmpty()) {
                    LeerText(stringResource(R.string.tag_keine_abwesenheit))
                }
                state.abwesenheiten.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AbwesenheitsZeile(a) { aktionen.abwesenheitLoeschenAnfragen(a.abwesenheit) }
                }
            }
        }
    }

    state.editor?.let { BuchungEditorDialog(it, aktionen) }
    state.formular?.let { AbwesenheitDialog(it, aktionen::formularAendern, aktionen::formularSpeichern, aktionen::formularSchliessen) }
    state.loeschen?.let {
        AlertDialog(
            onDismissRequest = aktionen::loeschenAbbrechen,
            title = { Text(stringResource(R.string.tag_loeschen_titel)) },
            text = { Text(stringResource(R.string.tag_loeschen_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (it is Loeschanfrage.Buchung) aktionen.editorSchliessen()
                        aktionen.loeschenBestaetigen()
                    },
                    modifier = Modifier.testTag("loeschen_ok"),
                ) { Text(stringResource(R.string.loeschen)) }
            },
            dismissButton = {
                TextButton(onClick = aktionen::loeschenAbbrechen, modifier = Modifier.testTag("loeschen_abbrechen")) {
                    Text(stringResource(R.string.abbrechen))
                }
            },
        )
    }
}

private enum class ZeitFeld { BEGINN, ENDE }

@Composable
private fun BuchungEditorDialog(e: BuchungEditor, aktionen: TagAktionen) {
    var zeitWahl by rememberSaveable { mutableStateOf<ZeitFeld?>(null) }
    VollbildDialog(
        titel = stringResource(
            when {
                e.id == null && e.typ == BuchungsTyp.ARBEIT -> R.string.tag_neue_arbeit
                e.id == null -> R.string.tag_neue_pause
                else -> R.string.tag_buchung_bearbeiten
            },
        ),
        onSchliessen = aktionen::editorSchliessen,
        onSpeichern = aktionen::editorSpeichern,
        geaendert = e.geaendert,
        speichernTag = "editor_speichern",
        speichernAktiv = !e.speichert,
    ) {
        OutlinedButton(onClick = { zeitWahl = ZeitFeld.BEGINN }, modifier = Modifier.fillMaxWidth().testTag("beginn")) {
            val text = Formatierung.uhrzeit(e.beginn) + if (e.beginnFolgetag) " " + stringResource(R.string.tag_folgetag) else ""
            Text(stringResource(R.string.tag_beginn, text))
        }
        if (e.beginnFolgetagWaehlbar) {
            Box(Modifier.testTag("beginn_folgetag")) {
                Schalter(R.string.tag_beginn_folgetag, R.string.tag_beginn_folgetag_hinweis, e.beginnFolgetag) { an ->
                    aktionen.editorAendern { it.copy(beginnFolgetag = an) }
                }
            }
        }
        OutlinedButton(onClick = { zeitWahl = ZeitFeld.ENDE }, modifier = Modifier.fillMaxWidth().testTag("ende")) {
            val text = e.ende?.let { Formatierung.uhrzeit(it) + if (e.endeFolgetag) " " + stringResource(R.string.tag_folgetag) else "" }
                ?: stringResource(R.string.tag_offen)
            Text(stringResource(R.string.tag_ende, text))
        }
        if (e.offenErlaubt && e.ende != null) {
            TextButton(onClick = { aktionen.editorAendern { it.copy(ende = null) } }) { Text(stringResource(R.string.tag_offen_lassen)) }
        }
        OutlinedTextField(
            value = e.notiz,
            onValueChange = { t -> aktionen.editorAendern { it.copy(notiz = t) } },
            label = { Text(stringResource(R.string.abw_notiz)) },
            modifier = Modifier.fillMaxWidth(),
        )
        e.fehler?.let {
            Text(
                stringResource(
                    when (it) {
                        EditorFehler.ENDE_FEHLT -> R.string.fehler_ende_fehlt
                        EditorFehler.ENDE_GLEICH_BEGINN -> R.string.fehler_ende_gleich
                        EditorFehler.ENDE_VOR_BEGINN -> R.string.fehler_ende_vor_beginn
                        EditorFehler.BEREITS_OFFEN -> R.string.fehler_bereits_offen
                    },
                ),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fehlerAnsage(),
            )
        }
        if (e.endeFolgetag) {
            Text(stringResource(R.string.tag_hinweis_mitternacht), style = MaterialTheme.typography.bodySmall)
        }
        // Löschen sitzt hier statt als Papierkorb an jeder Zeile – mit Rückfrage
        e.id?.let { id ->
            TextButton(
                // Der Editor bleibt offen, bis die Rückfrage bestätigt ist – Abbrechen verliert keine Eingaben
                onClick = { aktionen.buchungLoeschenAnfragen(id) },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("editor_loeschen"),
            ) {
                Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.tag_buchung_loeschen), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
    when (zeitWahl) {
        ZeitFeld.BEGINN -> UhrzeitDialog(stringResource(R.string.tag_beginn_titel), e.beginn, { t ->
            aktionen.editorAendern { it.copy(beginn = t) }
            zeitWahl = null
        }, { zeitWahl = null })
        ZeitFeld.ENDE -> UhrzeitDialog(stringResource(R.string.tag_ende_titel), e.ende ?: e.beginn, { t ->
            aktionen.editorAendern { it.copy(ende = t) }
            zeitWahl = null
        }, { zeitWahl = null })
        null -> Unit
    }
}

/** Kopf wie auf „Heute“: Ist groß, Soll daneben, darunter Tagessaldo und Pause; Homeoffice als Chip. */
@Composable
private fun TagesKarte(state: TagUiState, onHomeoffice: (Boolean) -> Unit) {
    val farben = MaterialTheme.colorScheme
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Formatierung.datumLang(state.datum),
                    style = MaterialTheme.typography.labelLarge,
                    color = farben.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = state.homeoffice,
                    onClick = { onHomeoffice(!state.homeoffice) },
                    label = { Text(stringResource(R.string.heute_homeoffice)) },
                    leadingIcon = { Icon(Icons.Outlined.Home, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                    modifier = Modifier.testTag("homeoffice"),
                )
            }
            state.feiertag?.let {
                Text(stringResource(R.string.heute_feiertag, stringResource(it.bezeichnung)), style = MaterialTheme.typography.bodyMedium, color = farben.primary)
            }
            state.abwesenheiten.firstOrNull { it.gewertet }?.let {
                Text(stringResource(it.abwesenheit.typ.bezeichnung), style = MaterialTheme.typography.bodyMedium, color = farben.primary)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Formatierung.dauer(state.ist), style = MaterialTheme.typography.displayMedium, modifier = Modifier.testTag("ist"))
                Text(
                    stringResource(R.string.heute_ist_von_soll, Formatierung.dauer(state.soll)),
                    style = MaterialTheme.typography.titleMedium,
                    color = farben.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp, bottom = 8.dp),
                )
            }
            if (state.vorStichtag) {
                Text(stringResource(R.string.tag_vor_stichtag), style = MaterialTheme.typography.bodySmall, color = farben.onSurfaceVariant)
            } else {
                val az = state.arbeitszeit
                val pause = az.pauseGestempelt + az.unterbrechungen + az.pauseAutomatisch
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    // Wie auf Heute: solange der Tag läuft, ist ein Minus die Restzeit, keine Wertung
                    if (state.laeuftNoch && state.saldo.isNegative) {
                        Kennzahl(
                            stringResource(R.string.heute_noch_offen_label),
                            Formatierung.dauer(state.saldo.negated()),
                            Modifier.weight(1f).testTag("noch_offen"),
                        )
                    } else {
                        Kennzahl(
                            stringResource(R.string.heute_tagessaldo_label),
                            Formatierung.dauer(state.saldo, vorzeichen = true),
                            Modifier.weight(1f).testTag("saldo"),
                            farbe = saldoFarbe(state.saldo),
                        )
                    }
                    if (pause > Duration.ZERO) {
                        Kennzahl(
                            stringResource(R.string.tag_pause_label),
                            if (az.pauseAutomatisch > Duration.ZERO) {
                                stringResource(R.string.tag_pause_wert_auto, Formatierung.dauer(pause), Formatierung.dauer(az.pauseAutomatisch))
                            } else {
                                Formatierung.dauer(pause)
                            },
                            Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** Abschnittsüberschrift mit Aktionen rechts (z. B. „+ Arbeit“, „+ Pause“). */
@Composable
private fun AbschnittMitAktionen(titel: String, aktionen: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Abschnitt(titel, Modifier.weight(1f).padding(bottom = 10.dp))
        aktionen()
    }
}

@Composable
private fun LeerText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
}

@Composable
private fun BuchungsZeile(b: TagBuchung, onClick: () -> Unit) {
    val beginn = Formatierung.uhrzeit(b.beginn) + if (b.beginnFolgetag) " (+1)" else ""
    val ende = b.ende?.let { Formatierung.uhrzeit(it) + if (b.endeFolgetag) " (+1)" else "" } ?: stringResource(R.string.tag_offen)
    val typ = stringResource(if (b.typ == BuchungsTyp.ARBEIT) R.string.buchung_arbeit else R.string.buchung_pause)
    val zeitraum = stringResource(R.string.buchung_zeitraum, beginn, ende)
    val vorlesetext = mitGesprochenemFolgetag(zeitraum)
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.tag_buchung_bearbeiten), onClick = onClick)
            .testTag("buchung_${b.id}")
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (b.typ == BuchungsTyp.ARBEIT) Icons.Outlined.Work else Icons.Outlined.Coffee,
            contentDescription = null,
            tint = if (b.ende == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(zeitraum, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.vorgelesenAls(zeitraum, vorlesetext))
            Text(
                listOfNotNull(typ, b.notiz).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (b.ende != null) Text(Formatierung.dauer(b.dauer), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun AbwesenheitsZeile(a: TagAbwesenheit, onLoeschen: () -> Unit) {
    val teile = listOfNotNull(
        if (a.abwesenheit.umfang == Umfang.HALB) stringResource(R.string.umfang_halb) else null,
        a.abwesenheit.stunden?.let { Formatierung.dauer(it) },
        if (!a.gewertet) stringResource(R.string.tag_nicht_gewertet) else null,
        a.abwesenheit.notiz,
    )
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.EventBusy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).padding(start = 16.dp, top = 8.dp, bottom = 8.dp)) {
            Text(stringResource(a.abwesenheit.typ.bezeichnung), style = MaterialTheme.typography.bodyLarge)
            if (teile.isNotEmpty()) {
                Text(teile.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onLoeschen) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.a11y_loeschen, stringResource(a.abwesenheit.typ.bezeichnung)),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
