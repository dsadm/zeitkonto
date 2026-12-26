package de.dsadm.zeitkonto.ui.heute

import de.dsadm.zeitkonto.ui.common.wieAngezeigt
import de.dsadm.zeitkonto.ui.common.vorgelesenAls
import de.dsadm.zeitkonto.ui.common.mitGesprochenemFolgetag
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.navigation.VergessenAbfrage
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.Kennzahl
import de.dsadm.zeitkonto.ui.common.minusNurVomLaufendenTag
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HeuteRoute(snackbar: SnackbarHostState, onKorrigieren: (LocalDate) -> Unit, onSaldo: () -> Unit = {}, viewModel: HeuteViewModel = hiltViewModel()) {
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
    // Jeder Stempel wird bestätigt und lässt sich zurücknehmen (Schutz vor Fehltipps). Der Stempel ist
    // Zustand im ViewModel: Nach dem Drehen erscheint die Bestätigung wieder, bis sie quittiert ist.
    val letzter by viewModel.letzterStempel.collectAsStateWithLifecycle()
    LaunchedEffect(letzter) {
        val g = letzter ?: return@LaunchedEffect
        val text = when (g.art) {
            StempelArt.KOMMEN -> R.string.heute_gestempelt_kommen
            StempelArt.PAUSE_START -> R.string.heute_gestempelt_pause_start
            StempelArt.PAUSE_ENDE -> R.string.heute_gestempelt_pause_ende
            StempelArt.GEHEN -> R.string.heute_gestempelt_gehen
        }
        // Neuer Stempel ersetzt die vorige Bestätigung (der vorige Effekt wird abgebrochen), statt sich dahinter einzureihen
        snackbar.currentSnackbarData?.dismiss()
        val r = snackbar.showSnackbar(
            resources.getString(text, Formatierung.uhrzeit(g.uhrzeit)),
            actionLabel = resources.getString(R.string.rueckgaengig),
            // Mit Aktion wäre der Standard „unbegrenzt“ – ein Tippen Stunden später soll nichts mehr ändern
            duration = SnackbarDuration.Long,
        )
        if (r == SnackbarResult.ActionPerformed) viewModel.rueckgaengig(g)
        viewModel.stempelQuittiert(g)
    }
    // Kommen bei vergessener Buchung: erst deren Ende, dann Kommen in einem Schritt
    val frage by viewModel.kommenFrage.collectAsStateWithLifecycle()
    frage?.let { d ->
        VergessenAbfrage(d, viewModel::kommenNachKorrektur, viewModel::kommenAbbrechen, abbrechen = stringResource(R.string.abbrechen))
    }
    HeuteScreen(
        state = state,
        onKommen = viewModel::kommen,
        onPause = viewModel::pause,
        onGehen = viewModel::gehen,
        onHomeoffice = viewModel::setzeHomeoffice,
        onKorrigieren = onKorrigieren,
        onSaldo = onSaldo,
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
    onSaldo: () -> Unit = {},
) {
    if (state.laden) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    // Tagesfortschritt als Ring wie im Logo; die Stempelknöpfe stehen fest unten in Daumenreichweite
    Column(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("heute_liste"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Kopf(state, onSaldo) }
            item { StatusUndHomeoffice(state, onHomeoffice) }
            items(state.vergesseneTage) { tag ->
                HinweisKarte(
                    stringResource(R.string.heute_vergessen, Formatierung.datum(tag)),
                    aktion = stringResource(R.string.heute_korrigieren) to { onKorrigieren(tag) },
                )
            }
            // Hinweise vor dem Ring, damit sie ohne Scrollen sichtbar sind
            if (TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN in state.warnungen) {
                item { HinweisKarte(stringResource(R.string.heute_warnung_hoechst, Formatierung.dauer(state.maxTagesarbeitszeit))) }
            }
            if (TagesWarnung.ARBEIT_AN_ABWESENHEITSTAG in state.warnungen) {
                item { HinweisKarte(stringResource(R.string.heute_warnung_abwesenheit), info = true) }
            }
            item { TagesRing(state) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Abschnitt(stringResource(R.string.heute_buchungen), Modifier.weight(1f))
                    if (state.buchungen.isNotEmpty()) {
                        TextButton(
                            onClick = { onKorrigieren(state.datum) },
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.padding(top = 8.dp).heightIn(min = 36.dp).testTag("bearbeiten"),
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
                    } else {
                        Zeitleiste(state, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
        StempelKnoepfe(
            state, onKommen, onPause, onGehen,
            Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        )
    }
}

/** Datum und Gesamtsaldo; der Saldo-Chip führt zum Zeitkonto. */
@Composable
private fun Kopf(state: HeuteUiState, onSaldo: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            Formatierung.datumLang(state.datum),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        state.saldoGesamt?.let { SaldoChip(it, state.saldoLaufend, onSaldo) }
    }
}

@Composable
private fun SaldoChip(saldo: Duration, laufenderTag: Duration?, onClick: () -> Unit) {
    val farben = MaterialTheme.colorScheme
    val angezeigt = saldo.wieAngezeigt()
    val (grund, schrift) = when {
        // Kommt das Minus nur vom laufenden Tag, ist es noch offen: neutral statt rot
        angezeigt.isZero || minusNurVomLaufendenTag(saldo, laufenderTag) -> farben.surfaceContainerHighest to farben.onSurface
        angezeigt.isNegative -> farben.errorContainer to farben.onErrorContainer
        else -> farben.tertiaryContainer to farben.onTertiaryContainer
    }
    val hinweis = stringResource(R.string.heute_zum_zeitkonto)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = grund,
        contentColor = schrift,
        modifier = Modifier.semantics { onClick(label = hinweis) { onClick(); true } }.testTag("saldo_chip"),
    ) {
        Text(
            stringResource(R.string.heute_saldo_chip, Formatierung.dauer(saldo, vorzeichen = true)),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

/** Status links, Homeoffice als Chip rechts (gehört zum Tag, nicht zu den Buchungen); darunter Feiertag/Abwesenheit. */
@Composable
private fun StatusUndHomeoffice(state: HeuteUiState, onHomeoffice: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { StatusZeile(state.status, state.seit?.let(Formatierung::uhrzeit)) }
            FilterChip(
                selected = state.homeoffice,
                onClick = { onHomeoffice(!state.homeoffice) },
                label = { Text(stringResource(R.string.heute_homeoffice)) },
                leadingIcon = { Icon(Icons.Outlined.Home, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                modifier = Modifier.testTag("homeoffice"),
            )
        }
        val besonderheit = listOfNotNull(
            state.feiertag?.let { stringResource(R.string.heute_feiertag, stringResource(it.bezeichnung)) },
            state.abwesenheit?.let {
                val name = stringResource(it.bezeichnung)
                if (state.abwesenheitUmfang == Umfang.HALB) stringResource(R.string.heute_abwesenheit_halb, name) else name
            },
            state.zweiteAbwesenheit?.let { stringResource(R.string.heute_abwesenheit_halb, stringResource(it.bezeichnung)) },
        )
        besonderheit.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
    }
}

/** 270°-Ring (Öffnung unten) mit Ist-Zeit in der Mitte; Restzeit und Soll-Uhrzeit sitzen in der Öffnung. */
@Composable
private fun TagesRing(state: HeuteUiState) {
    val freierTag = state.soll.isZero && state.ist.isZero
    val spur = MaterialTheme.colorScheme.surfaceContainerHighest
    val farbe = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Der Bogen endet bei etwa 86 % der Höhe – darunter ist Platz für die Kennzahlen
        Box(Modifier.fillMaxWidth().height(RING * 0.88f), contentAlignment = Alignment.TopCenter) {
            val ring = if (state.soll.isZero) {
                Modifier
            } else {
                Modifier.testTag("fortschritt").semantics { progressBarRangeInfo = ProgressBarRangeInfo(state.fortschritt, 0f..1f) }
            }
            Canvas(Modifier.requiredSize(RING).then(ring)) {
                val breite = 16.dp.toPx()
                val ecke = Offset(breite / 2, breite / 2)
                val groesse = Size(size.width - breite, size.height - breite)
                val strich = Stroke(breite, cap = StrokeCap.Round)
                drawArc(spur, 135f, 270f, useCenter = false, topLeft = ecke, size = groesse, style = strich)
                if (!state.soll.isZero && state.fortschritt > 0f) {
                    drawArc(farbe, 135f, 270f * state.fortschritt, useCenter = false, topLeft = ecke, size = groesse, style = strich)
                }
            }
            Column(Modifier.requiredSize(RING), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(
                    Formatierung.dauer(state.ist),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 60.sp, lineHeight = 64.sp, fontWeight = FontWeight.Light),
                    maxLines = 1,
                    modifier = Modifier.testTag("ist"),
                )
                Text(
                    if (freierTag) stringResource(R.string.heute_freier_tag) else stringResource(R.string.heute_ist_von_soll, Formatierung.dauer(state.soll)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!freierTag) TagesKennzahlen(state)
        if (state.pauseGesamt > Duration.ZERO) {
            Text(
                if (state.pauseAutomatisch > Duration.ZERO) {
                    stringResource(R.string.heute_pause_info, Formatierung.dauer(state.pauseGesamt), Formatierung.dauer(state.pauseAutomatisch))
                } else {
                    stringResource(R.string.heute_pause_info_ohne_auto, Formatierung.dauer(state.pauseGesamt))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun TagesKennzahlen(state: HeuteUiState) {
    Row(Modifier.fillMaxWidth()) {
        // Während der Arbeit (und morgens vor dem ersten Stempel) ist ein Minus normal:
        // dann die Restzeit zeigen, erst nach dem Gehen den Saldo werten
        if (state.tagLaeuftNoch && state.tagessaldo.isNegative) {
            Kennzahl(
                stringResource(R.string.heute_noch_offen_label),
                Formatierung.dauer(state.tagessaldo.negated()),
                Modifier.weight(1f).testTag("noch_offen"),
                zentriert = true,
            )
        } else {
            Kennzahl(
                stringResource(R.string.heute_tagessaldo_label),
                Formatierung.dauer(state.tagessaldo, vorzeichen = true),
                Modifier.weight(1f),
                farbe = saldoFarbe(state.tagessaldo),
                zentriert = true,
            )
        }
        when {
            state.gehenUm != null -> Kennzahl(
                stringResource(R.string.heute_soll_um_label),
                Formatierung.uhrzeit(state.gehenUm),
                Modifier.weight(1f).testTag("gehen_um"),
                zentriert = true,
            )
            state.soll > Duration.ZERO && state.ist >= state.soll -> Kennzahl(
                stringResource(R.string.heute_soll_um_label),
                stringResource(R.string.heute_soll_erreicht_kurz),
                Modifier.weight(1f),
                zentriert = true,
            )
        }
    }
}

private val RING = 232.dp

/** Eine Buchung auf der Zeitleiste, in Minuten seit Mitternacht (über Mitternacht hinaus > 1440). */
private class Spanne(val typ: BuchungsTyp, val von: Float, val bis: Float, val laeuft: Boolean)

/**
 * Der Tag als Balken: Arbeit gefüllt (laufend kräftig), Pausen schraffiert, der Rest bis zur
 * Soll-Uhrzeit gestrichelt, die aktuelle Uhrzeit als Strich. Rein grafisch – die Liste darunter
 * trägt dieselben Angaben für Bedienhilfen.
 */
@Composable
private fun Zeitleiste(state: HeuteUiState, modifier: Modifier = Modifier) {
    val zeilen = state.buchungen
    if (zeilen.isEmpty()) return
    fun minuten(t: LocalTime) = t.toSecondOfDay() / 60f
    // Nach Mitternacht (Nachtschicht) geht die Zeitleiste über 24 Uhr hinaus weiter
    fun beginnMinuten(z: BuchungZeile) = minuten(z.beginn) + z.beginnTag * 24 * 60
    val spannen = zeilen.map { z ->
        val von = beginnMinuten(z)
        var bis = z.ende?.let { minuten(it) + z.endeTag * 24 * 60 } ?: (von + z.dauer.seconds / 60f)
        if (bis < von) bis += 24 * 60
        Spanne(z.typ, von, bis, z.laeuft)
    }
    val anfang = spannen.minOf { it.von }
    fun nachAnfang(t: LocalTime) = minuten(t).let { if (it < anfang) it + 24 * 60 else it }
    val laeuft = spannen.any { it.laeuft }
    val jetzt = if (laeuft) state.uhrzeit?.let(::nachAnfang) ?: spannen.filter { it.laeuft }.maxOf { it.bis } else null
    val soll = if (laeuft) state.gehenUm?.let(::nachAnfang) else null
    val ende = maxOf(spannen.maxOf { it.bis }, soll ?: 0f, jetzt ?: 0f).coerceAtLeast(anfang + 1f)

    val farben = MaterialTheme.colorScheme
    val spur = farben.surfaceContainerHighest
    val arbeit = farben.primary
    val pause = farben.onSurfaceVariant.copy(alpha = 0.55f)
    val markierung = farben.onSurface
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(20.dp).testTag("zeitleiste")) {
            val h = 14.dp.toPx()
            val oben = (size.height - h) / 2
            val rund = CornerRadius(h / 2)
            fun x(m: Float) = (m - anfang) / (ende - anfang) * size.width
            drawRoundRect(spur, Offset(0f, oben), Size(size.width, h), rund)
            spannen.forEach { s ->
                val x0 = x(s.von)
                val breite = (x(s.bis) - x0).coerceAtLeast(2.dp.toPx())
                if (s.typ == BuchungsTyp.ARBEIT) {
                    drawRoundRect(if (s.laeuft) arbeit else arbeit.copy(alpha = 0.45f), Offset(x0, oben), Size(breite, h), rund)
                } else {
                    val bandOben = oben + 3.dp.toPx()
                    val bandUnten = oben + h - 3.dp.toPx()
                    clipRect(x0, bandOben, x0 + breite, bandUnten) {
                        var i = x0 - h
                        while (i < x0 + breite) {
                            drawLine(pause, Offset(i, bandUnten), Offset(i + (bandUnten - bandOben), bandOben), 1.5.dp.toPx())
                            i += 5.dp.toPx()
                        }
                    }
                }
            }
            if (jetzt != null && soll != null && soll > jetzt) {
                drawLine(
                    arbeit.copy(alpha = 0.5f),
                    Offset(x(jetzt), size.height / 2),
                    Offset(x(soll), size.height / 2),
                    2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                )
            }
            if (jetzt != null) {
                val xj = x(jetzt).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
                drawLine(markierung, Offset(xj, 0f), Offset(xj, size.height), 2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        Row {
            val stil = MaterialTheme.typography.labelSmall
            Text(Formatierung.uhrzeit(zeilen.minBy(::beginnMinuten).beginn), style = stil, color = farben.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            val rechts = when {
                state.gehenUm != null && soll != null && jetzt != null && soll > jetzt ->
                    stringResource(R.string.heute_zeitleiste_soll, Formatierung.uhrzeit(state.gehenUm))
                laeuft -> stringResource(R.string.heute_zeitleiste_jetzt)
                else -> zeilen.mapNotNull { it.ende }.maxByOrNull { nachAnfang(it) }?.let(Formatierung::uhrzeit).orEmpty()
            }
            Text(rechts, style = stil, color = farben.onSurfaceVariant)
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
 * Nur die gerade sinnvollen Aktionen, die naheliegende hervorgehoben und breiter (3:2):
 * abwesend → Kommen; bei der Arbeit → Pause (tonal) und Gehen (betont); in der Pause → Pause beenden (betont) und Gehen.
 */
@Composable
private fun StempelKnoepfe(
    state: HeuteUiState,
    onKommen: () -> Unit,
    onPause: () -> Unit,
    onGehen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Mindesthöhe statt fester Höhe: bei großer Schrift wächst der Knopf und der Text bricht um
    val hoehe = 64.dp
    val form = RoundedCornerShape(20.dp)
    val frei = !state.stempelt
    when (state.status) {
        StempelStatus.NICHT_ANWESEND -> Button(
            onClick = onKommen,
            enabled = frei,
            shape = form,
            modifier = modifier.fillMaxWidth().heightIn(min = hoehe).testTag("kommen"),
        ) { KnopfInhalt(Icons.AutoMirrored.Outlined.Login, stringResource(R.string.heute_kommen)) }
        StempelStatus.ARBEITET -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = onPause, enabled = frei, shape = form, modifier = Modifier.weight(2f).heightIn(min = hoehe).testTag("pause")) {
                KnopfInhalt(Icons.Outlined.Coffee, stringResource(R.string.heute_pause))
            }
            Button(onClick = onGehen, enabled = frei, shape = form, modifier = Modifier.weight(3f).heightIn(min = hoehe).testTag("gehen")) {
                KnopfInhalt(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.heute_gehen))
            }
        }
        StempelStatus.IN_PAUSE -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onPause, enabled = frei, shape = form, modifier = Modifier.weight(3f).heightIn(min = hoehe).testTag("pause")) {
                KnopfInhalt(Icons.Outlined.PlayArrow, stringResource(R.string.heute_pause_beenden))
            }
            OutlinedButton(onClick = onGehen, enabled = frei, shape = form, modifier = Modifier.weight(2f).heightIn(min = hoehe).testTag("gehen")) {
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
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
    }
}

/** Buchung: Tippen öffnet die Tagesansicht, nach links wischen löscht (mit Rückgängig). */
@Composable
private fun BuchungsZeile(zeile: BuchungZeile, onOeffnen: () -> Unit, onLoeschen: () -> Unit) {
    val typ = stringResource(if (zeile.typ == BuchungsTyp.ARBEIT) R.string.buchung_arbeit else R.string.buchung_pause)
    // „(+1)“ wie in der Tagesansicht: nach Mitternacht, zur Schicht des angezeigten Tages
    fun mitTag(zeit: LocalTime, tag: Int) = Formatierung.uhrzeit(zeit) + if (tag > 0) " (+$tag)" else ""
    val ende = zeile.ende?.let { mitTag(it, zeile.endeTag) } ?: stringResource(R.string.buchung_laeuft)
    val zeitraum = stringResource(R.string.buchung_zeitraum, mitTag(zeile.beginn, zeile.beginnTag), ende)
    val vorlesetext = mitGesprochenemFolgetag(zeitraum)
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
                .clickable(onClickLabel = stringResource(R.string.kal_tag_oeffnen), onClick = onOeffnen)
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
                Text(zeitraum, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.vorgelesenAls(zeitraum, vorlesetext))
                Text(typ, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(Formatierung.dauer(zeile.dauer), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * Hinweis über dem Inhalt. Rot ([info] = false) nur für Probleme, die etwas verlangen (vergessen,
 * Höchstarbeitszeit, Obergrenze); reine Informationen erscheinen neutral.
 */
@Composable
fun HinweisKarte(text: String, modifier: Modifier = Modifier, aktion: Pair<String, () -> Unit>? = null, info: Boolean = false) {
    val farben = MaterialTheme.colorScheme
    val (flaeche, inhalt) = if (info) farben.secondaryContainer to farben.onSecondaryContainer else farben.errorContainer to farben.onErrorContainer
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = flaeche, contentColor = inhalt),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (info) Icons.Outlined.Info else Icons.Outlined.Warning, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                // Knopf in der Inhaltsfarbe: primary auf errorContainer erreicht nur 4,05:1
                aktion?.let { (label, onClick) ->
                    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = inhalt)) { Text(label) }
                }
            }
        }
    }
}
