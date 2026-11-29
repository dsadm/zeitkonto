package de.dsadm.zeitkonto.ui.kalender

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.wochentagKurz
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import de.dsadm.zeitkonto.ui.common.Flaeche

@Composable
fun KalenderRoute(onTag: (LocalDate) -> Unit, viewModel: KalenderViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    KalenderScreen(state, onTag, viewModel::vorMonat, viewModel::naechsterMonat, viewModel::heute)
}

private val MONAT = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.GERMANY)

@Composable
fun KalenderScreen(
    state: KalenderUiState,
    onTag: (LocalDate) -> Unit,
    onVor: () -> Unit,
    onNaechster: () -> Unit,
    onHeute: () -> Unit,
) {
    if (state.laden) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onVor) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = stringResource(R.string.kal_vormonat))
            }
            Text(
                state.monat.format(MONAT).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).testTag("monat"),
            )
            TextButton(onClick = onHeute) { Text(stringResource(R.string.nav_heute)) }
            IconButton(onClick = onNaechster) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.kal_folgemonat))
            }
        }
        AnimatedContent(
            targetState = state,
            contentKey = { it.monat },
            transitionSpec = {
                // Folgemonat kommt von rechts, Vormonat von links
                val richtung = if (targetState.monat > initialState.monat) 1 else -1
                (slideInHorizontally { it * richtung } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it * richtung } + fadeOut())
            },
            label = "monat",
            modifier = Modifier.fillMaxWidth().monatsWischen(onVor, onNaechster).testTag("monatsraster"),
        ) { s ->
            Column {
                Row(Modifier.fillMaxWidth()) {
                    DayOfWeek.entries.forEach {
                        Text(
                            wochentagKurz(it),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
                s.wochen.forEach { woche ->
                    Row(Modifier.fillMaxWidth()) {
                        woche.forEach { tag -> TagZelle(tag, Modifier.weight(1f)) { onTag(tag.datum) } }
                    }
                }
            }
        }
        Flaeche(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.kal_monatssumme), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.zk_soll_ist, Formatierung.dauer(state.sollMonat), Formatierung.dauer(state.istMonat)))
                Text(
                    stringResource(R.string.kal_saldo_monat, Formatierung.dauer(state.saldoMonat, vorzeichen = true)),
                    color = if (state.saldoMonat.isNegative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (state.feiertage.isNotEmpty()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.kal_feiertage), style = MaterialTheme.typography.titleSmall)
                state.feiertage.forEach { (d, art) ->
                    Text("${Formatierung.wochentagDatum(d)}  ${stringResource(art.bezeichnung)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Legende()
    }
}

/** Mindeststrecke, ab der ein horizontales Wischen den Monat wechselt. */
private val WISCH_SCHWELLE = 60.dp

/** Wischen nach links → Folgemonat, nach rechts → Vormonat. Vertikales Scrollen und Tippen bleiben unberührt. */
private fun Modifier.monatsWischen(onVor: () -> Unit, onNaechster: () -> Unit): Modifier = composed {
    val vor by rememberUpdatedState(onVor)
    val naechster by rememberUpdatedState(onNaechster)
    pointerInput(Unit) {
        val schwelle = WISCH_SCHWELLE.toPx()
        var strecke = 0f
        detectHorizontalDragGestures(
            onDragStart = { strecke = 0f },
            onDragCancel = { strecke = 0f },
            onDragEnd = {
                when {
                    strecke <= -schwelle -> naechster()
                    strecke >= schwelle -> vor()
                }
                strecke = 0f
            },
        ) { change, delta ->
            change.consume()
            strecke += delta
        }
    }
}

@Composable
private fun TagZelle(tag: KalenderTag, modifier: Modifier, onClick: () -> Unit) {
    val farben = MaterialTheme.colorScheme
    val hintergrund = when {
        tag.feiertag != null -> farben.secondaryContainer
        tag.abwesenheit != null -> farben.tertiaryContainer
        else -> Color.Transparent
    }
    val rand = if (tag.heute) Modifier.border(2.dp, farben.primary, RoundedCornerShape(8.dp)) else Modifier
    Box(
        modifier
            .aspectRatio(0.8f)
            .padding(2.dp)
            .then(rand)
            .background(hintergrund, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("tag_${tag.datum}")
            .padding(3.dp),
    ) {
        val textFarbe = when {
            !tag.imMonat -> farben.outline
            !tag.arbeitstag && tag.abwesenheit == null -> farben.onSurfaceVariant
            else -> farben.onSurface
        }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                tag.datum.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (tag.heute) FontWeight.Bold else FontWeight.Normal,
                color = textFarbe,
            )
            tag.abwesenheit?.let {
                Text(
                    stringResource(kuerzel(it)) + if (tag.abwesenheitHalb) "½" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = farben.onTertiaryContainer,
                )
            }
            if (tag.homeoffice) Icon(Icons.Outlined.Home, contentDescription = null, modifier = Modifier.size(12.dp))
            tag.saldo?.takeIf { tag.imMonat }?.let {
                Text(
                    Formatierung.dauer(it, vorzeichen = true),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (it.isNegative) farben.error else farben.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (tag.offeneBuchung) Text("●", style = MaterialTheme.typography.labelSmall, color = farben.error)
        }
    }
}

@Composable
private fun Legende() {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.kal_legende), style = MaterialTheme.typography.titleSmall)
        val eintraege = AbwesenheitsTyp.entries.map { "${stringResource(kuerzel(it))} = ${stringResource(it.bezeichnung)}" }
        Text(eintraege.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.kal_legende_offen), style = MaterialTheme.typography.bodySmall)
    }
}

private fun kuerzel(typ: AbwesenheitsTyp): Int = when (typ) {
    AbwesenheitsTyp.URLAUB -> R.string.abw_kurz_urlaub
    AbwesenheitsTyp.GLEITTAG -> R.string.abw_kurz_gleittag
    AbwesenheitsTyp.KRANK -> R.string.abw_kurz_krank
    AbwesenheitsTyp.KIND_KRANK -> R.string.abw_kurz_kind_krank
    AbwesenheitsTyp.SONDERURLAUB -> R.string.abw_kurz_sonderurlaub
    AbwesenheitsTyp.DIENSTREISE -> R.string.abw_kurz_dienstreise
    AbwesenheitsTyp.SCHULUNG -> R.string.abw_kurz_schulung
}
