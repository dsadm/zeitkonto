package de.dsadm.zeitkonto.ui.sperre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.common.AppLogo
import kotlinx.coroutines.launch

/** Vollflächige Sperre; fragt beim Erscheinen einmal automatisch die Geräteanmeldung ab. */
@Composable
fun SperrBildschirm(onEntsperrt: () -> Unit) {
    val auth = LocalAuthentifizierer.current
    val scope = rememberCoroutineScope()
    val titel = stringResource(R.string.sperre_prompt_titel)
    val untertitel = stringResource(R.string.sperre_prompt_untertitel)
    val entsperren: () -> Unit = {
        scope.launch { if (auth.authentifizieren(titel, untertitel)) onEntsperrt() }
    }
    LaunchedEffect(Unit) { entsperren() }
    Surface(Modifier.fillMaxSize().testTag("sperre"), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppLogo()
            Text(stringResource(R.string.sperre_titel), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.sperre_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = entsperren, modifier = Modifier.height(52.dp).testTag("entsperren")) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.padding(end = ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.sperre_entsperren))
            }
        }
    }
}
