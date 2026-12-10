package de.dsadm.zeitkonto.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.dsadm.zeitkonto.ui.navigation.ZeitkontoApp
import de.dsadm.zeitkonto.ui.sperre.AppSperre
import de.dsadm.zeitkonto.ui.sperre.BiometrieAuthentifizierer
import de.dsadm.zeitkonto.ui.sperre.GesperrteApp
import de.dsadm.zeitkonto.ui.sperre.LocalAuthentifizierer
import de.dsadm.zeitkonto.ui.sperre.SperrBildschirm
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import javax.inject.Inject

/** FragmentActivity, weil BiometricPrompt sie für die App-Sperre braucht. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()
    @Inject lateinit var sperre: AppSperre

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Nur beim ersten Start: Nach Drehen oder Prozessende ist die Anforderung schon im ViewModel
        // (SavedStateHandle) – das Intent trüge sie sonst erneut herein, auch nach „Später“.
        if (savedInstanceState == null) verarbeite(intent)
        val authentifizierer = BiometrieAuthentifizierer(this)
        setContent {
            ZeitkontoTheme {
                CompositionLocalProvider(LocalAuthentifizierer provides authentifizierer) {
                    val gesperrt by sperre.gesperrt.collectAsStateWithLifecycle()
                    val sperreAktiv by sperre.aktiv.collectAsStateWithLifecycle()
                    // Mit aktiver Sperre zeigt die Übersicht der letzten Apps keinen Inhalt
                    LaunchedEffect(sperreAktiv) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(sperreAktiv != true)
                    }
                    GesperrteApp(
                        gesperrt = gesperrt,
                        sperre = {
                            SperrBildschirm(
                                onEntsperrt = sperre::entsperren,
                                onSperreAusschalten = sperre::ausschalten,
                                onDisplaysperreEinrichten = ::displaysperreEinrichten,
                            )
                        },
                        onZurueck = { moveTaskToBack(true) },
                    ) { istGesperrt ->
                        val zustand by viewModel.zustand.collectAsStateWithLifecycle()
                        val vergessen by viewModel.vergessen.collectAsStateWithLifecycle()
                        ZeitkontoApp(
                            zustand = zustand,
                            // Unter der Sperre keine Abfrage öffnen – sie käme sonst über der Sperre zu liegen
                            vergessen = vergessen.takeUnless { istGesperrt },
                            onVergessenBeenden = viewModel::vergessenBeenden,
                            onVergessenSpaeter = viewModel::vergessenSpaeter,
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sperre.imVordergrund(SystemClock.elapsedRealtime())
    }

    override fun onStop() {
        super.onStop()
        sperre.imHintergrund(SystemClock.elapsedRealtime())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        verarbeite(intent)
    }

    /** Öffnet die Sicherheitseinstellungen von Android, notfalls die allgemeinen Einstellungen. */
    private fun displaysperreEinrichten() {
        val sicherheit = Intent(Settings.ACTION_SECURITY_SETTINGS)
        try {
            startActivity(sicherheit)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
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
