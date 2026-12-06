package de.dsadm.zeitkonto.ui.anleitung

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.dsadm.zeitkonto.R

/** Kapitel der Anleitung in Lesereihenfolge: Überschrift und Text (Absätze durch Leerzeile getrennt). */
private val KAPITEL = listOf(
    R.string.anleitung_stempeln_titel to R.string.anleitung_stempeln_text,
    R.string.anleitung_pausen_titel to R.string.anleitung_pausen_text,
    R.string.anleitung_konto_titel to R.string.anleitung_konto_text,
    R.string.anleitung_urlaub_titel to R.string.anleitung_urlaub_text,
    R.string.anleitung_korrigieren_titel to R.string.anleitung_korrigieren_text,
    R.string.anleitung_sicherung_titel to R.string.anleitung_sicherung_text,
    R.string.anleitung_daten_titel to R.string.anleitung_daten_text,
)

/** „So funktioniert Zeitkonto“: reine Textseite, erreichbar über das Menü und „Über Zeitkonto“. */
@Composable
fun AnleitungScreen() {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 40.dp)
            .testTag("anleitung"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.anleitung_titel),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.anleitung_einleitung),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        KAPITEL.forEach { (titel, text) -> Kapitel(titel, text) }
    }
}

@Composable
private fun Kapitel(@StringRes titel: Int, @StringRes text: Int) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(titel),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
    }
}
