package de.dsadm.zeitkonto.ui.einstellungen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Flaeche
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.theme.LocalZusatzFarben

/** Ein antippbarer Wert im Profilsatz: angezeigter Text und was beim Tippen passiert. */
internal class ProfilWert(val text: String, val onClick: () -> Unit)

/**
 * „Dein Arbeitsprofil“: die Grundwerte als lesbare Sätze. Jeder hervorgehobene Wert ist ein Link,
 * der den passenden Bearbeitungsdialog öffnet – so sieht man ohne Suchen, was die App über einen weiß.
 */
@Composable
internal fun ProfilKarte(
    e: Einstellungen,
    state: EinstellungenUiState,
    onDialog: (Dialog) -> Unit,
    onNeuesModell: () -> Unit,
) {
    val modell = state.modelle.firstOrNull { it.aktuell }?.modell
    val bundesland = ProfilWert(stringResource(e.bundesland.bezeichnung)) { onDialog(Dialog.BUNDESLAND) }
    val maxArbeit = ProfilWert(stringResource(R.string.profil_stunden, Formatierung.dauer(e.maxTagesarbeitszeit))) {
        onDialog(Dialog.MAX_ARBEITSZEIT)
    }
    Flaeche(Modifier.fillMaxWidth().testTag("profil")) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.profil_titel),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (modell != null) {
                ProfilSatz(
                    stringResource(R.string.profil_arbeit),
                    ProfilWert(stringResource(R.string.profil_stunden, Formatierung.dauer(modell.wochenstunden)), onNeuesModell),
                    ProfilWert(verteilung(modell.stundenJeWochentag), onNeuesModell),
                    bundesland,
                )
            } else {
                ProfilSatz(stringResource(R.string.profil_arbeit_ohne_modell), bundesland)
            }
            if (e.pausenRegel.aktiv) {
                ProfilSatz(
                    stringResource(R.string.profil_pausen_an),
                    ProfilWert(stringResource(R.string.profil_pausen_an_wert)) { onDialog(Dialog.PAUSENSTUFEN) },
                    maxArbeit,
                )
            } else {
                ProfilSatz(stringResource(R.string.profil_pausen_aus), maxArbeit)
            }
            ProfilSatz(
                stringResource(R.string.profil_urlaub),
                ProfilWert(tageText(e.urlaubsanspruchJahr)) { onDialog(Dialog.URLAUBSANSPRUCH) },
                ProfilWert(Formatierung.datumKurz(e.verfallResturlaub.atYear(2000))) { onDialog(Dialog.VERFALL) },
            )
            ProfilSatz(
                stringResource(R.string.profil_konto),
                ProfilWert(Formatierung.datum(e.stichtag)) { onDialog(Dialog.STICHTAG) },
                ProfilWert(Formatierung.dauer(e.startsaldo, vorzeichen = true)) { onDialog(Dialog.STARTSALDO) },
            )
        }
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = LocalZusatzFarben.current.flaecheRand)
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.profil_tippen),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onNeuesModell, modifier = Modifier.testTag("neues_modell_profil")) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text(stringResource(R.string.profil_neues_modell), Modifier.padding(start = 4.dp))
            }
        }
    }
}

/**
 * Setzt [vorlage] („… %1$s … %2$s …“) mit den Werten als Links zusammen. Die Werte bleiben
 * zusammen (geschützte Leerzeichen) und tragen eine getönte Fläche, damit man sie als antippbar erkennt.
 */
@Composable
private fun ProfilSatz(vorlage: String, vararg werte: ProfilWert) {
    val farben = MaterialTheme.colorScheme
    val stil = TextLinkStyles(
        SpanStyle(color = farben.onPrimaryContainer, background = farben.primaryContainer, fontWeight = FontWeight.SemiBold),
    )
    val text = buildAnnotatedString {
        var pos = 0
        PLATZHALTER.findAll(vorlage).forEach { treffer ->
            append(vorlage.substring(pos, treffer.range.first))
            val wert = werte[treffer.groupValues[1].toInt() - 1]
            withLink(LinkAnnotation.Clickable(wert.text, stil) { wert.onClick() }) {
                append(NBSP + wert.text.replace(' ', NBSP) + NBSP)
            }
            pos = treffer.range.last + 1
        }
        append(vorlage.substring(pos))
    }
    Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 30.sp))
}

private val PLATZHALTER = Regex("%(\\d)\\\$s")
private const val NBSP = ' '

/**
 * Zugeklappte Fläche für das, was man einmal einrichtet und selten wieder anfasst.
 * Aufgeklappt folgen die Gruppen darunter.
 */
@Composable
internal fun Grundeinrichtung(offen: Boolean, onUmschalten: () -> Unit, inhalt: @Composable ColumnScope.() -> Unit) {
    val drehung by animateFloatAsState(if (offen) 180f else 0f, label = "pfeil")
    val zustand = stringResource(if (offen) R.string.aufgeklappt else R.string.zugeklappt)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Flaeche(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onUmschalten)
                    .semantics { stateDescription = zustand }
                    .testTag("grundeinrichtung")
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.grundeinrichtung_titel), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.grundeinrichtung_hinweis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.Outlined.ExpandMore, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.rotate(drehung),
                )
            }
        }
        AnimatedVisibility(offen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = inhalt)
        }
    }
}
