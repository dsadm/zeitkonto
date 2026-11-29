package de.dsadm.zeitkonto.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dagger.hilt.android.AndroidEntryPoint
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ZeitkontoTheme {
                // Platzhalter bis Phase 2 (Screens Heute, Zeitkonto, Urlaub)
                Scaffold { innen ->
                    Box(Modifier.fillMaxSize().padding(innen), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.platzhalter_phase1), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
