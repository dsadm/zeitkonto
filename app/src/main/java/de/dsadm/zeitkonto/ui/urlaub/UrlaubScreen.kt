package de.dsadm.zeitkonto.ui.urlaub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.rememberLazyListState
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import de.dsadm.zeitkonto.ui.theme.AbschnittStil
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ListItemDefaults
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
            bearbeiten = viewModel::bearbeiten,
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
    val bearbeiten: (AbwesenheitsBlock) -> Unit = {},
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
    val liste = rememberLazyListState()
    // Beim Scrollen schrumpft der Knopf auf das Symbol (wie beim Zeitkonto)
    val knopfAusgeklappt by remember { derivedStateOf { liste.firstVisibleItemIndex == 0 } }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = liste,
            modifier = Modifier
                .fillMaxSize()
                .blaetternWischen(aktionen.vorjahr.takeIf { state.vorjahrMoeglich }, aktionen.folgejahr)
                .testTag("urlaubsliste"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { JahrWahl(state, aktionen) }
            item { KontoKarte(konto) }
            if (state.uebersicht.isNotEmpty()) item { UebersichtKarte(state.jahr, state.uebersicht) }
            if (konto.verfallDroht) {
                item {
                    HinweisKarte(
                        stringResource(R.string.url_verfall_droht, Formatierung.tage(konto.verfallen), Formatierung.datum(konto.verfallsdatum)),
                    )
                }
            }
            // Geplantes zuerst (nächster Termin oben), danach Vergangenes (jüngstes oben)
            val geplant = state.bloecke.filter { it.inZukunft }.sortedBy { it.von }
            val vergangen = state.bloecke.filterNot { it.inZukunft }.sortedByDescending { it.von }
            if (state.bloecke.isEmpty()) {
                item { Abschnitt(stringResource(R.string.url_abwesenheiten)) }
                item { Text(stringResource(R.string.url_keine), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            listOf(R.string.url_abschnitt_geplant to geplant, R.string.url_abschnitt_vergangen to vergangen).forEach { (titel, liste) ->
                if (liste.isNotEmpty()) {
                    item(key = "kopf_$titel") { Abschnitt(stringResource(titel)) }
                    items(liste, key = { it.schluessel }) { block ->
                        BlockZeile(block, onBearbeiten = { aktionen.bearbeiten(block) }, onLoeschen = { aktionen.loeschenAnfragen(block) })
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = aktionen.eintragen,
            expanded = knopfAusgeklappt,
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
            state.jahr.toString(),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).testTag("jahr"),
        )
        IconButton(onClick = aktionen.folgejahr) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.url_folgejahr))
        }
    }
}

@Composable
private fun KontoKarte(konto: UrlaubsKonto) {
    val farben = MaterialTheme.colorScheme
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp)) {
            Text(stringResource(R.string.url_rest).let(Formatierung::gross), style = AbschnittStil, color = farben.onSurfaceVariant)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
                Text(
                    Formatierung.tage(konto.rest),
                    style = MaterialTheme.typography.displayLarge,
                    color = if (konto.rest < 0) farben.error else farben.onSurface,
                    modifier = Modifier.alignByBaseline().testTag("rest"),
                )
                Text(
                    stringResource(if (konto.rest == 1.0) R.string.url_einheit_tag else R.string.url_einheit_tage),
                    style = MaterialTheme.typography.titleMedium,
                    color = farben.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline().padding(start = 6.dp),
                )
            }
            VerbrauchsBalken(konto)

            HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 8.dp), color = LocalZusatzFarben.current.flaecheRand)
            // Als Rechnung lesbar: Anspruch + Übertrag − Verfallen − Genommen − Geplant = Rest
            Zeile(stringResource(R.string.url_anspruch), Formatierung.tage(konto.anspruch))
            Zeile(
                stringResource(R.string.url_uebertrag),
                if (konto.uebertrag < 0) "−" + Formatierung.tage(-konto.uebertrag) else "+" + Formatierung.tage(konto.uebertrag),
            )
            if (konto.verfallen > 0) Zeile(stringResource(R.string.url_verfallen), "−" + Formatierung.tage(konto.verfallen))
            Zeile(stringResource(R.string.url_genommen), "−" + Formatierung.tage(konto.genommen))
            Zeile(stringResource(R.string.url_geplant), "−" + Formatierung.tage(konto.geplant))
        }
    }
}

/** Anteil von genommen (voll) und geplant (hell) am verfügbaren Urlaub – derselbe Balken wie beim Zeitkonto. */
@Composable
private fun VerbrauchsBalken(konto: UrlaubsKonto) {
    val farben = MaterialTheme.colorScheme
    val verfuegbar = konto.anspruch + konto.uebertrag - konto.verfallen
    if (verfuegbar <= 0) return
    val genommen = (konto.genommen / verfuegbar).toFloat().coerceIn(0f, 1f)
    val bisGeplant = ((konto.genommen + konto.geplant) / verfuegbar).toFloat().coerceIn(0f, 1f)
    Box(
        Modifier.padding(top = 16.dp).fillMaxWidth().height(8.dp).clip(CircleShape)
            .background(farben.surfaceContainerHigh).testTag("urlaub_balken"),
    ) {
        if (bisGeplant > 0f) Box(Modifier.fillMaxWidth(bisGeplant).fillMaxHeight().clip(CircleShape).background(farben.primary.copy(alpha = 0.35f)))
        if (genommen > 0f) Box(Modifier.fillMaxWidth(genommen).fillMaxHeight().clip(CircleShape).background(farben.primary))
    }
}

/** Jahresübersicht: wie viele Tage Urlaub, Gleittage usw. genommen bzw. geplant sind. */
@Composable
private fun UebersichtKarte(jahr: Int, zeilen: List<UebersichtZeile>) {
    val farben = MaterialTheme.colorScheme
    Flaeche(Modifier.fillMaxWidth().testTag("uebersicht")) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
            Text(
                stringResource(R.string.url_uebersicht, jahr).let(Formatierung::gross),
                style = AbschnittStil,
                color = farben.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            UebersichtReihe(
                "",
                stringResource(R.string.url_genommen),
                stringResource(R.string.url_geplant),
                MaterialTheme.typography.labelMedium,
                farben.onSurfaceVariant,
            )
            zeilen.forEach { z ->
                UebersichtReihe(
                    stringResource(z.typ.bezeichnung),
                    Formatierung.tage(z.genommen),
                    Formatierung.tage(z.geplant),
                    MaterialTheme.typography.bodyLarge,
                    farben.onSurface,
                    Modifier.testTag("uebersicht_${z.typ.name}"),
                )
            }
        }
    }
}

@Composable
private fun UebersichtReihe(
    label: String,
    genommen: String,
    geplant: String,
    stil: TextStyle,
    farbe: Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(genommen, style = stil, color = farbe, textAlign = TextAlign.End, modifier = Modifier.width(88.dp))
        Text(geplant, style = stil, color = farbe, textAlign = TextAlign.End, modifier = Modifier.width(88.dp))
    }
}

@Composable
private fun Zeile(label: String, wert: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).alignByBaseline(),
        )
        Text(wert, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alignByBaseline())
    }
}

/** Abwesenheit: Tippen öffnet sie zum Ändern, der Papierkorb löscht (mit Rückfrage). */
@Composable
private fun BlockZeile(block: AbwesenheitsBlock, onBearbeiten: () -> Unit, onLoeschen: () -> Unit) {
    val typ = stringResource(block.typ.bezeichnung)
    val details = buildList {
        add(pluralStringResource(R.plurals.tage, block.anzahlTage, block.anzahlTage))
        if (block.umfang == Umfang.HALB) add(stringResource(R.string.umfang_halb))
        // Nur erwähnen, wenn die Urlaubstage von der Tageanzahl abweichen (z. B. halbe Tage, Krank im Urlaub)
        if (block.typ == AbwesenheitsTyp.URLAUB && block.urlaubstage != block.anzahlTage.toDouble()) {
            add(stringResource(R.string.url_urlaubstage, Formatierung.tage(block.urlaubstage)))
        }
        block.notiz?.let(::add)
    }.joinToString(" · ")
    Flaeche(Modifier.fillMaxWidth()) {
        ListItem(
            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.url_aendern), onClick = onBearbeiten),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = { Text(details) },
            trailingContent = {
                IconButton(onClick = onLoeschen) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.loeschen), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        ) { Text("$typ: ${Formatierung.zeitraum(block.von, block.bis)}") }
    }
}
