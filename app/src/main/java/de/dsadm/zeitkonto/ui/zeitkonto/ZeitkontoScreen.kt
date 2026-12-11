package de.dsadm.zeitkonto.ui.zeitkonto

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitDialog
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.minusNurVomLaufendenTag
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import de.dsadm.zeitkonto.ui.heute.HinweisKarte
import de.dsadm.zeitkonto.ui.theme.AbschnittStil
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import java.time.Duration
import java.time.LocalDate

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

/** So viele Wochen zeigt das Balkendiagramm. */
private const val DIAGRAMM_WOCHEN = 8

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
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("zeitkonto_liste"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { SaldoKarte(state, onGleittagPlanen) }
        if (state.obergrenzeUeberschritten && state.obergrenze != null) {
            item { ObergrenzeHinweis(state, state.obergrenze, onGleittagPlanen) }
        }
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Abschnitt(stringResource(R.string.zk_wochen), Modifier.weight(1f))
                if (state.wochen.size >= 2) {
                    Text(
                        stringResource(R.string.zk_letzte_wochen, minOf(DIAGRAMM_WOCHEN, state.wochen.size)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp, bottom = 2.dp),
                    )
                }
            }
        }
        if (state.wochen.isEmpty()) {
            item { Text(stringResource(R.string.zk_keine_wochen), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (state.wochen.size >= 2) {
            item { WochenDiagramm(state.wochen.take(DIAGRAMM_WOCHEN).reversed(), state.tagOffen) }
        }
        items(state.wochen, key = { "${it.jahr}-${it.kw}" }) { WochenKarte(it, state.tagOffen, onTag) }
    }
    state.formular?.let {
        AbwesenheitDialog(it, onFormularAendern, onFormularSpeichern, onFormularSchliessen)
    }
}

@Composable
private fun SaldoKarte(state: ZeitkontoUiState, onGleittagPlanen: () -> Unit) {
    val farben = MaterialTheme.colorScheme
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 18.dp)) {
            // Kopf: Bezeichnung links, die naheliegende Aktion rechts (statt schwebendem Knopf über der Liste)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.zk_saldo).let(Formatierung::gross),
                    style = AbschnittStil,
                    color = farben.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = onGleittagPlanen,
                    contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                    modifier = Modifier.testTag("gleittag"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.zk_gleittag_planen), modifier = Modifier.padding(start = 6.dp))
                }
            }

            // Hauptwert mit Einheit und Umrechnung in Gleittage
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    Formatierung.dauer(state.saldo, vorzeichen = true),
                    style = MaterialTheme.typography.displayLarge,
                    color = saldoFarbe(state.saldo, state.laufenderTag),
                    modifier = Modifier.alignByBaseline().testTag("saldo"),
                )
                Text(
                    stringResource(R.string.zk_einheit) + " ·",
                    style = MaterialTheme.typography.titleMedium,
                    color = farben.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline().padding(start = 6.dp),
                )
                Text(
                    pluralStringResource(R.plurals.zk_gleittage, Formatierung.pluralAnzahl(state.gleittage), Formatierung.tage(state.gleittage)),
                    style = MaterialTheme.typography.titleMedium,
                    color = farben.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline().padding(start = 4.dp),
                )
            }

            // Beitrag des laufenden Tages (Saldo jetzt minus Stand Ende gestern)
            val delta = state.saldo - state.saldoVortag
            // Eingestempelt ist ein Minus normal (Tag läuft noch) – dann neutral statt rot
            val laeuftNoch = state.tagOffen && delta.isNegative
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("saldo_delta")) {
                if (!delta.isZero && !laeuftNoch) {
                    Icon(
                        if (delta.isNegative) Icons.AutoMirrored.Outlined.TrendingDown else Icons.AutoMirrored.Outlined.TrendingUp,
                        contentDescription = null,
                        tint = saldoFarbe(delta),
                        modifier = Modifier.padding(end = 6.dp).size(18.dp),
                    )
                }
                Text(
                    when {
                        laeuftNoch -> stringResource(R.string.zk_heute_bisher, Formatierung.dauer(delta, vorzeichen = true))
                        delta.isZero -> stringResource(R.string.zk_heute_null)
                        else -> stringResource(R.string.zk_heute, Formatierung.dauer(delta, vorzeichen = true))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (delta.isZero || laeuftNoch) farben.onSurfaceVariant else saldoFarbe(delta),
                )
            }

            SaldoSkala(state, Modifier.padding(top = 16.dp))

            if (state.geplanteGleittage > 0) {
                HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 12.dp), color = LocalZusatzFarben.current.flaecheRand)
                PlanungsLegende(state)
            }
        }
    }
}

/**
 * Über der Obergrenze: nennt den Überhang. Bringen die geplanten Gleittage den Saldo wieder darunter,
 * reicht der Hinweis darauf, sonst gibt es gleich „Gleittag planen“.
 */
@Composable
private fun ObergrenzeHinweis(state: ZeitkontoUiState, grenze: Duration, onGleittagPlanen: () -> Unit) {
    val ueber = stringResource(
        R.string.zk_ueber_obergrenze,
        Formatierung.dauer(state.saldo - grenze),
        Formatierung.dauer(grenze),
    )
    val geplantDarunter = state.geplanteGleittage > 0 && state.saldoNachPlanung <= grenze
    HinweisKarte(
        if (geplantDarunter) ueber + " " + stringResource(R.string.zk_ueber_obergrenze_geplant) else ueber,
        modifier = Modifier.testTag("obergrenze_hinweis"),
        aktion = if (geplantDarunter) null else stringResource(R.string.zk_gleittag_planen) to onGleittagPlanen,
    )
}

/** Ein Abschnitt auf der Saldo-Skala, in Minuten. */
private data class Strecke(val von: Float, val bis: Float, val farbe: Color, val schraffiert: Boolean)

/**
 * Saldo als Strecke ab 0: gefüllt, was nach allen geplanten Gleittagen bleibt, schraffiert, was schon
 * verplant ist. Rechts die Obergrenze als roter Strich; was darüber liegt, ist rot. Ohne Obergrenze
 * reicht die Skala etwas über den Saldo hinaus.
 */
@Composable
private fun SaldoSkala(state: ZeitkontoUiState, modifier: Modifier = Modifier) {
    val z = LocalZusatzFarben.current
    val farben = MaterialTheme.colorScheme
    val saldo = state.saldo.toMinutes().toFloat()
    // Ein Minus, das nur vom laufenden Tag kommt, ist noch offen: neutral statt in der Minusfarbe
    val minus = if (minusNurVomLaufendenTag(state.saldo, state.laufenderTag)) farben.outline else z.negativ
    val bleibt = if (state.geplanteGleittage > 0) state.saldoNachPlanung.toMinutes().toFloat() else saldo
    val grenze = state.obergrenze?.takeIf { !it.isZero && !it.isNegative }?.toMinutes()?.toFloat()
    val unten = minOf(0f, saldo, bleibt)
    val oben = maxOf(grenze ?: (maxOf(saldo, 60f) * 1.25f), saldo, 1f)

    val strecken = buildList {
        // Gefüllt, was sicher ist: im Plus von 0 bis „bleibt“ (über der Grenze rot), im Minus vom Saldo bis 0
        if (bleibt > 0f) {
            add(Strecke(0f, minOf(bleibt, grenze ?: bleibt), z.positiv, false))
            if (grenze != null && bleibt > grenze) add(Strecke(grenze, bleibt, farben.error, false))
        }
        if (saldo < 0f) add(Strecke(saldo, 0f, minus, false))
        // Schraffiert, was verplant ist: von „bleibt“ bis zum Saldo – unter 0 in der Minusfarbe
        if (saldo > bleibt) {
            if (bleibt < 0f) add(Strecke(bleibt, minOf(0f, saldo), minus, true))
            if (saldo > 0f) add(Strecke(maxOf(0f, bleibt), saldo, z.positiv, true))
        }
    }
    val spur = farben.surfaceContainerHigh
    val nullStrich = farben.onSurface
    val grenzStrich = farben.error
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(20.dp).testTag("saldo_skala")) {
            val h = 12.dp.toPx()
            val y = (size.height - h) / 2
            fun x(m: Float) = (m - unten) / (oben - unten) * size.width
            val form = Path().apply { addRoundRect(RoundRect(0f, y, size.width, y + h, CornerRadius(h / 2))) }
            clipPath(form) {
                drawRect(spur, Offset(0f, y), Size(size.width, h))
                strecken.forEach { s ->
                    val x0 = x(s.von)
                    val breite = x(s.bis) - x0
                    if (s.schraffiert) schraffur(s.farbe, x0, y, breite, h) else drawRect(s.farbe, Offset(x0, y), Size(breite, h))
                }
            }
            if (unten < 0f) drawLine(nullStrich, Offset(x(0f), 0f), Offset(x(0f), size.height), 2.dp.toPx(), cap = StrokeCap.Round)
            if (grenze != null) {
                val xg = x(grenze).coerceAtMost(size.width - 1.dp.toPx())
                drawLine(grenzStrich, Offset(xg, 0f), Offset(xg, size.height), 2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        // Beschriftung: linker Rand, (falls innen) die Null, rechts die Obergrenze
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            val stil = MaterialTheme.typography.labelSmall
            Text(
                if (unten < 0f) Formatierung.dauer(Duration.ofMinutes(unten.toLong()), vorzeichen = true) else "0:00",
                style = stil,
                color = farben.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (grenze != null) {
                Text(
                    stringResource(R.string.zk_obergrenze_kurz, Formatierung.dauer(Duration.ofMinutes(grenze.toLong()))),
                    style = stil,
                    color = if (state.obergrenzeUeberschritten) farben.error else farben.onSurfaceVariant,
                )
            }
        }
    }
}

/** Diagonale Streifen auf zartem Grund – „verplant“ bzw. „läuft noch“. */
private fun DrawScope.schraffur(farbe: Color, x0: Float, y0: Float, breite: Float, hoehe: Float) {
    if (breite <= 0f || hoehe <= 0f) return
    drawRect(farbe.copy(alpha = 0.22f), Offset(x0, y0), Size(breite, hoehe))
    clipRect(x0, y0, x0 + breite, y0 + hoehe) {
        val abstand = 6.dp.toPx()
        var i = x0 - hoehe
        while (i < x0 + breite) {
            drawLine(farbe, Offset(i, y0 + hoehe), Offset(i + hoehe, y0), 2.dp.toPx())
            i += abstand
        }
    }
}

@Composable
private fun PlanungsLegende(state: ZeitkontoUiState) {
    val z = LocalZusatzFarben.current
    val farben = MaterialTheme.colorScheme
    // Im Plus ist „bleibt“ der gefüllte Teil; im Minus ist alles Verplante schraffiert, dann ohne Farbfeld
    val bleibtFarbe = if (state.saldoNachPlanung.isNegative || state.saldoNachPlanung.isZero) null else z.positiv
    val verplantFarbe = if (state.saldo.isNegative || state.saldo.isZero) z.negativ else z.positiv
    Row(Modifier.fillMaxWidth().testTag("saldo_nach_planung"), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        LegendenEintrag(bleibtFarbe, schraffiert = false) {
            Text(
                stringResource(R.string.zk_bleibt, Formatierung.dauer(state.saldoNachPlanung, vorzeichen = true)),
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.saldoNachPlanung.isNegative) farben.error else farben.onSurfaceVariant,
            )
        }
        LegendenEintrag(verplantFarbe, schraffiert = true) {
            Text(
                if (state.geplanteGleittage == 1.0) stringResource(R.string.zk_ein_tag_verplant)
                else stringResource(R.string.zk_tage_verplant, Formatierung.tage(state.geplanteGleittage)),
                style = MaterialTheme.typography.bodyMedium,
                color = farben.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LegendenEintrag(farbe: Color?, schraffiert: Boolean, text: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (farbe != null) {
            Canvas(Modifier.size(12.dp)) {
                val ecke = CornerRadius(3.dp.toPx())
                clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, ecke)) }) {
                    if (schraffiert) schraffur(farbe, 0f, 0f, size.width, size.height) else drawRect(farbe)
                }
            }
        }
        Box(Modifier.padding(start = if (farbe != null) 8.dp else 0.dp)) { text() }
    }
}

/**
 * Saldo je Woche als Balken um die Nulllinie (Plus nach oben, Minus nach unten); die laufende Woche
 * schraffiert, weil sie noch nicht fertig ist. Rein grafisch – die Wochenliste darunter trägt die Zahlen.
 */
@Composable
private fun WochenDiagramm(wochen: List<WocheZeile>, tagOffen: Boolean) {
    val z = LocalZusatzFarben.current
    val farben = MaterialTheme.colorScheme
    val beschreibung = pluralStringResource(R.plurals.zk_wochen_diagramm, wochen.size, wochen.size)
    val plus = wochen.maxOf { maxOf(it.saldo.toMinutes(), 0L) }.toFloat()
    val minus = wochen.maxOf { maxOf(-it.saldo.toMinutes(), 0L) }.toFloat()
    val achse = farben.outline
    Flaeche(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { contentDescription = beschreibung },
        ) {
            Canvas(Modifier.fillMaxWidth().height(56.dp).testTag("wochen_diagramm")) {
                val summe = plus + minus
                // Ohne Minus-Wochen liegt die Nulllinie unten, sonst teilt sie den Platz im Verhältnis –
                // mit mindestens 40 % für das Plus, damit eine einzelne tiefe Minuswoche nicht alles platt drückt
                val y0 = when {
                    summe == 0f -> size.height / 2
                    minus == 0f -> size.height
                    else -> size.height * (plus / summe).coerceIn(0.4f, 0.8f)
                }
                val skala = if (summe == 0f) 0f else minOf(y0 / maxOf(plus, 1f), (size.height - y0) / maxOf(minus, 1f))
                val spalte = size.width / wochen.size
                val breite = spalte * 0.56f
                val rund = CornerRadius(3.dp.toPx())
                wochen.forEachIndexed { i, w ->
                    val m = w.saldo.toMinutes().toFloat()
                    val x0 = i * spalte + (spalte - breite) / 2
                    val hoehe = kotlin.math.abs(m) * skala
                    if (hoehe < 1f) return@forEachIndexed
                    val farbe = when {
                        m >= 0 -> z.positiv
                        minusNurVomLaufendenTag(w.saldo, laufenderTag(w, tagOffen)) -> achse
                        else -> z.negativ
                    }
                    val oben = if (m < 0) y0 else y0 - hoehe
                    if (w.aktuell) {
                        clipPath(Path().apply { addRoundRect(RoundRect(x0, oben, x0 + breite, oben + hoehe, rund)) }) {
                            schraffur(farbe, x0, oben, breite, hoehe)
                        }
                    } else {
                        drawRoundRect(farbe, Offset(x0, oben), Size(breite, hoehe), rund)
                    }
                }
                drawLine(achse, Offset(0f, y0), Offset(size.width, y0), 1.dp.toPx())
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                wochen.forEach { w ->
                    Text(
                        w.kw.toString(),
                        style = MaterialTheme.typography.labelSmall.let { if (w.aktuell) it.copy(fontWeight = FontWeight.Bold) else it },
                        color = if (w.aktuell) farben.onSurface else farben.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun WochenKarte(woche: WocheZeile, tagOffen: Boolean, onTag: (LocalDate) -> Unit) {
    // Die laufende Woche ist beim Öffnen aufgeklappt – meist will man genau die sehen
    var offen by rememberSaveable(woche.jahr, woche.kw) { mutableStateOf(woche.aktuell) }
    val klappText = stringResource(if (offen) R.string.zk_woche_zuklappen else R.string.zk_woche_aufklappen)
    Flaeche(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClickLabel = klappText) { offen = !offen }
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (woche.aktuell) stringResource(R.string.zk_diese_woche)
                        else stringResource(R.string.zk_woche_kopf, woche.kw, Formatierung.zeitraum(woche.von, woche.bis)),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(R.string.zk_ist_von, Formatierung.dauer(woche.ist), Formatierung.dauer(woche.soll)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Formatierung.dauer(woche.saldo, vorzeichen = true),
                    style = MaterialTheme.typography.titleMedium,
                    color = saldoFarbe(woche.saldo, laufenderTag(woche, tagOffen)),
                    modifier = Modifier.padding(end = 8.dp),
                )
                Icon(
                    if (offen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(offen) {
                Column(Modifier.padding(bottom = 4.dp)) {
                    woche.tage.forEach { t ->
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        // Der laufende Tag wird erst nach dem Ausstempeln farbig gewertet
                        val laeuft = tagOffen && woche.aktuell && t == woche.tage.last()
                        TagesZeile(t, laeuft) { onTag(t.datum) }
                    }
                }
            }
        }
    }
}

/** Saldo des heutigen Tages, wenn [woche] ihn enthält und er noch läuft – er ist immer der letzte bisher gewertete Tag. */
private fun laufenderTag(woche: WocheZeile, tagOffen: Boolean): Duration? =
    if (tagOffen && woche.aktuell) woche.tage.lastOrNull()?.saldo else null

@Composable
private fun TagesZeile(tag: TagZeile, laeuft: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
            stringResource(R.string.zk_tag_ist_soll, Formatierung.dauer(tag.ist), Formatierung.dauer(tag.soll)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            Formatierung.dauer(tag.saldo, vorzeichen = true),
            style = MaterialTheme.typography.bodyMedium,
            color = if (laeuft && tag.saldo.isNegative) MaterialTheme.colorScheme.onSurfaceVariant else saldoFarbe(tag.saldo),
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 52.dp),
        )
    }
}
