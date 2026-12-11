package de.dsadm.zeitkonto.ui.sperre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.common.AppLogo
import kotlinx.coroutines.launch

/**
 * Vollflächige Sperre; fragt beim Erscheinen einmal automatisch die Geräteanmeldung ab.
 * Hat das Gerät keine Displaysperre (mehr), kann keine Anmeldung gelingen: Dann erklärt der Bildschirm das und
 * bietet an, eine Displaysperre einzurichten oder die App-Sperre auszuschalten. Geprüft wird bei jeder Rückkehr,
 * etwa aus den Android-Einstellungen.
 */
@Composable
fun SperrBildschirm(onEntsperrt: () -> Unit, onSperreAusschalten: () -> Unit = {}, onDisplaysperreEinrichten: () -> Unit = {}) {
    val auth = LocalAuthentifizierer.current
    val scope = rememberCoroutineScope()
    val titel = stringResource(R.string.sperre_prompt_titel)
    val untertitel = stringResource(R.string.sperre_prompt_untertitel)
    var eingerichtet by remember { mutableStateOf(auth.anmeldungEingerichtet()) }
    LifecycleResumeEffect(auth) {
        eingerichtet = auth.anmeldungEingerichtet()
        onPauseOrDispose {}
    }
    val entsperren: () -> Unit = {
        scope.launch { if (auth.authentifizieren(titel, untertitel)) onEntsperrt() }
    }
    LaunchedEffect(eingerichtet) { if (eingerichtet) entsperren() }
    Surface(Modifier.fillMaxSize().testTag("sperre"), color = MaterialTheme.colorScheme.surface) {
        // Scrollbar: Im Querformat oder bei großer Schrift blieben die Knöpfe sonst unerreichbar.
        // Mindestens bildschirmhoch, damit der Inhalt zentriert bleibt, solange er passt.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val hoehe = maxHeight
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = hoehe).safeDrawingPadding().padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppLogo()
                Text(stringResource(R.string.sperre_titel), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(if (eingerichtet) R.string.sperre_text else R.string.sperre_keine_displaysperre),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = if (eingerichtet) Modifier else Modifier.testTag("keine_displaysperre"),
                )
                if (eingerichtet) {
                    Button(onClick = entsperren, modifier = Modifier.heightIn(min = 52.dp).testTag("entsperren")) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.padding(end = ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.sperre_entsperren))
                    }
                } else {
                    Button(onClick = onDisplaysperreEinrichten, modifier = Modifier.heightIn(min = 52.dp).testTag("displaysperre_einrichten")) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.padding(end = ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.sperre_displaysperre_einrichten))
                    }
                    TextButton(onClick = onSperreAusschalten, modifier = Modifier.testTag("sperre_ausschalten")) {
                        Text(stringResource(R.string.sperre_ausschalten))
                    }
                }
            }
        }
    }
}
