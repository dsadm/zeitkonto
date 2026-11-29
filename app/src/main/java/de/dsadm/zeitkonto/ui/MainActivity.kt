package de.dsadm.zeitkonto.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.dsadm.zeitkonto.ui.navigation.ZeitkontoApp
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        verarbeite(intent)
        setContent {
            ZeitkontoTheme {
                val zustand by viewModel.zustand.collectAsStateWithLifecycle()
                val vergessen by viewModel.vergessen.collectAsStateWithLifecycle()
                ZeitkontoApp(
                    zustand = zustand,
                    vergessen = vergessen,
                    onVergessenBeenden = viewModel::vergessenBeenden,
                    onVergessenSpaeter = viewModel::vergessenSpaeter,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        verarbeite(intent)
    }

    private fun verarbeite(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_KORREKTUR, false) == true) {
            viewModel.korrekturAnfordern()
            intent.removeExtra(EXTRA_KORREKTUR)
        }
    }

    companion object {
        const val EXTRA_KORREKTUR = "de.dsadm.zeitkonto.KORREKTUR"
    }
}
