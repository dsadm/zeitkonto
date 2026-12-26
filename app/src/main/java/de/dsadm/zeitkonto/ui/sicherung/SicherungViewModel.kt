package de.dsadm.zeitkonto.ui.sicherung

import android.net.Uri
import androidx.compose.foundation.text.input.clearText
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.backup.AutoBackupEinstellung
import de.dsadm.zeitkonto.data.backup.BackupEintrag
import de.dsadm.zeitkonto.data.backup.BackupVersionException
import de.dsadm.zeitkonto.data.backup.BackupVorschau
import de.dsadm.zeitkonto.data.backup.FalschesPasswortException
import de.dsadm.zeitkonto.data.backup.FehlerInfo
import de.dsadm.zeitkonto.data.backup.GeheimnisSpeicher
import de.dsadm.zeitkonto.data.backup.OrdnerZugriff
import de.dsadm.zeitkonto.data.backup.PasswortNoetigException
import de.dsadm.zeitkonto.data.backup.SicherungKonfig
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import de.dsadm.zeitkonto.data.backup.SicherungsAnlass
import de.dsadm.zeitkonto.data.backup.SicherungsDienst
import de.dsadm.zeitkonto.data.backup.SicherungsErgebnis
import de.dsadm.zeitkonto.data.backup.SicherungsZielFabrik
import de.dsadm.zeitkonto.data.fremdimport.ImportPlan
import de.dsadm.zeitkonto.data.fremdimport.WorkingHoursImport
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.dsadm.zeitkonto.ui.common.Entwurf
import kotlinx.serialization.Serializable
import javax.inject.Inject

sealed interface SicherungMeldung {
    data class Gesichert(val name: String) : SicherungMeldung
    data object Unveraendert : SicherungMeldung
    data object KeinZiel : SicherungMeldung
    data object Wiederhergestellt : SicherungMeldung
    data object VerschluesselungAktiv : SicherungMeldung
    data class Importiert(val anzahl: Int) : SicherungMeldung
    data class Fehler(val info: FehlerInfo) : SicherungMeldung
}

data class WebDavFormular(
    val url: String = "",
    val benutzer: String = "",
    val testet: Boolean = false,
    val urlUngueltig: Boolean = false,
    val fehler: FehlerInfo? = null,
)

/** Adresse und Benutzer des WebDAV-Formulars für den SavedStateHandle – das Passwort nie. */
@Serializable
internal data class WebDavEntwurf(val url: String, val benutzer: String) {
    fun formular() = WebDavFormular(url = url, benutzer = benutzer)

    companion object {
        fun aus(f: WebDavFormular) = WebDavEntwurf(f.url, f.benutzer)
    }
}

enum class PasswortFehler { ZU_KURZ, UNGLEICH }

enum class VorschauFehler { FALSCHES_PASSWORT, NEUERE_VERSION, UNLESBAR }

/** Ablauf der Wiederherstellung: Liste → Auswahl (ggf. Passwort) → Vorschau → Bestätigung. */
data class Wiederherstellung(
    val liste: List<BackupEintrag>? = null,
    val laedt: Boolean = false,
    val listeFehler: FehlerInfo? = null,
    val auswahl: BackupEintrag? = null,
    val passwortNoetig: Boolean = false,
    val vorschau: BackupVorschau? = null,
    val fehler: VorschauFehler? = null,
)

/** Übernahme aus WorkingHours: Datei gewählt → Vorschau → Bestätigung. */
data class FremdImportZustand(
    val laedt: Boolean = true,
    val plan: ImportPlan? = null,
    val unlesbar: Boolean = false,
)

data class SicherungUiState(
    /** Einstellungen noch nicht gelesen: noch nichts anzeigen (sonst kurz „kein Ziel“). */
    val laden: Boolean = false,
    val konfig: SicherungKonfig = SicherungKonfig(),
    val androidAutoBackup: Boolean = true,
    val arbeitet: Boolean = false,
    val meldung: SicherungMeldung? = null,
    val webdav: WebDavFormular? = null,
    val passwortDialog: Boolean = false,
    val passwortFehler: PasswortFehler? = null,
    val wiederherstellung: Wiederherstellung? = null,
    val fremdImport: FremdImportZustand? = null,
)

@HiltViewModel
class SicherungViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val prefs: SicherungPreferences,
    appPrefs: AppPreferences,
    private val dienst: SicherungsDienst,
    private val ziele: SicherungsZielFabrik,
    private val geheimnisse: GeheimnisSpeicher,
    private val ordner: OrdnerZugriff,
    private val autoBackup: AutoBackupEinstellung,
    private val fremd: WorkingHoursImport,
    private val vorgang: SicherungsVorgang,
) : ViewModel(), SicherungAktionen {

    override val passwortFelder = PasswortFelder()
    private val lokal = MutableStateFlow(SicherungUiState())
    /** Übersteht das Beenden des Prozesses. */
    private val webdav = Entwurf(savedStateHandle, WEBDAV, WebDavEntwurf.serializer(), WebDavEntwurf::aus, WebDavEntwurf::formular)
    /** Passwort nur im Speicher, solange die Wiederherstellung läuft. */
    private var wiederherstellungsPasswort: CharArray? = null

    val uiState: StateFlow<SicherungUiState> =
        combine(prefs.konfig, appPrefs.einstellungen, lokal, webdav.fluss, vorgang.zustand) { k, app, l, w, v ->
            l.copy(konfig = k, androidAutoBackup = app.androidAutoBackup, webdav = w, arbeitet = v.laeuft, meldung = v.meldung)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SicherungUiState(laden = true))

    /** Läuft im App-Scope weiter, auch wenn die Seite verlassen wird (siehe [SicherungsVorgang]). */
    private fun arbeiten(block: suspend () -> SicherungMeldung?) {
        vorgang.starten(block)
    }

    override fun meldungGelesen() = vorgang.meldungGelesen()

    // --- Ziel ---

    fun ordnerGewaehlt(uri: Uri) = arbeiten {
        val alt = prefs.konfig.first()
        val name = ordner.berechtigungSichern(uri)
        alt.ordnerUri?.takeIf { it != uri.toString() }?.let { ordner.freigeben(it.toUri()) }
        prefs.setzeOrdner(uri.toString(), name)
        null
    }

    override fun webDavOeffnen() {
        val k = uiState.value.konfig
        passwortFelder.webDav.clearText()
        webdav.wert = WebDavFormular(url = k.webdavUrl.orEmpty(), benutzer = k.webdavBenutzer.orEmpty())
    }

    override fun webDavAendern(aenderung: (WebDavFormular) -> WebDavFormular) =
        webdav.aendern { f -> f?.let(aenderung)?.copy(fehler = null, urlUngueltig = false) }

    override fun webDavSchliessen() {
        passwortFelder.webDav.clearText()
        webdav.wert = null
    }

    /** Prüft die Verbindung und speichert erst bei Erfolg (Passwort Keystore-verschlüsselt). */
    override fun webDavSpeichern(passwort: String) {
        val f = webdav.wert ?: return
        val url = f.url.trim()
        if (!url.startsWith("https://", true)) {
            webdav.wert = f.copy(urlUngueltig = true)
            return
        }
        webdav.wert = f.copy(testet = true, fehler = null)
        viewModelScope.launch {
            try {
                ziele.webDav(url, f.benutzer.trim(), passwort).verbindungTesten()
                prefs.setzeWebDav(url, f.benutzer.trim(), geheimnisse.verschluesseln(passwort.toByteArray(Charsets.UTF_8)))
                webDavSchliessen()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                webdav.wert = f.copy(testet = false, fehler = FehlerInfo.aus(e))
            }
        }
    }

    override fun zielEntfernen() = arbeiten {
        prefs.konfig.first().ordnerUri?.let { ordner.freigeben(it.toUri()) }
        prefs.zielEntfernen()
        null
    }

    // --- Automatik ---

    override fun setzeAutomatisch(an: Boolean) {
        viewModelScope.launch { prefs.setzeAutomatisch(an) }
    }

    override fun setzeVersionen(text: String): Boolean {
        val n = text.trim().toIntOrNull()?.takeIf { it in 1..999 } ?: return false
        viewModelScope.launch { prefs.setzeVersionen(n) }
        return true
    }

    override fun setzeAndroidAutoBackup(an: Boolean) {
        viewModelScope.launch { autoBackup.setzen(an) }
    }

    // --- Verschlüsselung ---

    override fun verschluesselungDialog(offen: Boolean) {
        passwortFelder.neuesPasswortLeeren()
        lokal.update { it.copy(passwortDialog = offen, passwortFehler = null) }
    }

    override fun verschluesselungEinrichten(passwort: String, wiederholung: String) {
        val fehler = when {
            passwort.length < MIN_PASSWORT -> PasswortFehler.ZU_KURZ
            passwort != wiederholung -> PasswortFehler.UNGLEICH
            else -> null
        }
        if (fehler != null) {
            lokal.update { it.copy(passwortFehler = fehler) }
            return
        }
        passwortFelder.neuesPasswortLeeren()
        lokal.update { it.copy(passwortDialog = false) }
        arbeiten {
            val zeichen = passwort.toCharArray()
            try {
                withContext(Dispatchers.Default) { dienst.verschluesselungEinrichten(zeichen) }
            } finally {
                zeichen.fill('\u0000')
            }
            SicherungMeldung.VerschluesselungAktiv
        }
    }

    override fun verschluesselungEntfernen() {
        viewModelScope.launch { dienst.verschluesselungEntfernen() }
    }

    // --- Sichern ---

    override fun jetztSichern() = arbeiten {
        when (val e = dienst.sichern(SicherungsAnlass.MANUELL)) {
            is SicherungsErgebnis.Gesichert -> SicherungMeldung.Gesichert(e.name)
            SicherungsErgebnis.Unveraendert -> SicherungMeldung.Unveraendert
            SicherungsErgebnis.KeinZiel -> SicherungMeldung.KeinZiel
            is SicherungsErgebnis.Fehler -> SicherungMeldung.Fehler(e.info)
        }
    }

    // --- Wiederherstellen ---

    override fun wiederherstellungOeffnen() {
        passwortFelder.wiederherstellung.clearText()
        lokal.update { it.copy(wiederherstellung = Wiederherstellung(laedt = true)) }
        viewModelScope.launch {
            val w = try {
                Wiederherstellung(liste = dienst.liste())
            } catch (e: Exception) {
                Wiederherstellung(liste = emptyList(), listeFehler = FehlerInfo.aus(e))
            }
            lokal.update { it.copy(wiederherstellung = w) }
        }
    }

    override fun wiederherstellungSchliessen() {
        passwortFelder.wiederherstellung.clearText()
        wiederherstellungsPasswort?.fill('\u0000')
        wiederherstellungsPasswort = null
        lokal.update { it.copy(wiederherstellung = null) }
    }

    override fun auswaehlen(e: BackupEintrag) = vorschauLaden(e, null)

    override fun passwortEingeben(passwort: String) {
        val e = lokal.value.wiederherstellung?.auswahl ?: return
        vorschauLaden(e, passwort.toCharArray())
    }

    override fun auswahlZurueck() = lokal.update { s ->
        s.copy(wiederherstellung = s.wiederherstellung?.copy(auswahl = null, vorschau = null, passwortNoetig = false, fehler = null))
    }

    private fun vorschauLaden(e: BackupEintrag, passwort: CharArray?) {
        lokal.update { s -> s.copy(wiederherstellung = s.wiederherstellung?.copy(auswahl = e, laedt = true, fehler = null)) }
        viewModelScope.launch {
            val (vorschau, noetig, fehler) = try {
                Triple(withContext(Dispatchers.Default) { dienst.vorschau(e, passwort) }, false, null)
            } catch (_: PasswortNoetigException) {
                Triple(null, true, null)
            } catch (_: FalschesPasswortException) {
                Triple(null, true, VorschauFehler.FALSCHES_PASSWORT)
            } catch (_: BackupVersionException) {
                Triple(null, false, VorschauFehler.NEUERE_VERSION)
            } catch (_: Exception) {
                Triple(null, false, VorschauFehler.UNLESBAR)
            }
            if (vorschau != null) wiederherstellungsPasswort = passwort
            lokal.update { s ->
                s.copy(wiederherstellung = s.wiederherstellung?.copy(laedt = false, vorschau = vorschau, passwortNoetig = noetig, fehler = fehler))
            }
        }
    }

    override fun wiederherstellen() {
        val e = lokal.value.wiederherstellung?.vorschau?.eintrag ?: return
        val pw = wiederherstellungsPasswort
        passwortFelder.wiederherstellung.clearText()
        lokal.update { it.copy(wiederherstellung = null) }
        arbeiten {
            withContext(Dispatchers.Default) { dienst.wiederherstellen(e, pw) }
            pw?.fill('\u0000')
            wiederherstellungsPasswort = null
            SicherungMeldung.Wiederhergestellt
        }
    }

    // --- Import aus WorkingHours ---

    /** Inhalt der gewählten Datei, solange die Vorschau offen ist. */
    private var fremdInhalt: ByteArray? = null

    fun fremdImportGewaehlt(uri: Uri) {
        lokal.update { it.copy(fremdImport = FremdImportZustand()) }
        viewModelScope.launch {
            val zustand = try {
                val inhalt = fremd.lesen(uri)
                val plan = withContext(Dispatchers.Default) { fremd.vorschau(inhalt) }
                fremdInhalt = inhalt
                FremdImportZustand(laedt = false, plan = plan)
            } catch (_: Exception) {
                FremdImportZustand(laedt = false, unlesbar = true)
            }
            lokal.update { it.copy(fremdImport = zustand) }
        }
    }

    override fun fremdImportSchliessen() {
        fremdInhalt = null
        lokal.update { it.copy(fremdImport = null) }
    }

    override fun fremdImportBestaetigen() {
        val inhalt = fremdInhalt ?: return
        fremdImportSchliessen()
        arbeiten { SicherungMeldung.Importiert(withContext(Dispatchers.Default) { fremd.importieren(inhalt) }) }
    }

    companion object {
        const val MIN_PASSWORT = 8
        private const val WEBDAV = "webdav_formular"
    }
}
