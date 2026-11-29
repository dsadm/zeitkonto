package de.dsadm.zeitkonto.ui.zeitkonto

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitDialog
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.heute.HinweisKarte
import java.time.Duration
import java.time.LocalDate
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import de.dsadm.zeitkonto.ui.common.Abschnitt

@Composable
fun ZeitkontoRoute(onTag: (LocalDate) -> Unit = {}, viewModel: ZeitkontoViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ZeitkontoScreen(
        state = state,
        onGleittagPlanen = viewModel::gleittagPlanen,
        onFormularAendern = viewModel::formularAendern,
        onFormularSpeichern = viewModel::formularSpeichern,
        onFormularSchliessen = viewModel::formularSchliessen,
        onTag = onTag,
    )
}

@Composable
fun ZeitkontoScreen(
    state: ZeitkontoUiState,
    onGleittagPlanen: () -> Unit,
    onFormularAendern: ((AbwesenheitFormular) -> AbwesenheitFormular) -> Unit,
    onFormularSpeichern: () -> Unit,
    onFormularSchliessen: () -> Unit,
    modifier: Modifier = Modifier,
    onTag: (LocalDate) -> Unit = {},
) {
    if (state.laden) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SaldoKarte(state) }
            if (state.obergrenzeUeberschritten && state.obergrenze != null) {
                item { HinweisKarte(stringResource(R.string.zk_obergrenze, Formatierung.dauer(state.obergrenze))) }
            }
            item { Abschnitt(stringResource(R.string.zk_wochen)) }
            if (state.wochen.isEmpty()) {
                item { Text(stringResource(R.string.zk_keine_wochen), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(state.wochen, key = { "${it.jahr}-${it.kw}" }) { WochenKarte(it, onTag) }
        }
        ExtendedFloatingActionButton(
            onClick = onGleittagPlanen,
            icon = { Icon(Icons.Outlined.EventAvailable, contentDescription = null) },
            text = { Text(stringResource(R.string.zk_gleittag_planen)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("gleittag"),
        )
    }
    state.formular?.let {
        AbwesenheitDialog(it, onFormularAendern, onFormularSpeichern, onFormularSchliessen)
    }
}

@Composable
private fun SaldoKarte(state: ZeitkontoUiState) {
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.zk_saldo), style = MaterialTheme.typography.titleMedium)
            Text(
                Formatierung.dauer(state.saldo, vorzeichen = true),
                style = MaterialTheme.typography.displayMedium,
                color = saldoFarbe(state.saldo),
                modifier = Modifier.testTag("saldo"),
            )
            Text(stringResource(R.string.zk_gleittage, Formatierung.tage(state.gleittage)))
            if (state.geplanteGleittage > 0) {
                Text(
                    stringResource(
                        if (state.geplanteGleittage == 1.0) R.string.zk_nach_planung_ein_tag else R.string.zk_nach_planung,
                        Formatierung.dauer(state.saldoNachPlanung, vorzeichen = true),
                        Formatierung.tage(state.geplanteGleittage),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.saldoNachPlanung.isNegative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("saldo_nach_planung"),
                )
            }
            Text(
                stringResource(R.string.zk_vortag, Formatierung.dauer(state.saldoVortag, vorzeichen = true)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WochenKarte(woche: WocheZeile, onTag: (LocalDate) -> Unit) {
    var offen by rememberSaveable(woche.jahr, woche.kw) { mutableStateOf(false) }
    Flaeche(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { offen = !offen }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.zk_kw, woche.kw), style = MaterialTheme.typography.titleSmall)
                    Text(Formatierung.zeitraum(woche.von, woche.bis), style = MaterialTheme.typography.bodySmall)
                    Text(
                        stringResource(R.string.zk_soll_ist, Formatierung.dauer(woche.soll), Formatierung.dauer(woche.ist)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Formatierung.dauer(woche.saldo, vorzeichen = true),
                    style = MaterialTheme.typography.titleMedium,
                    color = saldoFarbe(woche.saldo),
                )
                Icon(if (offen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(offen) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    HorizontalDivider()
                    woche.tage.forEach { t -> TagesZeile(t) { onTag(t.datum) } }
                }
            }
        }
    }
}

@Composable
private fun TagesZeile(tag: TagZeile, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(Formatierung.wochentagDatum(tag.datum), style = MaterialTheme.typography.bodyMedium)
            val zusatz = listOfNotNull(
                tag.feiertag?.let { stringResource(it.bezeichnung) },
                tag.abwesenheit?.let { stringResource(it.bezeichnung) },
                if (tag.homeoffice) stringResource(R.string.heute_homeoffice) else null,
            ).joinToString(" · ")
            if (zusatz.isNotEmpty()) {
                Text(zusatz, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        Text(
            "${Formatierung.dauer(tag.ist)} / ${Formatierung.dauer(tag.soll)}",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(Formatierung.dauer(tag.saldo, vorzeichen = true), color = saldoFarbe(tag.saldo))
    }
}

