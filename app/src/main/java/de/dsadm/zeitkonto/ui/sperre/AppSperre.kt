package de.dsadm.zeitkonto.ui.sperre

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Optionale App-Sperre. Gesperrt wird beim Prozessstart und wenn die App länger als
 * [TIMEOUT_MS] im Hintergrund war. Widget und Kachel sind bewusst nicht betroffen.
 */
@Singleton
class AppSperre @Inject constructor(private val prefs: AppPreferences, @AppScope private val scope: CoroutineScope) {
    private val _aktiv = MutableStateFlow<Boolean?>(null)
    private val _gesperrt = MutableStateFlow<Boolean?>(null)
    private var entsperrt = false
    private var hintergrundSeit: Long? = null

    /** Ob die Sperre eingeschaltet ist; `null`, solange die Einstellung noch lädt. */
    val aktiv: StateFlow<Boolean?> = _aktiv

    /** `true` = Sperrbildschirm zeigen; `null` = noch unbekannt (nichts anzeigen). */
    val gesperrt: StateFlow<Boolean?> = _gesperrt

    init {
        scope.launch {
            prefs.einstellungen.map { it.appSperre }.distinctUntilChanged().collect { an ->
                // Gerade in den Einstellungen eingeschaltet: man ist ja schon drin
                if (an && _aktiv.value == false) entsperrt = true
                _aktiv.value = an
                _gesperrt.value = an && !entsperrt
            }
        }
    }

    fun imHintergrund(jetztMs: Long) {
        hintergrundSeit = jetztMs
    }

    fun imVordergrund(jetztMs: Long) {
        val seit = hintergrundSeit ?: return
        hintergrundSeit = null
        if (jetztMs - seit >= TIMEOUT_MS) {
            entsperrt = false
            if (_aktiv.value == true) _gesperrt.value = true
        }
    }

    fun entsperren() {
        entsperrt = true
        if (_gesperrt.value != null) _gesperrt.value = false
    }

    /**
     * Schaltet die Sperre ohne Anmeldung aus. Nur für den Fall, dass das Gerät keine Displaysperre (mehr) hat –
     * dann lässt sich die App ohnehin nicht schützen, und ohne diesen Ausweg käme man nicht mehr hinein.
     */
    fun ausschalten() {
        scope.launch { prefs.setzeAppSperre(false) }
    }

    companion object {
        const val TIMEOUT_MS = 60_000L
    }
}

/** Fingerabdruck/Gesicht oder – als Ausweichweg – PIN, Muster oder Passwort des Geräts. */
const val ERLAUBTE_ANMELDUNG = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

/** Ob das Gerät eine Displaysperre hat, mit der die App gesperrt werden kann. */
fun sperreVerfuegbar(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(ERLAUBTE_ANMELDUNG) == BiometricManager.BIOMETRIC_SUCCESS

/**
 * Ob auf dem Gerät sicher keine Displaysperre eingerichtet ist (weder PIN/Muster/Passwort noch Biometrie).
 * Andere Fehler (Hardware gerade nicht verfügbar o. Ä.) zählen nicht – dann wird normal abgefragt.
 */
fun displaysperreFehlt(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(ERLAUBTE_ANMELDUNG) == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED

/** Fragt die Geräteanmeldung ab; in Compose über [LocalAuthentifizierer] erreichbar. */
fun interface Authentifizierer {
    suspend fun authentifizieren(titel: String, untertitel: String?): Boolean

    /** `false`, wenn das Gerät keine Displaysperre hat und eine Abfrage daher nie gelingen kann. */
    fun anmeldungEingerichtet(): Boolean = true
}

val LocalAuthentifizierer = staticCompositionLocalOf { Authentifizierer { _, _ -> false } }

class BiometrieAuthentifizierer(private val activity: FragmentActivity) : Authentifizierer {
    override fun anmeldungEingerichtet(): Boolean = !displaysperreFehlt(activity)

    override suspend fun authentifizieren(titel: String, untertitel: String?): Boolean = suspendCancellableCoroutine { fortsetzung ->
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (fortsetzung.isActive) fortsetzung.resume(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (fortsetzung.isActive) fortsetzung.resume(false)
                }
                // onAuthenticationFailed: einzelner Fehlversuch, der Dialog bleibt offen
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(titel)
            .apply { untertitel?.let(::setSubtitle) }
            .setAllowedAuthenticators(ERLAUBTE_ANMELDUNG)
            .build()
        prompt.authenticate(info)
        fortsetzung.invokeOnCancellation { prompt.cancelAuthentication() }
    }
}

/** Öffnet die Sicherheitseinstellungen von Android (Displaysperre), notfalls die allgemeinen Einstellungen. */
fun displaysperreEinrichten(context: Context) {
    val sicherheit = android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(sicherheit)
    } catch (_: android.content.ActivityNotFoundException) {
        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
