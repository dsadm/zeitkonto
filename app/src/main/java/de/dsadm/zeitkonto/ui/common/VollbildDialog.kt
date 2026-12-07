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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.dsadm.zeitkonto.R

/**
 * Vollbild-Dialog für Formulare mit mehreren Feldern: oben Schließen (✕), Titel und „Speichern“,
 * darunter der scrollbare Inhalt, der über der Tastatur bleibt.
 *
 * ✕, Zurück-Geste und Zurück-Taste schließen ohne Speichern – nach Änderungen ([geaendert]) erst
 * nach der Rückfrage „Änderungen verwerfen?“, sonst sofort.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VollbildDialog(
    titel: String,
    onSchliessen: () -> Unit,
    onSpeichern: () -> Unit,
    geaendert: Boolean,
    speichernTag: String = "vollbild_speichern",
    speichernAktiv: Boolean = true,
    inhalt: @Composable ColumnScope.() -> Unit,
) {
    var rueckfrage by rememberSaveable { mutableStateOf(false) }
    val schliessenAnfragen = { if (geaendert) rueckfrage = true else onSchliessen() }
    Dialog(
        onDismissRequest = schliessenAnfragen,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            modifier = Modifier.testTag("vollbild_dialog"),
            topBar = {
                TopAppBar(
                    title = { Text(titel) },
                    navigationIcon = {
                        IconButton(onClick = schliessenAnfragen, modifier = Modifier.testTag("vollbild_schliessen")) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.dialog_schliessen))
                        }
                    },
                    actions = {
                        TextButton(onClick = onSpeichern, enabled = speichernAktiv, modifier = Modifier.testTag(speichernTag)) {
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
        if (rueckfrage) {
            AlertDialog(
                onDismissRequest = { rueckfrage = false },
                title = { Text(stringResource(R.string.verwerfen_frage)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            rueckfrage = false
                            onSchliessen()
                        },
                        modifier = Modifier.testTag("verwerfen"),
                    ) { Text(stringResource(R.string.verwerfen)) }
                },
                dismissButton = {
                    TextButton(onClick = { rueckfrage = false }, modifier = Modifier.testTag("weiter_bearbeiten")) {
                        Text(stringResource(R.string.weiter_bearbeiten))
                    }
                },
            )
        }
    }
}
