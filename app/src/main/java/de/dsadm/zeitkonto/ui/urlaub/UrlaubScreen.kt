package de.dsadm.zeitkonto.ui.urlaub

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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitDialog
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.heute.HinweisKarte
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.blaetternWischen

@Composable
fun UrlaubRoute(viewModel: UrlaubViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    UrlaubScreen(
        state = state,
        aktionen = UrlaubAktionen(
            vorjahr = viewModel::vorjahr,
            folgejahr = viewModel::folgejahr,
            eintragen = { viewModel.abwesenheitEintragen() },
            formularAendern = viewModel::formularAendern,
            formularSpeichern = viewModel::formularSpeichern,
            formularSchliessen = viewModel::formularSchliessen,
            loeschenAnfragen = viewModel::loeschenAnfragen,
            loeschenBestaetigen = viewModel::loeschenBestaetigen,
            loeschenAbbrechen = viewModel::loeschenAbbrechen,
        ),
    )
}

data class UrlaubAktionen(
    val vorjahr: () -> Unit = {},
    val folgejahr: () -> Unit = {},
    val eintragen: () -> Unit = {},
    val formularAendern: ((AbwesenheitFormular) -> AbwesenheitFormular) -> Unit = {},
    val formularSpeichern: () -> Unit = {},
    val formularSchliessen: () -> Unit = {},
    val loeschenAnfragen: (AbwesenheitsBlock) -> Unit = {},
    val loeschenBestaetigen: () -> Unit = {},
    val loeschenAbbrechen: () -> Unit = {},
)

@Composable
fun UrlaubScreen(state: UrlaubUiState, aktionen: UrlaubAktionen, modifier: Modifier = Modifier) {
    val konto = state.konto
    if (state.laden || konto == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .blaetternWischen(aktionen.vorjahr.takeIf { state.vorjahrMoeglich }, aktionen.folgejahr)
                .testTag("urlaubsliste"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { JahrWahl(state, aktionen) }
            item { KontoKarte(konto) }
            if (konto.verfallDroht) {
                item {
                    HinweisKarte(
                        stringResource(R.string.url_verfall_droht, Formatierung.tage(konto.verfallen), Formatierung.datum(konto.verfallsdatum)),
                    )
                }
            }
            item { Abschnitt(stringResource(R.string.url_abwesenheiten)) }
            if (state.bloecke.isEmpty()) {
                item { Text(stringResource(R.string.url_keine), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(state.bloecke, key = { it.schluessel }) { block ->
                BlockZeile(block, onLoeschen = { aktionen.loeschenAnfragen(block) })
            }
        }
        ExtendedFloatingActionButton(
            onClick = aktionen.eintragen,
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.url_eintragen)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("eintragen"),
        )
    }
    state.formular?.let {
        AbwesenheitDialog(it, aktionen.formularAendern, aktionen.formularSpeichern, aktionen.formularSchliessen)
    }
    state.loeschenBestaetigen?.let { block ->
        AlertDialog(
            onDismissRequest = aktionen.loeschenAbbrechen,
            title = { Text(stringResource(R.string.url_loeschen_titel)) },
            text = {
                Text(stringResource(R.string.url_loeschen_text, stringResource(block.typ.bezeichnung), Formatierung.zeitraum(block.von, block.bis)))
            },
            confirmButton = { TextButton(onClick = aktionen.loeschenBestaetigen) { Text(stringResource(R.string.loeschen)) } },
            dismissButton = { TextButton(onClick = aktionen.loeschenAbbrechen) { Text(stringResource(R.string.abbrechen)) } },
        )
    }
}

@Composable
private fun JahrWahl(state: UrlaubUiState, aktionen: UrlaubAktionen) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = aktionen.vorjahr, enabled = state.vorjahrMoeglich) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = stringResource(R.string.url_vorjahr))
        }
        Text(
            stringResource(R.string.url_jahr, state.jahr),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).testTag("jahr"),
        )
        IconButton(onClick = aktionen.folgejahr) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.url_folgejahr))
        }
    }
}

@Composable
private fun KontoKarte(konto: UrlaubsKonto) {
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.url_rest), style = MaterialTheme.typography.titleMedium)
            Text(
                Formatierung.tage(konto.rest),
                style = MaterialTheme.typography.displayMedium,
                color = if (konto.rest < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("rest"),
            )
            HorizontalDivider()
            Zeile(stringResource(R.string.url_anspruch), Formatierung.tage(konto.anspruch))
            Zeile(stringResource(R.string.url_uebertrag), Formatierung.tage(konto.uebertrag))
            if (konto.verfallen > 0) {
                Zeile(stringResource(R.string.url_verfallen), "−" + Formatierung.tage(konto.verfallen))
            }
            Zeile(stringResource(R.string.url_genommen), Formatierung.tage(konto.genommen))
            Zeile(stringResource(R.string.url_geplant), Formatierung.tage(konto.geplant))
        }
    }
}

@Composable
private fun Zeile(label: String, wert: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        Text(wert, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun BlockZeile(block: AbwesenheitsBlock, onLoeschen: () -> Unit) {
    val typ = stringResource(block.typ.bezeichnung)
    val details = buildList {
        add(pluralStringResource(R.plurals.tage, block.anzahlTage, block.anzahlTage))
        if (block.umfang == Umfang.HALB) add(stringResource(R.string.umfang_halb))
        if (block.typ == AbwesenheitsTyp.URLAUB) add(stringResource(R.string.url_urlaubstage, Formatierung.tage(block.urlaubstage)))
        if (block.inZukunft) add(stringResource(R.string.url_markierung_geplant))
        block.notiz?.let(::add)
    }.joinToString(" · ")
    Flaeche(Modifier.fillMaxWidth()) {
        ListItem(
            supportingContent = { Text(details) },
            trailingContent = {
                IconButton(onClick = onLoeschen) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.loeschen))
                }
            },
        ) { Text("$typ: ${Formatierung.zeitraum(block.von, block.bis)}") }
    }
}
