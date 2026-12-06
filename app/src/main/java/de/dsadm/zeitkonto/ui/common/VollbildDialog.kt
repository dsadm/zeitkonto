package de.dsadm.zeitkonto.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.dsadm.zeitkonto.R

/**
 * Vollbild-Dialog für Formulare mit mehreren Feldern: oben Schließen (✕), Titel und „Speichern“,
 * darunter der scrollbare Inhalt, der über der Tastatur bleibt. Zurück schließt ohne Speichern.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VollbildDialog(
    titel: String,
    onSchliessen: () -> Unit,
    onSpeichern: () -> Unit,
    speichernTag: String = "vollbild_speichern",
    inhalt: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onSchliessen,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            modifier = Modifier.testTag("vollbild_dialog"),
            topBar = {
                TopAppBar(
                    title = { Text(titel) },
                    navigationIcon = {
                        IconButton(onClick = onSchliessen, modifier = Modifier.testTag("vollbild_schliessen")) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.dialog_schliessen))
                        }
                    },
                    actions = {
                        TextButton(onClick = onSpeichern, modifier = Modifier.testTag(speichernTag)) {
                            Text(stringResource(R.string.speichern))
                        }
                    },
                )
            },
        ) { innen ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(innen)
                    .consumeWindowInsets(innen)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = inhalt,
            )
        }
    }
}
