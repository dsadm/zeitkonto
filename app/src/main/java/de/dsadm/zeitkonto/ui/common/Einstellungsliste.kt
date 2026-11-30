package de.dsadm.zeitkonto.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
    rechts: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val farbe = if (akzent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leitIcon(icon, eingerueckt, if (akzent) farbe else null),
        supportingContent = wert?.let { { Text(it) } },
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
) {
    ListItem(
        modifier = Modifier.clickable { onAendern(!wert) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leitIcon(icon, eingerueckt, null),
        supportingContent = hinweis?.let { { Text(stringResource(it)) } },
        trailingContent = { Switch(wert, onCheckedChange = onAendern) },
    ) { Text(stringResource(titel)) }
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
