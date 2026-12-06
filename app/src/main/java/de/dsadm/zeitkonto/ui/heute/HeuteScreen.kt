package de.dsadm.zeitkonto.ui.heute

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.Kennzahl
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate

@Composable
fun HeuteRoute(snackbar: SnackbarHostState, onKorrigieren: (LocalDate) -> Unit, viewModel: HeuteViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(viewModel) {
        viewModel.meldungen.collect { meldung ->
            val text = when (meldung) {
                HeuteMeldung.BEREITS_ANWESEND -> R.string.meldung_bereits_anwesend
                HeuteMeldung.NICHT_ANWESEND -> R.string.meldung_nicht_anwesend
                HeuteMeldung.BEREITS_IN_PAUSE -> R.string.meldung_bereits_in_pause
                HeuteMeldung.KEINE_PAUSE -> R.string.meldung_keine_pause
                HeuteMeldung.RUECKGAENGIG_NICHT_MOEGLICH -> R.string.meldung_rueckgaengig_nicht_moeglich
            }
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(resources.getString(text))
        }
    }
    // Jeder Stempel wird bestätigt und lässt sich zurücknehmen (Schutz vor Fehltipps)
    LaunchedEffect(viewModel) {
        viewModel.gestempelt.collect { g ->
            val text = when (g.art) {
                StempelArt.KOMMEN -> R.string.heute_gestempelt_kommen
                StempelArt.PAUSE_START -> R.string.heute_gestempelt_pause_start
                StempelArt.PAUSE_ENDE -> R.string.heute_gestempelt_pause_ende
                StempelArt.GEHEN -> R.string.heute_gestempelt_gehen
            }
            // Neuer Stempel ersetzt die vorige Bestätigung, statt sich dahinter einzureihen
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val r = snackbar.showSnackbar(
                    resources.getString(text, Formatierung.uhrzeit(g.uhrzeit)),
                    actionLabel = resources.getString(R.string.rueckgaengig),
                    // Mit Aktion wäre der Standard „unbegrenzt“ – ein Tippen Stunden später soll nichts mehr ändern
                    duration = SnackbarDuration.Long,
                )
                if (r == SnackbarResult.ActionPerformed) viewModel.rueckgaengig(g)
            }
        }
    }
    HeuteScreen(
        state = state,
        onKommen = viewModel::kommen,
        onPause = viewModel::pause,
        onGehen = viewModel::gehen,
        onHomeoffice = viewModel::setzeHomeoffice,
        onKorrigieren = onKorrigieren,
        onLoeschen = { id ->
            viewModel.loeschen(id)
            snackbar.currentSnackbarData?.dismiss()
            scope.launch {
                val r = snackbar.showSnackbar(
                    resources.getString(R.string.heute_buchung_geloescht),
                    actionLabel = resources.getString(R.string.rueckgaengig),
                    duration = SnackbarDuration.Long,
                )
                if (r == SnackbarResult.ActionPerformed) viewModel.wiederherstellen(id)
            }
        },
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
    onLoeschen: (String) -> Unit = {},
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
        item { ZeitKarte(state, onHomeoffice) }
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
        item { StempelKnoepfe(state, onKommen, onPause, onGehen, onKorrigieren) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Abschnitt(stringResource(R.string.heute_buchungen), Modifier.weight(1f))
                if (state.buchungen.isNotEmpty()) {
                    TextButton(
                        onClick = { onKorrigieren(state.datum) },
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.padding(top = 8.dp).height(36.dp).testTag("bearbeiten"),
                    ) {
                        Text(stringResource(R.string.heute_bearbeiten))
                    }
                }
            }
        }
        item {
            Flaeche(Modifier.fillMaxWidth()) {
                if (state.buchungen.isEmpty()) {
                    Text(
                        stringResource(R.string.heute_keine_buchungen),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                state.buchungen.forEachIndexed { i, zeile ->
                    // Schlüssel je Buchung: sonst erbt nach dem Löschen die nächste Zeile den Wisch-Zustand
                    key(zeile.id) {
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        BuchungsZeile(zeile, onOeffnen = { onKorrigieren(state.datum) }, onLoeschen = { onLoeschen(zeile.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ZeitKarte(state: HeuteUiState, onHomeoffice: (Boolean) -> Unit) {
    val freierTag = state.soll.isZero && state.ist.isZero
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Homeoffice gehört zum Tag, nicht zu den Buchungen – daher als Chip neben dem Datum
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Formatierung.datumLang(state.datum),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            StatusZeile(state.status, state.seit?.let(Formatierung::uhrzeit))
            val besonderheit = listOfNotNull(
                state.feiertag?.let { stringResource(R.string.heute_feiertag, stringResource(it.bezeichnung)) },
                state.abwesenheit?.let {
                    val name = stringResource(it.bezeichnung)
                    if (state.abwesenheitUmfang == Umfang.HALB) stringResource(R.string.heute_abwesenheit_halb, name) else name
                },
                state.zweiteAbwesenheit?.let { stringResource(R.string.heute_abwesenheit_halb, stringResource(it.bezeichnung)) },
            )
            besonderheit.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    Formatierung.dauer(state.ist),
                    style = MaterialTheme.typography.displayLarge,
                    modifier = Modifier.testTag("ist"),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (freierTag) stringResource(R.string.heute_freier_tag) else stringResource(R.string.heute_ist_von_soll, Formatierung.dauer(state.soll)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            if (!state.soll.isZero) {
                LinearProgressIndicator(
                    progress = { state.fortschritt },
                    modifier = Modifier.fillMaxWidth().height(6.dp).testTag("fortschritt"),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
            if (!freierTag) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    // Während der Arbeit (und morgens vor dem ersten Stempel) ist ein Minus normal:
                    // dann die Restzeit zeigen, erst nach dem Gehen den Saldo werten
                    if (state.tagLaeuftNoch && state.tagessaldo.isNegative) {
                        Kennzahl(
                            stringResource(R.string.heute_noch_offen_label),
                            Formatierung.dauer(state.tagessaldo.negated()),
                            Modifier.weight(1f).testTag("noch_offen"),
                        )
                    } else {
                        Kennzahl(
                            stringResource(R.string.heute_tagessaldo_label),
                            Formatierung.dauer(state.tagessaldo, vorzeichen = true),
                            Modifier.weight(1f),
                            farbe = saldoFarbe(state.tagessaldo),
                        )
                    }
                    when {
                        state.gehenUm != null -> Kennzahl(
                            stringResource(R.string.heute_soll_um_label),
                            Formatierung.uhrzeit(state.gehenUm),
                            Modifier.weight(1f).testTag("gehen_um"),
                        )
                        state.soll > Duration.ZERO && state.ist >= state.soll -> Kennzahl(
                            stringResource(R.string.heute_soll_um_label),
                            stringResource(R.string.heute_soll_erreicht_kurz),
                            Modifier.weight(1f),
                        )
                    }
                }
            }
            if (state.pauseGesamt > Duration.ZERO) {
                Text(
                    if (state.pauseAutomatisch > Duration.ZERO) {
                        stringResource(R.string.heute_pause_info, Formatierung.dauer(state.pauseGesamt), Formatierung.dauer(state.pauseAutomatisch))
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

/** Punkt + Text: in der Akzentfarbe, solange gearbeitet wird; grau in Pause und abwesend. */
@Composable
private fun StatusZeile(status: StempelStatus, seit: String?) {
    val farbe = when (status) {
        StempelStatus.ARBEITET -> MaterialTheme.colorScheme.primary
        StempelStatus.IN_PAUSE -> MaterialTheme.colorScheme.secondary
        StempelStatus.NICHT_ANWESEND -> MaterialTheme.colorScheme.outline
    }
    val text = when {
        status == StempelStatus.ARBEITET && seit != null -> stringResource(R.string.heute_status_arbeitet_seit, seit)
        status == StempelStatus.IN_PAUSE && seit != null -> stringResource(R.string.heute_status_pause_seit, seit)
        else -> statusText(status)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(farbe, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("status"))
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

/**
 * Nur die gerade sinnvollen Aktionen, die naheliegende hervorgehoben: abwesend → Kommen;
 * bei der Arbeit → Pause (tonal) und Gehen (betont); in der Pause → Pause beenden (betont) und Gehen.
 */
@Composable
private fun StempelKnoepfe(
    state: HeuteUiState,
    onKommen: () -> Unit,
    onPause: () -> Unit,
    onGehen: () -> Unit,
    onKorrigieren: (LocalDate) -> Unit,
) {
    val hoehe = 60.dp
    // Vergessene Buchung eines Vortags: Stempeln erst nach der Korrektur (wie Widget und Kachel)
    val vergessen = state.vergesseneTage.firstOrNull()
    if (vergessen != null) {
        OutlinedButton(
            onClick = { onKorrigieren(vergessen) },
            modifier = Modifier.fillMaxWidth().height(hoehe).testTag("erst_korrigieren"),
        ) { KnopfInhalt(Icons.Outlined.EditCalendar, stringResource(R.string.heute_erst_korrigieren, Formatierung.datum(vergessen))) }
        return
    }
    when (state.status) {
        StempelStatus.NICHT_ANWESEND -> Button(
            onClick = onKommen,
            modifier = Modifier.fillMaxWidth().height(hoehe).testTag("kommen"),
        ) { KnopfInhalt(Icons.AutoMirrored.Outlined.Login, stringResource(R.string.heute_kommen)) }
        StempelStatus.ARBEITET -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = onPause, modifier = Modifier.weight(1f).height(hoehe).testTag("pause")) {
                KnopfInhalt(Icons.Outlined.Coffee, stringResource(R.string.heute_pause))
            }
            Button(onClick = onGehen, modifier = Modifier.weight(1f).height(hoehe).testTag("gehen")) {
                KnopfInhalt(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.heute_gehen))
            }
        }
        StempelStatus.IN_PAUSE -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onPause, modifier = Modifier.weight(1f).height(hoehe).testTag("pause")) {
                KnopfInhalt(Icons.Outlined.PlayArrow, stringResource(R.string.heute_pause_beenden))
            }
            OutlinedButton(onClick = onGehen, modifier = Modifier.weight(1f).height(hoehe).testTag("gehen")) {
                KnopfInhalt(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.heute_gehen))
            }
        }
    }
}

@Composable
private fun KnopfInhalt(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Buchung: Tippen öffnet die Tagesansicht, nach links wischen löscht (mit Rückgängig). */
@Composable
private fun BuchungsZeile(zeile: BuchungZeile, onOeffnen: () -> Unit, onLoeschen: () -> Unit) {
    val typ = stringResource(if (zeile.typ == BuchungsTyp.ARBEIT) R.string.buchung_arbeit else R.string.buchung_pause)
    val ende = zeile.ende?.let(Formatierung::uhrzeit) ?: stringResource(R.string.buchung_laeuft)
    val loeschenText = stringResource(R.string.heute_buchung_loeschen)
    val wisch = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = wisch,
        enableDismissFromStartToEnd = false,
        // Laufende Buchungen werden über Gehen/Pause beendet, nicht weggewischt
        gesturesEnabled = !zeile.laeuft,
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onLoeschen() },
        backgroundContent = {
            Row(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer) }
        },
        modifier = Modifier.testTag("buchung_${zeile.id}"),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben.current.flaeche)
                .clickable(onClick = onOeffnen)
                .semantics {
                    if (!zeile.laeuft) customActions = listOf(CustomAccessibilityAction(loeschenText) { onLoeschen(); true })
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (zeile.typ == BuchungsTyp.ARBEIT) Icons.Outlined.Work else Icons.Outlined.Coffee,
                contentDescription = null,
                tint = if (zeile.laeuft) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.buchung_zeitraum, Formatierung.uhrzeit(zeile.beginn), ende), style = MaterialTheme.typography.bodyLarge)
                Text(typ, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(Formatierung.dauer(zeile.dauer), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun HinweisKarte(text: String, modifier: Modifier = Modifier, aktion: Pair<String, () -> Unit>? = null) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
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
