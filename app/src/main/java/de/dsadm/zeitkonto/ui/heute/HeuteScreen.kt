package de.dsadm.zeitkonto.ui.heute

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import java.time.LocalDate
import java.time.Duration

@Composable
fun HeuteRoute(snackbar: SnackbarHostState, onKorrigieren: (LocalDate) -> Unit, viewModel: HeuteViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.meldungen.collect { meldung ->
            val text = when (meldung) {
                HeuteMeldung.BEREITS_ANWESEND -> R.string.meldung_bereits_anwesend
                HeuteMeldung.NICHT_ANWESEND -> R.string.meldung_nicht_anwesend
                HeuteMeldung.BEREITS_IN_PAUSE -> R.string.meldung_bereits_in_pause
                HeuteMeldung.KEINE_PAUSE -> R.string.meldung_keine_pause
            }
            snackbar.showSnackbar(resources.getString(text))
        }
    }
    HeuteScreen(
        state = state,
        onKommen = viewModel::kommen,
        onPause = viewModel::pause,
        onGehen = viewModel::gehen,
        onHomeoffice = viewModel::setzeHomeoffice,
        onKorrigieren = onKorrigieren,
    )
}

@Composable
fun HeuteScreen(
    state: HeuteUiState,
    onKommen: () -> Unit,
    onPause: () -> Unit,
    onGehen: () -> Unit,
    onHomeoffice: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onKorrigieren: (LocalDate) -> Unit = {},
) {
    if (state.laden) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ZeitKarte(state) }
        items(state.vergesseneTage) { tag ->
            HinweisKarte(
                stringResource(R.string.heute_vergessen, Formatierung.datum(tag)),
                aktion = stringResource(R.string.heute_korrigieren) to { onKorrigieren(tag) },
            )
        }
        if (TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in state.warnungen) {
            item { HinweisKarte(stringResource(R.string.heute_warnung_hoechst, Formatierung.dauer(state.maxTagesarbeitszeit))) }
        }
        if (TagesWarnung.ARBEIT_AN_ABWESENHEITSTAG in state.warnungen) {
            item { HinweisKarte(stringResource(R.string.heute_warnung_abwesenheit)) }
        }
        item { StempelKnoepfe(state, onKommen, onPause, onGehen) }
        item {
            ListItem(
                trailingContent = {
                    Switch(
                        checked = state.homeoffice,
                        onCheckedChange = onHomeoffice,
                        modifier = Modifier.testTag("homeoffice"),
                    )
                },
            ) { Text(stringResource(R.string.heute_homeoffice)) }
        }
        item {
            Text(stringResource(R.string.heute_buchungen), style = MaterialTheme.typography.titleMedium)
        }
        if (state.buchungen.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.heute_keine_buchungen),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(state.buchungen, key = { it.id }) { BuchungsZeile(it) }
    }
}

@Composable
private fun ZeitKarte(state: HeuteUiState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(Formatierung.datumLang(state.datum), style = MaterialTheme.typography.titleMedium)
            state.feiertag?.let {
                Text(stringResource(R.string.heute_feiertag, stringResource(it.bezeichnung)), color = MaterialTheme.colorScheme.primary)
            }
            state.abwesenheit?.let {
                val name = stringResource(it.bezeichnung)
                Text(
                    if (state.abwesenheitUmfang == Umfang.HALB) stringResource(R.string.heute_abwesenheit_halb, name) else name,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = statusText(state.status),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    Formatierung.dauer(state.ist),
                    style = MaterialTheme.typography.displayLarge,
                    modifier = Modifier.testTag("ist"),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(R.string.heute_ist_von_soll, Formatierung.dauer(state.soll)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
            LinearProgressIndicator(progress = { state.fortschritt }, modifier = Modifier.fillMaxWidth().height(8.dp))
            Text(stringResource(R.string.heute_tagessaldo, Formatierung.dauer(state.tagessaldo, vorzeichen = true)))
            when {
                state.gehenUm != null -> Text(
                    stringResource(R.string.heute_gehen_um, Formatierung.uhrzeit(state.gehenUm)),
                    style = MaterialTheme.typography.titleSmall,
                )
                state.soll > Duration.ZERO && state.ist >= state.soll ->
                    Text(stringResource(R.string.heute_soll_erreicht), style = MaterialTheme.typography.titleSmall)
            }
            if (state.pauseGesamt > Duration.ZERO) {
                Text(
                    if (state.pauseAutomatisch > Duration.ZERO) {
                        stringResource(
                            R.string.heute_pause_info,
                            Formatierung.dauer(state.pauseGesamt),
                            Formatierung.dauer(state.pauseAutomatisch),
                        )
                    } else {
                        stringResource(R.string.heute_pause_info_ohne_auto, Formatierung.dauer(state.pauseGesamt))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun statusText(status: StempelStatus): String = stringResource(
    when (status) {
        StempelStatus.NICHT_ANWESEND -> R.string.heute_status_nicht_anwesend
        StempelStatus.ARBEITET -> R.string.heute_status_arbeitet
        StempelStatus.IN_PAUSE -> R.string.heute_status_pause
    },
)

@Composable
private fun StempelKnoepfe(state: HeuteUiState, onKommen: () -> Unit, onPause: () -> Unit, onGehen: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val hoehe = Modifier.weight(1f).height(64.dp)
        Button(onClick = onKommen, enabled = state.kommenMoeglich, modifier = hoehe.testTag("kommen")) {
            KnopfInhalt(Icons.AutoMirrored.Outlined.Login, stringResource(R.string.heute_kommen))
        }
        val inPause = state.status == StempelStatus.IN_PAUSE
        FilledTonalButton(onClick = onPause, enabled = state.pauseMoeglich, modifier = hoehe.testTag("pause")) {
            KnopfInhalt(
                if (inPause) Icons.Outlined.PlayArrow else Icons.Outlined.Coffee,
                stringResource(if (inPause) R.string.heute_pause_beenden else R.string.heute_pause),
            )
        }
        OutlinedButton(onClick = onGehen, enabled = state.gehenMoeglich, modifier = hoehe.testTag("gehen")) {
            KnopfInhalt(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.heute_gehen))
        }
    }
}

@Composable
private fun KnopfInhalt(icon: ImageVector, text: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null)
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun BuchungsZeile(zeile: BuchungZeile) {
    val typ = stringResource(if (zeile.typ == BuchungsTyp.ARBEIT) R.string.buchung_arbeit else R.string.buchung_pause)
    val ende = zeile.ende?.let(Formatierung::uhrzeit) ?: stringResource(R.string.buchung_laeuft)
    ListItem(
        leadingContent = {
            Icon(if (zeile.typ == BuchungsTyp.ARBEIT) Icons.Outlined.Work else Icons.Outlined.Coffee, contentDescription = null)
        },
        supportingContent = { Text(typ) },
        trailingContent = { Text(Formatierung.dauer(zeile.dauer), style = MaterialTheme.typography.titleMedium) },
    ) { Text(stringResource(R.string.buchung_zeitraum, Formatierung.uhrzeit(zeile.beginn), ende)) }
}

@Composable
fun HinweisKarte(text: String, modifier: Modifier = Modifier, aktion: Pair<String, () -> Unit>? = null) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Warning, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                aktion?.let { (label, onClick) -> TextButton(onClick = onClick) { Text(label) } }
            }
        }
    }
}
