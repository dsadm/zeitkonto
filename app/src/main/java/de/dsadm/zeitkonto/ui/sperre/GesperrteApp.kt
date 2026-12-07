package de.dsadm.zeitkonto.ui.sperre

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Die App unter der App-Sperre. Die Sperre liegt *über* der App, statt sie zu ersetzen: Seite,
 * Navigation und offene Formulare bleiben erhalten, nach dem Entsperren ist man dort, wo man war.
 *
 * Solange gesperrt ist, ist die App unsichtbar und für TalkBack nicht erreichbar; die Sperre selbst
 * ist ein eigenes Vollbild-Fenster, das auch über offenen Dialogen der App liegt.
 *
 * @param gesperrt `null`, solange die Einstellung noch lädt – dann wird noch nichts gezeigt.
 * @param onZurueck Zurück auf der Sperre (verlässt die App, ohne sie zu beenden).
 */
@Composable
fun GesperrteApp(
    gesperrt: Boolean?,
    sperre: @Composable () -> Unit,
    onZurueck: () -> Unit,
    app: @Composable (gesperrt: Boolean) -> Unit,
) {
    if (gesperrt == null) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Box(Modifier.fillMaxSize()) }
        return
    }
    Box(
        Modifier
            .fillMaxSize()
            .testTag("app_inhalt")
            .then(if (gesperrt) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier),
    ) {
        app(gesperrt)
    }
    if (gesperrt) {
        // Nach der App zusammengesetzt: Das Fenster entsteht nach ihren Dialogen und liegt damit obenauf
        Dialog(
            onDismissRequest = onZurueck,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnClickOutside = false,
            ),
        ) {
            sperre()
        }
    }
}
