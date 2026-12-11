package de.dsadm.zeitkonto.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben

/* ---------- Bausteine der Einstellungsliste ---------- */

val IconBreite = 24.dp

/** Abschnittsüberschrift plus Fläche, in der die Zeilen einer Gruppe liegen. */
@Composable
fun Gruppe(titel: Int, inhalt: @Composable ColumnScope.() -> Unit) {
    Column {
        Abschnitt(stringResource(titel), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp))
        Flaeche(Modifier.fillMaxWidth()) { Column(Modifier.padding(vertical = 4.dp), content = inhalt) }
    }
}

/** Feine Trennlinie, bündig mit dem Text (nicht unter dem Icon). */
@Composable
fun Trenner(einzug: androidx.compose.ui.unit.Dp = 56.dp) {
    HorizontalDivider(Modifier.padding(start = einzug), color = LocalZusatzFarben.current.flaecheRand)
}

/**
 * Eine Einstellung: Titel, aktueller Wert darunter, optional Icon links und Pfeil (führt zu
 * einer eigenen Seite) oder eigenes Element rechts. [eingerueckt] ordnet die Zeile der
 * vorherigen unter (kein Icon, Text bündig mit dem Titel darüber).
 */
// Wert und Icon stehen bewusst vor dem Modifier: so lesen sich die vielen Aufrufe positionell.
@Suppress("ModifierParameter")
@Composable
fun Zeile(
    titel: String,
    wert: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    weiter: Boolean = false,
    akzent: Boolean = false,
    eingerueckt: Boolean = false,
    wertFarbe: Color = Color.Unspecified,
    rechts: (@Composable () -> Unit)? = null,
    /** `false`: sichtbar gesperrt (blass, nicht antippbar), z. B. während ein Vorgang läuft. */
    aktiv: Boolean = true,
    onClick: () -> Unit,
) {
    val farbe = if (akzent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = modifier.clickable(enabled = aktiv, onClick = onClick).alpha(if (aktiv) 1f else 0.38f),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leitIcon(icon, eingerueckt, if (akzent) farbe else null),
        supportingContent = wert?.let { { Text(it, color = wertFarbe) } },
        trailingContent = rechts ?: if (weiter) {
            { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else null,
    ) { Text(titel, color = farbe) }
}

@Composable
fun Schalter(
    titel: Int,
    hinweis: Int?,
    wert: Boolean,
    icon: ImageVector? = null,
    eingerueckt: Boolean = false,
    onAendern: (Boolean) -> Unit,
) = Schalter(titel, hinweis?.let { stringResource(it) }, wert, icon, eingerueckt, onAendern)

/** Schalter mit frei gesetztem Untertitel – meist der aktuelle Zustand („Aus“, „Täglich um 18:00“). */
@Composable
fun Schalter(
    titel: Int,
    zustand: String?,
    wert: Boolean,
    icon: ImageVector? = null,
    eingerueckt: Boolean = false,
    onAendern: (Boolean) -> Unit,
) {
    // Eine Einheit für TalkBack: Titel, Zustand und Schalter werden zusammen vorgelesen
    ListItem(
        modifier = Modifier.toggleable(value = wert, role = Role.Switch, onValueChange = onAendern),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leitIcon(icon, eingerueckt, null),
        supportingContent = zustand?.let { { Text(it) } },
        trailingContent = { Switch(wert, onCheckedChange = null) },
    ) { Text(stringResource(titel)) }
}

/**
 * Zeile mit zwei Tippzielen: links (Titel, Zustand) öffnet die Details, rechts schaltet
 * der Schalter – getrennt durch eine senkrechte Linie. Für TalkBack zwei Ziele wie in den
 * Android-Einstellungen; der Schalter trägt dafür den Titel als Beschriftung.
 */
@Suppress("ModifierParameter")
@Composable
fun SchalterZeile(
    titel: Int,
    zustand: String,
    wert: Boolean,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    zustandFarbe: Color = Color.Unspecified,
    onAendern: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val titelText = stringResource(titel)
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leitIcon(icon, false, null),
        supportingContent = { Text(zustand, color = zustandFarbe) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VerticalDivider(Modifier.height(32.dp).padding(end = 16.dp), color = LocalZusatzFarben.current.flaecheRand)
                Switch(wert, onCheckedChange = onAendern, modifier = Modifier.semantics { contentDescription = titelText })
            }
        },
    ) { Text(titelText) }
}

/** Erklärender Text am Ende einer Gruppe, mit Linie darüber. */
@Composable
fun Fusszeile(text: String) {
    HorizontalDivider(Modifier.padding(top = 4.dp), color = LocalZusatzFarben.current.flaecheRand)
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
    )
}

fun leitIcon(icon: ImageVector?, eingerueckt: Boolean, farbe: Color?): (@Composable () -> Unit)? = when {
    icon != null -> {
        { Icon(icon, contentDescription = null, tint = farbe ?: MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    eingerueckt -> {
        { Spacer(Modifier.size(IconBreite)) }
    }
    else -> null
}
