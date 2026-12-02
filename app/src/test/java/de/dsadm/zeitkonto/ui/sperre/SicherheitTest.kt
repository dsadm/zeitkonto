package de.dsadm.zeitkonto.ui.sperre

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.backup.FehlerGrund
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.SicherungsFehler
import de.dsadm.zeitkonto.data.backup.SicherungsZielFabrik
import de.dsadm.zeitkonto.data.backup.TestGeheimnisse
import de.dsadm.zeitkonto.data.backup.ZielTyp
import de.dsadm.zeitkonto.data.backup.lesenBegrenzt
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class AppSperreTest : ViewModelTestBasis() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun aufraeumen() = scope.cancel()

    private fun sperre() = AppSperre(prefs, scope)

    @Test
    fun `Ohne eingeschaltete Sperre ist nie gesperrt`() {
        val s = sperre()
        assertThat(s.gesperrt.warteAuf { it != null }).isFalse()
        s.imHintergrund(0)
        s.imVordergrund(10 * 60_000)
        assertThat(s.gesperrt.value).isFalse()
    }

    @Test
    fun `Einschalten in der laufenden Sitzung sperrt nicht sofort`() {
        val s = sperre()
        s.gesperrt.warteAuf { it == false }
        blockierend { prefs.setzeAppSperre(true) }
        assertThat(s.aktiv.warteAuf { it == true }).isTrue()
        assertThat(s.gesperrt.value).isFalse()
        // Nach mehr als einer Minute im Hintergrund aber schon
        s.imHintergrund(1_000)
        s.imVordergrund(1_000 + AppSperre.TIMEOUT_MS)
        assertThat(s.gesperrt.value).isTrue()
    }

    @Test
    fun `Beim Start gesperrt, kurze Unterbrechung bleibt entsperrt`() {
        blockierend { prefs.setzeAppSperre(true) }
        val s = sperre() // wie ein neuer Prozess
        assertThat(s.gesperrt.warteAuf { it != null }).isTrue()
        s.entsperren()
        assertThat(s.gesperrt.value).isFalse()
        s.imHintergrund(5_000)
        s.imVordergrund(5_000 + AppSperre.TIMEOUT_MS - 1)
        assertThat(s.gesperrt.value).isFalse()
        s.imHintergrund(100_000)
        s.imVordergrund(100_000 + AppSperre.TIMEOUT_MS)
        assertThat(s.gesperrt.value).isTrue()
    }

    @Test
    fun `Ohne Displaysperre laesst sich die Sperre vom Sperrbildschirm aus abschalten`() {
        blockierend { prefs.setzeAppSperre(true) }
        val s = sperre()
        s.gesperrt.warteAuf { it == true }
        s.ausschalten()
        assertThat(s.gesperrt.warteAuf { it == false }).isFalse()
        assertThat(s.aktiv.value).isFalse()
        blockierend { assertThat(prefs.einstellungen.first().appSperre).isFalse() }
    }

    @Test
    fun `Ausschalten hebt die Sperre auf`() {
        blockierend { prefs.setzeAppSperre(true) }
        val s = sperre()
        s.gesperrt.warteAuf { it == true }
        blockierend { prefs.setzeAppSperre(false) }
        assertThat(s.gesperrt.warteAuf { it == false }).isFalse()
    }
}

@RunWith(RobolectricTestRunner::class)
class SperrBildschirmTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Fragt beim Erscheinen sofort ab und entsperrt bei Erfolg`() {
        val versuche = AtomicInteger()
        var entsperrt = false
        compose.setContent {
            ZeitkontoTheme {
                CompositionLocalProvider(LocalAuthentifizierer provides Authentifizierer { _, _ -> versuche.incrementAndGet(); true }) {
                    SperrBildschirm(onEntsperrt = { entsperrt = true })
                }
            }
        }
        compose.waitUntil { entsperrt }
        assertThat(versuche.get()).isEqualTo(1)
    }

    @Test
    fun `Ohne Displaysperre erklaert der Sperrbildschirm und bietet Auswege`() {
        val versuche = AtomicInteger()
        var aus = false
        var einrichten = false
        val ohneSperre = object : Authentifizierer {
            override suspend fun authentifizieren(titel: String, untertitel: String?): Boolean { versuche.incrementAndGet(); return false }
            override fun anmeldungEingerichtet() = false
        }
        compose.setContent {
            ZeitkontoTheme {
                CompositionLocalProvider(LocalAuthentifizierer provides ohneSperre) {
                    SperrBildschirm(onEntsperrt = {}, onSperreAusschalten = { aus = true }, onDisplaysperreEinrichten = { einrichten = true })
                }
            }
        }
        compose.onNodeWithTag("keine_displaysperre").assertExists()
        compose.onNodeWithTag("entsperren").assertDoesNotExist()
        compose.onNodeWithTag("displaysperre_einrichten").performClick()
        assertThat(einrichten).isTrue()
        compose.onNodeWithTag("sperre_ausschalten").performClick()
        assertThat(aus).isTrue()
        assertThat(versuche.get()).isEqualTo(0)
    }

    @Test
    fun `Nach Abbruch bleibt gesperrt, Knopf fragt erneut`() {
        val versuche = AtomicInteger()
        var entsperrt = false
        compose.setContent {
            ZeitkontoTheme {
                CompositionLocalProvider(LocalAuthentifizierer provides Authentifizierer { _, _ -> versuche.incrementAndGet() > 1 }) {
                    SperrBildschirm(onEntsperrt = { entsperrt = true })
                }
            }
        }
        compose.waitUntil { versuche.get() == 1 }
        assertThat(entsperrt).isFalse()
        compose.onNodeWithText("Zeitkonto ist gesperrt").assertExists()
        compose.onNodeWithTag("entsperren").performClick()
        compose.waitUntil { entsperrt }
        assertThat(versuche.get()).isEqualTo(2)
    }
}

@RunWith(RobolectricTestRunner::class)
class NetzUndDateiSchutzTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fabrik = SicherungsZielFabrik(context, OkHttpClient(), TestGeheimnisse())

    @Test
    fun `WebDAV nur ueber https`() {
        val e = assertThrows(SicherungsFehler::class.java) { fabrik.webDav("http://nas.local/dav", "u", "p") }
        assertThat(e.grund).isEqualTo(FehlerGrund.UNSICHER)
        assertThat(fabrik.webDav("https://nas.local/dav", "u", "p")).isNotNull()
    }

    @Test
    fun `Frueher gespeicherte http-Adresse wird abgelehnt`() {
        val k = SicherungKonfig(zielTyp = ZielTyp.WEBDAV, webdavUrl = "http://nas.local/dav", webdavBenutzer = "u", webdavPasswortGeheim = "test:cHc=")
        val e = assertThrows(SicherungsFehler::class.java) { fabrik.ziel(k) }
        assertThat(e.grund).isEqualTo(FehlerGrund.UNSICHER)
    }

    @Test
    fun `Dateien ueber der Obergrenze werden abgelehnt`() {
        assertThat(ByteArrayInputStream(ByteArray(100)).lesenBegrenzt(max = 100)).hasLength(100)
        val e = assertThrows(SicherungsFehler::class.java) { ByteArrayInputStream(ByteArray(101)).lesenBegrenzt(max = 100) }
        assertThat(e.grund).isEqualTo(FehlerGrund.ZU_GROSS)
    }
}
