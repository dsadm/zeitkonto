package de.dsadm.zeitkonto.ui.common

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import de.dsadm.zeitkonto.ui.theme.AbschnittStil
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben
import java.time.Duration

/*
 * Gemeinsame Bausteine für ein ruhiges, einheitliches Layout: Inhalte liegen auf hellen
 * Flächen mit feiner Kontur (keine Schatten), Abschnitte haben kleine Versal-Überschriften.
 */

/** Inhaltsfläche (ersetzt die graue Standard-Card). */
@Composable
fun Flaeche(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val z = LocalZusatzFarben.current
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = z.flaeche, contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.dp, z.flaecheRand),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content,
    )
}

/** Kleine Abschnittsüberschrift in Versalien. */
@Composable
fun Abschnitt(titel: String, modifier: Modifier = Modifier) {
    Text(
        Formatierung.gross(titel),
        style = AbschnittStil,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp).semantics { heading() }.testTag("abschnitt"),
    )
}

/** Fehlertext, den TalkBack beim Erscheinen ansagt (nicht erst, wenn man ihn ansteuert). */
fun Modifier.fehlerAnsage(): Modifier = semantics { liveRegion = LiveRegionMode.Polite }

/** Abschnittsüberschrift für Listen ohne Außenabstand (Einstellungen, Sicherung). */
@Composable
fun ListenAbschnitt(titel: Int) {
    Abschnitt(stringResource(titel), Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp))
}

/**
 * Fläche und Schrift je Abwesenheitsart – gleich in den Etiketten der Urlaubsseite und im Kalender.
 * Die Farbe trägt nie allein die Bedeutung: daneben steht immer Name oder Kürzel.
 */
@Composable
fun abwesenheitsFarben(typ: AbwesenheitsTyp): Pair<Color, Color> {
    val f = MaterialTheme.colorScheme
    return when (typ) {
        AbwesenheitsTyp.URLAUB -> f.primaryContainer to f.onPrimaryContainer
        AbwesenheitsTyp.GLEITTAG -> f.tertiaryContainer to f.onTertiaryContainer
        AbwesenheitsTyp.KRANK, AbwesenheitsTyp.KIND_KRANK -> f.inverseSurface to f.inverseOnSurface
        AbwesenheitsTyp.SONDERURLAUB -> f.secondaryContainer to f.onSecondaryContainer
        AbwesenheitsTyp.DIENSTREISE, AbwesenheitsTyp.SCHULUNG -> f.surfaceContainerHighest to f.onSurface
    }
}

/**
 * „(+1)“ liest TalkBack als „plus eins“ – vorgelesen wird stattdessen „(Folgetag)“; ein Saldo wie
 * „+1:00“ bleibt unberührt.
 */
@Composable
fun mitGesprochenemFolgetag(text: String): String = text.replace("(+1)", stringResource(R.string.tag_folgetag))

/** Zeigt [angezeigt], lässt Bedienhilfen aber [gesprochen] lesen (nur, wenn sich beides unterscheidet). */
fun Modifier.vorgelesenAls(angezeigt: String, gesprochen: String): Modifier =
    if (angezeigt == gesprochen) this else clearAndSetSemantics { text = AnnotatedString(gesprochen) }

/**
 * Auf ganze Minuten gekürzt – so, wie [Formatierung.dauer] den Wert anzeigt. Gestempelte Zeiten haben
 * Sekunden; ein Saldo von −20 s erscheint als „0:00“ und darf dann auch nicht als Minus gefärbt werden.
 */
fun Duration.wieAngezeigt(): Duration = Duration.ofMinutes(toMinutes())

/** Plus dezent grün, Minus dezent rot, null neutral. */
@Composable
fun saldoFarbe(saldo: Duration): Color {
    val z = LocalZusatzFarben.current
    val angezeigt = saldo.wieAngezeigt()
    return when {
        angezeigt.isNegative -> z.negativ
        angezeigt.isZero -> MaterialTheme.colorScheme.onSurface
        else -> z.positiv
    }
}

/**
 * Ein Minus, das allein vom noch offenen heutigen Tag kommt: Der Tag läuft noch (oder hat noch nicht begonnen),
 * das Minus ist „noch offen“ und keine Wertung. [laufenderTag] ist der Saldo des heutigen Tages, solange er
 * läuft, sonst `null`. War die Summe schon ohne den heutigen Tag im Minus, bleibt sie eine echte Wertung.
 */
fun minusNurVomLaufendenTag(saldo: Duration, laufenderTag: Duration?): Boolean =
    laufenderTag != null && saldo.wieAngezeigt().isNegative && !(saldo - laufenderTag).wieAngezeigt().isNegative

/** Wie [saldoFarbe], aber neutral, solange das Minus nur vom laufenden Tag kommt. */
@Composable
fun saldoFarbe(saldo: Duration, laufenderTag: Duration?): Color =
    if (minusNurVomLaufendenTag(saldo, laufenderTag)) MaterialTheme.colorScheme.onSurfaceVariant else saldoFarbe(saldo)

/** Kurze Beschriftung über einem Wert (z. B. „Tagessaldo“ über „-3:48“). */
@Composable
fun Kennzahl(label: String, wert: String, modifier: Modifier = Modifier, farbe: Color = Color.Unspecified, zentriert: Boolean = false) {
    androidx.compose.foundation.layout.Column(modifier, horizontalAlignment = if (zentriert) Alignment.CenterHorizontally else Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            wert,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = if (farbe == Color.Unspecified) MaterialTheme.colorScheme.onSurface else farbe,
        )
    }
}

/** App-Logo wie im Launcher: Vordergrund des Adaptive Icons (108 dp, sichtbar 72 dp) auf Dunkelblau. */
@Composable
fun AppLogo(groesse: Dp = 72.dp) {
    Box(
        Modifier.size(groesse).clip(MaterialTheme.shapes.large).background(colorResource(R.color.ic_launcher_background)),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(groesse * 1.5f))
    }
}
