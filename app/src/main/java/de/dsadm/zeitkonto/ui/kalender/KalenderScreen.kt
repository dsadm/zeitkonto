package de.dsadm.zeitkonto.ui.kalender

import de.dsadm.zeitkonto.ui.common.wieAngezeigt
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.Kennzahl
import de.dsadm.zeitkonto.ui.common.abwesenheitsFarben
import de.dsadm.zeitkonto.ui.common.blaetternWischen
import de.dsadm.zeitkonto.ui.common.saldoFarbe
import de.dsadm.zeitkonto.ui.common.wochentagKurz
import de.dsadm.zeitkonto.ui.theme.AbschnittStil
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun KalenderRoute(onTag: (LocalDate) -> Unit, viewModel: KalenderViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    KalenderScreen(state, onTag, viewModel::vorMonat, viewModel::naechsterMonat, viewModel::heute)
}

/**
 * Monatskalender: oben die Monatssumme, darunter das Raster mit farbigen Abwesenheits- und Feiertagen.
 * Tippen markiert einen Tag und zeigt seine Detailzeile; erst ein zweites Tippen (oder „Tag öffnen“)
 * öffnet die Tagesansicht. Tage der Nachbarmonate öffnen direkt.
 */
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
    // Als Text gespeichert, damit die Auswahl Drehen und Prozessende übersteht
    var gewaehlt by rememberSaveable { mutableStateOf<String?>(null) }
    val tageImMonat = state.wochen.flatten().filter { it.imMonat }
    val auswahl = gewaehlt?.let { g -> tageImMonat.firstOrNull { it.datum.toString() == g } }
        ?: tageImMonat.firstOrNull { it.heute }
    val tippen: (KalenderTag) -> Unit = { tag ->
        if (!tag.imMonat || tag.datum == auswahl?.datum) onTag(tag.datum) else gewaehlt = tag.datum.toString()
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
        Monatssumme(state)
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
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).blaetternWischen(onVor, onNaechster).testTag("monatsraster"),
        ) { s ->
            // Zellen sind mindestens 4:5 hoch, wachsen bei großer Schrift aber mit; eine Woche bleibt gleich hoch
            BoxWithConstraints {
                val mindestHoehe = maxWidth / 7 / 0.8f
                Column {
                Row(Modifier.fillMaxWidth()) {
                    DayOfWeek.entries.forEach {
                        Text(
                            wochentagKurz(it),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                s.wochen.forEach { woche ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        woche.forEach { tag ->
                            TagZelle(
                                tag,
                                gewaehlt = tag.imMonat && tag.datum == auswahl?.datum,
                                Modifier.weight(1f).heightIn(min = mindestHoehe).fillMaxHeight(),
                            ) { tippen(tag) }
                        }
                    }
                }
            } }
        }
        auswahl?.let { TagDetail(it) { onTag(it.datum) } }
        Legende(state)
        if (state.feiertage.isNotEmpty()) {
            Abschnitt(stringResource(R.string.kal_feiertage), Modifier.padding(start = 8.dp))
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
    }
}

/** Monatssumme oben, wie die Kennzahlen auf Heute und Zeitkonto: drei Werte nebeneinander. */
@Composable
private fun Monatssumme(state: KalenderUiState) {
    Flaeche(Modifier.fillMaxWidth().padding(horizontal = 8.dp).testTag("monatssumme")) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp)) {
            Text(
                stringResource(if (state.aktuellerMonat) R.string.kal_monatssumme else R.string.kal_monatssumme_ganz).let(Formatierung::gross),
                style = AbschnittStil,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { heading() },
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Kennzahl(stringResource(R.string.kal_soll), Formatierung.dauer(state.sollMonat), Modifier.weight(1f))
                Kennzahl(stringResource(R.string.kal_ist), Formatierung.dauer(state.istMonat), Modifier.weight(1f))
                Kennzahl(
                    stringResource(R.string.kal_saldo),
                    Formatierung.dauer(state.saldoMonat, vorzeichen = true),
                    Modifier.weight(1f).testTag("monatssaldo"),
                    farbe = saldoFarbe(state.saldoMonat, state.laufenderTag),
                )
            }
        }
    }
}

/** Fläche und Schrift einer Zelle: Feiertag vor Abwesenheit, sonst transparent. */
@Composable
private fun zellenFarben(tag: KalenderTag): Pair<Color, Color>? = when {
    !tag.imMonat -> null
    tag.feiertag != null -> LocalZusatzFarben.current.let { it.feiertag to it.aufFeiertag }
    tag.abwesenheit != null -> abwesenheitsFarben(tag.abwesenheit)
    else -> null
}

@Composable
private fun TagZelle(tag: KalenderTag, gewaehlt: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val farben = MaterialTheme.colorScheme
    val form = RoundedCornerShape(10.dp)
    val zelle = zellenFarben(tag)
    // An Abwesenheits- und Feiertagen ist ±0:00 der Normalfall – nur Abweichungen zeigen
    val saldo = tag.saldo?.takeIf { tag.imMonat && !(it.wieAngezeigt().isZero && (tag.abwesenheit != null || tag.feiertag != null)) }
    val beschreibung = listOfNotNull(
        Formatierung.datumLang(tag.datum),
        tag.feiertag?.let { stringResource(it.bezeichnung) },
        tag.abwesenheit?.let { stringResource(it.bezeichnung) + if (tag.abwesenheitHalb) " (½)" else "" },
        tag.zweiteAbwesenheit?.let { stringResource(it.bezeichnung) + " (½)" },
        if (tag.homeoffice) stringResource(R.string.heute_homeoffice) else null,
        saldo?.let { stringResource(R.string.kal_saldo_tag, Formatierung.dauer(it, vorzeichen = true)) },
        if (tag.offeneBuchung) stringResource(R.string.kal_offen_kurz) else null,
    ).joinToString(", ")
    val klickLabel = stringResource(if (gewaehlt || !tag.imMonat) R.string.kal_tag_oeffnen else R.string.kal_auswaehlen)
    Box(
        modifier
            .padding(2.dp)
            .then(if (gewaehlt) Modifier.border(2.dp, farben.onSurface, form) else Modifier)
            .background(zelle?.first ?: Color.Transparent, form)
            .clickable(onClickLabel = klickLabel, onClick = onClick)
            // Testkennung im selben Block: clearAndSetSemantics verwirft sonst auch das nachfolgende testTag
            .clearAndSetSemantics {
                contentDescription = beschreibung
                role = Role.Button
                selected = gewaehlt
                testTag = "tag_${tag.datum}"
            }
            .padding(3.dp),
    ) {
        val textFarbe = when {
            !tag.imMonat -> LocalZusatzFarben.current.nebenmonat
            zelle != null -> zelle.second
            !tag.arbeitstag -> farben.onSurfaceVariant
            else -> farben.onSurface
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Heute: Tageszahl im blauen Kreis – unabhängig von Auswahl und Zellfarbe erkennbar; wächst mit der Schrift
            Box(
                Modifier.defaultMinSize(24.dp, 24.dp).then(if (tag.heute) Modifier.background(farben.primary, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tag.datum.dayOfMonth.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (tag.heute) FontWeight.Bold else FontWeight.Normal,
                    color = if (tag.heute) farben.onPrimary else textFarbe,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
            // Kürzel bleibt neben der Farbe stehen, damit Arten auch ohne Farbsehen unterscheidbar sind
            if (tag.imMonat && (tag.abwesenheit != null || tag.homeoffice)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    tag.abwesenheit?.let {
                        // Zwei Hälften passen nicht in die Zelle: erstes Kürzel plus „+“, vollständig in Beschreibung, Detailzeile und Legende
                        Text(
                            stringResource(kuerzel(it)) + (if (tag.abwesenheitHalb) "½" else "") + (if (tag.zweiteAbwesenheit != null) "+" else ""),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = textFarbe,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (tag.homeoffice) Icon(Icons.Outlined.Home, contentDescription = null, tint = textFarbe, modifier = Modifier.size(12.dp))
                }
            }
            // Bei sehr großer Schrift passt der Saldo nicht mehr in die Zelle – er bleibt in Beschreibung und Detailzeile
            saldo?.takeIf { LocalDensity.current.fontScale < SALDO_AUSBLENDEN_AB }?.let {
                Text(
                    Formatierung.dauer(it, vorzeichen = true),
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        zelle != null -> zelle.second
                        // Heute ist ein Minus noch offen, keine Wertung
                        it.wieAngezeigt().isNegative && !tag.laeuft -> LocalZusatzFarben.current.negativ
                        else -> farben.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
        // Offene Buchung als Punkt in der Ecke – braucht keine eigene Zeile
        if (tag.offeneBuchung) {
            Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(6.dp).background(farben.error, CircleShape))
        }
    }
}

/** Detailzeile zum markierten Tag: was war, wann, wie viel – und der Weg in die Tagesansicht. */
@Composable
private fun TagDetail(tag: KalenderTag, onOeffnen: () -> Unit) {
    val farben = MaterialTheme.colorScheme
    val titel = listOfNotNull(
        Formatierung.wochentagDatum(tag.datum),
        tag.feiertag?.let { stringResource(it.bezeichnung) },
        tag.abwesenheit?.let { stringResource(it.bezeichnung) + if (tag.abwesenheitHalb) " ½" else "" },
        tag.zweiteAbwesenheit?.let { stringResource(it.bezeichnung) + " ½" },
        if (tag.homeoffice) stringResource(R.string.heute_homeoffice) else null,
    ).joinToString(" · ")
    val zeiten = tag.kommen?.let { k ->
        listOfNotNull(
            Formatierung.uhrzeit(k) + " – " + (tag.gehen?.let(Formatierung::uhrzeit) ?: stringResource(R.string.kal_offen_kurz)),
            tag.pause.takeIf { it > Duration.ZERO }?.let { stringResource(R.string.heute_pause_info_ohne_auto, Formatierung.dauer(it)) },
        ).joinToString(" · ")
    }
    val bilanz = when {
        tag.ist != null && (tag.ist > Duration.ZERO || tag.soll > Duration.ZERO) ->
            stringResource(R.string.zk_ist_von, Formatierung.dauer(tag.ist), Formatierung.dauer(tag.soll))
        tag.soll > Duration.ZERO -> stringResource(R.string.heute_zeitleiste_soll, Formatierung.dauer(tag.soll))
        tag.feiertag == null && tag.abwesenheit == null -> stringResource(R.string.kal_arbeitsfrei)
        else -> null
    }
    Flaeche(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp).testTag("tag_detail")) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titel, style = MaterialTheme.typography.titleSmall)
                zeiten?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = farben.onSurfaceVariant) }
                if (bilanz != null || tag.saldo != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        bilanz?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = farben.onSurfaceVariant) }
                        tag.saldo?.let {
                            Text(
                                Formatierung.dauer(it, vorzeichen = true),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = saldoFarbe(it, if (tag.laeuft) it else null),
                            )
                        }
                    }
                }
            }
            TextButton(onClick = onOeffnen, modifier = Modifier.testTag("tag_oeffnen")) {
                Text(stringResource(R.string.kal_tag_oeffnen))
            }
        }
    }
}

/** Farblegende: nur Arten, die im angezeigten Monat vorkommen – Farbfeld mit Kürzel, daneben der Name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legende(state: KalenderUiState) {
    val tage = state.wochen.flatten().filter { it.imMonat }
    val typen = AbwesenheitsTyp.entries.filter { typ -> tage.any { it.abwesenheit == typ || it.zweiteAbwesenheit == typ } }
    val feiertag = tage.any { it.feiertag != null }
    val homeoffice = tage.any { it.homeoffice }
    val offen = tage.any { it.offeneBuchung }
    if (typen.isEmpty() && !feiertag && !homeoffice && !offen) return
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 8.dp).testTag("legende"),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (feiertag) {
            val z = LocalZusatzFarben.current
            LegendenEintrag(stringResource(R.string.kal_legende_feiertag)) { Farbfeld(z.feiertag, z.aufFeiertag, "") }
        }
        typen.forEach { typ ->
            val (grund, schrift) = abwesenheitsFarben(typ)
            LegendenEintrag(stringResource(typ.bezeichnung)) { Farbfeld(grund, schrift, stringResource(kuerzel(typ))) }
        }
        if (homeoffice) {
            LegendenEintrag(stringResource(R.string.heute_homeoffice)) {
                Icon(Icons.Outlined.Home, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
        if (offen) {
            LegendenEintrag(stringResource(R.string.kal_legende_offen)) {
                Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape))
            }
        }
    }
}

@Composable
private fun LegendenEintrag(text: String, zeichen: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        zeichen()
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Farbfeld(grund: Color, schrift: Color, kuerzel: String) {
    Box(Modifier.defaultMinSize(26.dp, 20.dp).background(grund, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        if (kuerzel.isNotEmpty()) {
            Text(
                kuerzel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = schrift,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** Ab dieser Schriftskalierung (Android-Stufe „sehr groß“) zeigen Kalenderzellen keinen Saldo mehr. */
internal const val SALDO_AUSBLENDEN_AB = 1.5f

private fun kuerzel(typ: AbwesenheitsTyp): Int = when (typ) {
    AbwesenheitsTyp.URLAUB -> R.string.abw_kurz_urlaub
    AbwesenheitsTyp.GLEITTAG -> R.string.abw_kurz_gleittag
    AbwesenheitsTyp.KRANK -> R.string.abw_kurz_krank
    AbwesenheitsTyp.KIND_KRANK -> R.string.abw_kurz_kind_krank
    AbwesenheitsTyp.SONDERURLAUB -> R.string.abw_kurz_sonderurlaub
    AbwesenheitsTyp.DIENSTREISE -> R.string.abw_kurz_dienstreise
    AbwesenheitsTyp.SCHULUNG -> R.string.abw_kurz_schulung
}
