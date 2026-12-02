package de.dsadm.zeitkonto.ui.kalender

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import de.dsadm.zeitkonto.ui.theme.AbschnittStil
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import de.dsadm.zeitkonto.ui.common.Kennzahl
import de.dsadm.zeitkonto.ui.common.Abschnitt
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.width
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
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.blaetternWischen

@Composable
fun KalenderRoute(onTag: (LocalDate) -> Unit, viewModel: KalenderViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    KalenderScreen(state, onTag, viewModel::vorMonat, viewModel::naechsterMonat, viewModel::heute)
}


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
                Formatierung.monat(state.monat),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).testTag("monat"),
            )
            if (!state.aktuellerMonat) {
                TextButton(onClick = onHeute, modifier = Modifier.testTag("zu_heute")) { Text(stringResource(R.string.nav_heute)) }
            }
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
            modifier = Modifier.fillMaxWidth().blaetternWischen(onVor, onNaechster).testTag("monatsraster"),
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
        // Monatssumme wie die Kennzahlen auf Heute/Zeitkonto: drei Werte nebeneinander
        Flaeche(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp)) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp)) {
                Text(
                    stringResource(if (state.aktuellerMonat) R.string.kal_monatssumme else R.string.kal_monatssumme_ganz).let(Formatierung::gross),
                    style = AbschnittStil,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Kennzahl(stringResource(R.string.kal_soll), Formatierung.dauer(state.sollMonat), Modifier.weight(1f))
                    Kennzahl(stringResource(R.string.kal_ist), Formatierung.dauer(state.istMonat), Modifier.weight(1f))
                    Kennzahl(
                        stringResource(R.string.kal_saldo),
                        Formatierung.dauer(state.saldoMonat, vorzeichen = true),
                        Modifier.weight(1f).testTag("monatssaldo"),
                        farbe = saldoFarbe(state.saldoMonat),
                    )
                }
            }
        }
        if (state.feiertage.isNotEmpty()) {
            Abschnitt(stringResource(R.string.kal_feiertage), Modifier.padding(start = 8.dp))
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.feiertage.forEach { (d, art) ->
                    Row {
                        Text(
                            Formatierung.wochentagDatum(d),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(96.dp),
                        )
                        Text(stringResource(art.bezeichnung), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Legende(state)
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
    // An Abwesenheits- und Feiertagen ist ±0:00 der Normalfall – nur Abweichungen zeigen
    val saldo = tag.saldo?.takeIf { tag.imMonat && !(it.isZero && (tag.abwesenheit != null || tag.feiertag != null)) }
    val beschreibung = listOfNotNull(
        Formatierung.datumLang(tag.datum),
        tag.feiertag?.let { stringResource(it.bezeichnung) },
        tag.abwesenheit?.let { stringResource(it.bezeichnung) + if (tag.abwesenheitHalb) " (½)" else "" },
        tag.zweiteAbwesenheit?.let { stringResource(it.bezeichnung) + " (½)" },
        if (tag.homeoffice) stringResource(R.string.heute_homeoffice) else null,
        saldo?.let { stringResource(R.string.kal_saldo_tag, Formatierung.dauer(it, vorzeichen = true)) },
        if (tag.offeneBuchung) stringResource(R.string.kal_offen_kurz) else null,
    ).joinToString(", ")
    Box(
        modifier
            .aspectRatio(0.8f)
            .padding(2.dp)
            .then(rand)
            .background(hintergrund, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            // Testkennung im selben Block: clearAndSetSemantics verwirft sonst auch das nachfolgende testTag
            .clearAndSetSemantics {
                contentDescription = beschreibung
                role = Role.Button
                testTag = "tag_${tag.datum}"
            }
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
            // Kürzel und Homeoffice in einer Zeile, damit Tag, Kennzeichen und Saldo auch in kleinen Zellen passen
            if (tag.abwesenheit != null || tag.homeoffice) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    tag.abwesenheit?.let {
                        // Zwei Hälften passen nicht in die Zelle: erstes Kürzel plus „+“, vollständig in Beschreibung und Legende
                        Text(
                            stringResource(kuerzel(it)) + (if (tag.abwesenheitHalb) "½" else "") + (if (tag.zweiteAbwesenheit != null) "+" else ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = farben.onTertiaryContainer,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (tag.homeoffice) Icon(Icons.Outlined.Home, contentDescription = null, modifier = Modifier.size(12.dp))
                }
            }
            saldo?.let {
                Text(
                    Formatierung.dauer(it, vorzeichen = true),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (it.isNegative) LocalZusatzFarben.current.negativ else farben.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        // Offene Buchung als Punkt in der Ecke – braucht keine eigene Zeile
        if (tag.offeneBuchung) {
            Text("●", style = MaterialTheme.typography.labelSmall, color = farben.error, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

/** Erklärt nur die Kürzel, die im angezeigten Monat tatsächlich vorkommen. */
@Composable
private fun Legende(state: KalenderUiState) {
    val tage = state.wochen.flatten().filter { it.imMonat }
    val typen = AbwesenheitsTyp.entries.filter { typ -> tage.any { it.abwesenheit == typ || it.zweiteAbwesenheit == typ } }
    val eintraege = typen.map { "${stringResource(kuerzel(it))} = ${stringResource(it.bezeichnung)}" } +
        listOfNotNull(if (tage.any { it.offeneBuchung }) stringResource(R.string.kal_legende_offen) else null)
    if (eintraege.isEmpty()) return
    Text(
        eintraege.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 16.dp).testTag("legende"),
    )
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
