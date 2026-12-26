package de.dsadm.zeitkonto.ui.urlaub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitDialog
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.abwesenheitsFarben
import de.dsadm.zeitkonto.ui.common.Abschnitt
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.TextDialog
import de.dsadm.zeitkonto.ui.common.blaetternWischen
import de.dsadm.zeitkonto.ui.einstellungen.tageText
import de.dsadm.zeitkonto.ui.heute.HinweisKarte
import de.dsadm.zeitkonto.ui.theme.AbschnittStil
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import kotlin.math.ceil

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
            setzeAnspruch = viewModel::setzeJahresanspruch,
            setzeUebertrag = viewModel::setzeJahresuebertrag,
            setzeBereitsGenommen = viewModel::setzeBereitsGenommen,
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
    /** Werte des gewählten Jahres; `false` bei ungültiger Eingabe (der Dialog bleibt offen). */
    val setzeAnspruch: (String) -> Boolean = { true },
    val setzeUebertrag: (String) -> Boolean = { true },
    val setzeBereitsGenommen: (String) -> Boolean = { true },
)

/** Welcher Jahreswert gerade bearbeitet wird. */
private enum class JahresWert { ANSPRUCH, UEBERTRAG, GENOMMEN }

@Composable
fun UrlaubScreen(state: UrlaubUiState, aktionen: UrlaubAktionen, modifier: Modifier = Modifier) {
    val konto = state.konto
    if (state.laden || konto == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var bearbeitet by rememberSaveable { mutableStateOf<JahresWert?>(null) }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .blaetternWischen(aktionen.vorjahr.takeIf { state.vorjahrMoeglich }, aktionen.folgejahr)
            .testTag("urlaubsliste"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { JahrWahl(state, aktionen) }
        item { KontoKarte(state, konto, onBearbeiten = { bearbeitet = it }) }
        if (konto.verfallDroht) {
            item {
                HinweisKarte(
                    pluralStringResource(
                        R.plurals.url_verfall_droht_tage,
                        Formatierung.pluralAnzahl(konto.verfallen),
                        Formatierung.tage(konto.verfallen),
                        Formatierung.datum(konto.verfallsdatum),
                    ),
                    info = true,
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Abschnitt(stringResource(R.string.url_abwesenheiten), Modifier.weight(1f))
                val eintragen = stringResource(R.string.a11y_abwesenheit_eintragen)
                TextButton(
                    onClick = aktionen.eintragen,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.padding(top = 8.dp).semantics { contentDescription = eintragen }.testTag("eintragen"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.url_eintragen_kurz), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        // Geplantes zuerst (nächster Termin oben), danach Vergangenes (jüngstes oben)
        val geplant = state.bloecke.filter { it.inZukunft }.sortedBy { it.von }
        val vergangen = state.bloecke.filterNot { it.inZukunft }.sortedByDescending { it.von }
        item {
            if (state.bloecke.isEmpty()) {
                Text(stringResource(R.string.url_keine), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
            } else {
                Flaeche(Modifier.fillMaxWidth()) {
                    (geplant + vergangen).forEachIndexed { i, block ->
                        key(block.schluessel) {
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            BlockZeile(block, onBearbeiten = { aktionen.bearbeiten(block) }, onLoeschen = { aktionen.loeschenAnfragen(block) })
                        }
                    }
                }
            }
        }
        if (state.uebersicht.isNotEmpty()) item { UebersichtKarte(state.jahr, state.uebersicht) }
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
    bearbeitet?.let { JahresWertDialog(it, state, aktionen) { bearbeitet = null } }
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

/** Farben der Urlaubstage: genommen kräftig, geplant hell, Überziehung rot. */
private class UrlaubsFarben(val genommen: Color, val geplant: Color, val frei: Color, val ueberzogen: Color)

@Composable
private fun urlaubsFarben(): UrlaubsFarben {
    val f = MaterialTheme.colorScheme
    return UrlaubsFarben(genommen = f.primary, geplant = f.primary.copy(alpha = 0.45f), frei = f.outline, ueberzogen = f.error)
}

@Composable
private fun KontoKarte(state: UrlaubUiState, konto: UrlaubsKonto, onBearbeiten: (JahresWert) -> Unit) {
    val farben = MaterialTheme.colorScheme
    val tf = urlaubsFarben()
    val verfuegbar = konto.anspruch + konto.uebertrag - konto.verfallen
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp)) {
            Text(stringResource(R.string.url_rest).let(Formatierung::gross), style = AbschnittStil, color = farben.onSurfaceVariant)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
                Text(
                    Formatierung.tage(konto.rest),
                    style = MaterialTheme.typography.displayLarge,
                    color = if (konto.rest < 0) farben.error else farben.onSurface,
                    modifier = Modifier.alignByBaseline().testTag("rest"),
                )
                Text(
                    pluralStringResource(
                        R.plurals.url_tage_frei_von,
                        Formatierung.pluralAnzahl(konto.rest),
                        Formatierung.tage(verfuegbar),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = farben.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline().padding(start = 8.dp),
                )
            }
            UrlaubsPunkte(konto.genommen, konto.geplant, verfuegbar, tf, Modifier.padding(top = 14.dp))
            Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                PunktKennzahl(tf.genommen, null, stringResource(R.string.url_genommen), Formatierung.tage(konto.genommen), Modifier.weight(1f))
                PunktKennzahl(tf.geplant, null, stringResource(R.string.url_geplant), Formatierung.tage(konto.geplant), Modifier.weight(1f))
                PunktKennzahl(
                    null, tf.frei, stringResource(R.string.url_frei), Formatierung.tage(konto.rest), Modifier.weight(1f),
                    wertFarbe = if (konto.rest < 0) farben.error else Color.Unspecified,
                )
            }

            HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 4.dp), color = LocalZusatzFarben.current.flaecheRand)
            // Werte des Jahres: automatisch berechnet, bei Abweichung (z. B. laut Lohnabrechnung) von Hand überschreibbar
            val jk = state.jahreskonfig
            @Composable
            fun wert(manuell: Double?, berechnet: Double): String =
                if (manuell != null) stringResource(R.string.einst_wert_manuell, tageText(manuell))
                else stringResource(R.string.einst_wert_automatisch, tageText(berechnet))
            JahresZeile(stringResource(R.string.url_anspruch), wert(jk?.urlaubsanspruch, konto.anspruch), "jahr_anspruch") {
                onBearbeiten(JahresWert.ANSPRUCH)
            }
            JahresZeile(stringResource(R.string.url_uebertrag), wert(jk?.uebertragVorjahr, konto.uebertrag), "jahr_uebertrag") {
                onBearbeiten(JahresWert.UEBERTRAG)
            }
            JahresZeile(
                stringResource(R.string.einr_bereits_genommen),
                stringResource(R.string.einst_genommen_wert, tageText(jk?.bereitsGenommen ?: 0.0)),
                "jahr_genommen",
            ) { onBearbeiten(JahresWert.GENOMMEN) }
            if (konto.verfallen > 0) {
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.url_verfallen), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(Formatierung.MINUS + tageText(konto.verfallen), style = MaterialTheme.typography.bodyMedium, color = farben.onSurfaceVariant)
                }
            }
            Text(
                stringResource(R.string.einst_jahr_hinweis),
                style = MaterialTheme.typography.bodySmall,
                color = farben.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
        }
    }
}

/**
 * Ein Punkt je Urlaubstag des Jahres: genommen gefüllt, geplant hell, frei als Ring; halbe Tage als
 * halb gefüllter Punkt, Überziehung rot. Rein grafisch – die Kennzahlen darunter tragen die Zahlen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UrlaubsPunkte(genommen: Double, geplant: Double, verfuegbar: Double, tf: UrlaubsFarben, modifier: Modifier = Modifier) {
    val belegt = genommen + geplant
    val anzahl = ceil(maxOf(verfuegbar, belegt)).toInt().coerceIn(0, 400)
    if (anzahl == 0) return
    FlowRow(
        modifier.fillMaxWidth().testTag("urlaub_punkte").clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(anzahl) { i ->
            Canvas(Modifier.size(14.dp)) {
                val r = size.minDimension / 2
                val mitte = Offset(size.width / 2, size.height / 2)
                // Anteile dieses Tages [i, i+1): genommen, geplant, darüber hinaus über dem Verfügbaren rot
                fun anteil(von: Double, bis: Double) = (minOf(bis, i + 1.0) - maxOf(von, i.toDouble())).coerceIn(0.0, 1.0).toFloat()
                var x = 0f
                listOf(
                    anteil(0.0, minOf(genommen, verfuegbar)) to tf.genommen,
                    anteil(minOf(genommen, verfuegbar), minOf(belegt, verfuegbar)) to tf.geplant,
                    anteil(verfuegbar, belegt) to tf.ueberzogen,
                ).forEach { (a, farbe) ->
                    if (a > 0f) {
                        clipRect(left = x * size.width, right = (x + a) * size.width) { drawCircle(farbe, r, mitte) }
                        x += a
                    }
                }
                if (x < 1f) {
                    val strich = 1.5.dp.toPx()
                    clipRect(left = x * size.width) { drawCircle(tf.frei, r - strich / 2, mitte, style = Stroke(strich)) }
                }
            }
        }
    }
}

/** Kennzahl mit Farbpunkt als Legende (gefüllt oder – für „frei“ – als Ring). */
@Composable
private fun PunktKennzahl(
    fuellung: Color?,
    ring: Color?,
    label: String,
    wert: String,
    modifier: Modifier = Modifier,
    wertFarbe: Color = Color.Unspecified,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(10.dp)) {
                val r = size.minDimension / 2
                if (fuellung != null) drawCircle(fuellung, r)
                if (ring != null) drawCircle(ring, r - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Text(
            wert,
            style = MaterialTheme.typography.titleMedium,
            color = if (wertFarbe == Color.Unspecified) MaterialTheme.colorScheme.onSurface else wertFarbe,
        )
    }
}

@Composable
private fun JahresZeile(label: String, wert: String, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = stringResource(R.string.url_aendern), onClick = onClick).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(wert, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.End)
    }
}

@Composable
private fun JahresWertDialog(wert: JahresWert, state: UrlaubUiState, aktionen: UrlaubAktionen, onSchliessen: () -> Unit) {
    val jk = state.jahreskonfig
    val fehlerTage = stringResource(R.string.fehler_tage)
    when (wert) {
        JahresWert.ANSPRUCH -> TextDialog(
            stringResource(R.string.einst_jahr_anspruch, state.jahr), jk?.urlaubsanspruch?.let(Formatierung::tageEingabe).orEmpty(),
            hinweis = stringResource(R.string.einst_leer_berechnet), fehlertext = fehlerTage, tastatur = KeyboardType.Decimal,
            onSpeichern = aktionen.setzeAnspruch, onSchliessen = onSchliessen,
        )
        JahresWert.UEBERTRAG -> TextDialog(
            stringResource(R.string.einst_jahr_uebertrag, state.jahr), jk?.uebertragVorjahr?.let(Formatierung::tageEingabe).orEmpty(),
            hinweis = stringResource(R.string.einst_leer_berechnet), fehlertext = stringResource(R.string.fehler_tage_vorzeichen),
            tastatur = KeyboardType.Text, onSpeichern = aktionen.setzeUebertrag, onSchliessen = onSchliessen,
        )
        JahresWert.GENOMMEN -> TextDialog(
            stringResource(R.string.einst_jahr_genommen, state.jahr), Formatierung.tageEingabe(jk?.bereitsGenommen ?: 0.0),
            hinweis = stringResource(R.string.einr_bereits_genommen_hinweis), fehlertext = fehlerTage, tastatur = KeyboardType.Decimal,
            onSpeichern = aktionen.setzeBereitsGenommen, onSchliessen = onSchliessen,
        )
    }
}

/** Jahresübersicht: wie viele Tage Urlaub, Gleittage usw. genommen bzw. geplant sind. */
@Composable
private fun UebersichtKarte(jahr: Int, zeilen: List<UebersichtZeile>) {
    val farben = MaterialTheme.colorScheme
    Flaeche(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("uebersicht")) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
            Text(
                stringResource(R.string.url_uebersicht, jahr).let(Formatierung::gross),
                style = AbschnittStil,
                color = farben.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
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

/** Farbiges Etikett je Abwesenheitsart – der Text bleibt, Farbe allein trägt keine Bedeutung. */
@Composable
private fun TypEtikett(typ: AbwesenheitsTyp) {
    val (grund, schrift) = abwesenheitsFarben(typ)
    Surface(shape = RoundedCornerShape(8.dp), color = grund, contentColor = schrift) {
        Text(
            stringResource(typ.bezeichnung),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Abwesenheit: Tippen öffnet sie zum Ändern, der Papierkorb löscht (mit Rückfrage). */
@Composable
private fun BlockZeile(block: AbwesenheitsBlock, onBearbeiten: () -> Unit, onLoeschen: () -> Unit) {
    val details = buildList {
        add(pluralStringResource(R.plurals.tage, block.anzahlTage, block.anzahlTage))
        if (block.inZukunft) add(stringResource(R.string.url_info_geplant))
        if (block.umfang == Umfang.HALB) add(stringResource(R.string.umfang_halb))
        // Nur erwähnen, wenn die Urlaubstage von der Tageanzahl abweichen (z. B. halbe Tage, Krank im Urlaub)
        if (block.typ == AbwesenheitsTyp.URLAUB && block.urlaubstage != block.anzahlTage.toDouble()) {
            add(pluralStringResource(R.plurals.url_urlaubstage, Formatierung.pluralAnzahl(block.urlaubstage), Formatierung.tage(block.urlaubstage)))
        }
        block.notiz?.let(::add)
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.url_aendern), onClick = onBearbeiten)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
            .testTag("block_${block.schluessel}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.widthIn(min = 84.dp)) { TypEtikett(block.typ) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(Formatierung.zeitraum(block.von, block.bis), style = MaterialTheme.typography.bodyLarge)
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onLoeschen) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(
                    R.string.a11y_loeschen,
                    stringResource(block.typ.bezeichnung) + " " + Formatierung.zeitraum(block.von, block.bis),
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
