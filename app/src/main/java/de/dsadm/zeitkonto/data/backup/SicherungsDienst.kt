package de.dsadm.zeitkonto.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import de.dsadm.zeitkonto.data.db.AbwesenheitEntity
import de.dsadm.zeitkonto.data.db.ArbeitszeitmodellEntity
import de.dsadm.zeitkonto.data.db.EinstellungenEntity
import de.dsadm.zeitkonto.data.db.JahreskonfigEntity
import de.dsadm.zeitkonto.data.db.TagesinfoEntity
import de.dsadm.zeitkonto.data.db.ZeitbuchungEntity
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.io.File
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Version und Gerätename für die Kopfdaten der Backup-Datei. */
data class AppInfo(val version: String, val geraetName: String)

enum class SicherungsAnlass {
    MANUELL,
    AUTOMATISCH,

    /** Sicherheitsnetz vor dem Ersetzen oder Ergänzen von Daten ([SicherungsDienst.mitSicherheitsnetz]). */
    VOR_AENDERUNG,
}

sealed interface SicherungsErgebnis {
    data class Gesichert(val name: String) : SicherungsErgebnis
    data object Unveraendert : SicherungsErgebnis
    data object KeinZiel : SicherungsErgebnis
    data class Fehler(val info: FehlerInfo) : SicherungsErgebnis
}

enum class BackupQuelle { ZIEL, LOKAL }

/** Eintrag der Wiederherstellungsliste (aus dem Dateinamen; ohne die Datei zu lesen). */
data class BackupEintrag(val quelle: BackupQuelle, val name: String, val erstelltAm: Instant?, val geraet: String?)

data class BackupVorschau(
    val eintrag: BackupEintrag,
    val schemaVersion: Int,
    val appVersion: String,
    val erstelltAm: Instant,
    val geraetName: String,
    val anzahlBuchungen: Int,
    val anzahlAbwesenheiten: Int,
    val von: LocalDate?,
    val bis: LocalDate?,
    val verschluesselt: Boolean,
)

class PasswortNoetigException : Exception("Backup is encrypted")

/** Erzeugt das Ziel aus der Konfiguration. */
@Singleton
open class SicherungsZielFabrik @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val geheimnisse: GeheimnisSpeicher,
) {
    open fun ziel(k: SicherungKonfig): SicherungsZiel? = when (k.zielTyp) {
        ZielTyp.KEIN -> null
        ZielTyp.ORDNER -> k.ordnerUri?.let { SafZiel(context, it.toUri()) }
        ZielTyp.WEBDAV -> {
            val url = k.webdavUrl ?: return null
            pruefeHttps(url) // auch für früher gespeicherte http-Adressen
            val passwort = k.webdavPasswortGeheim?.let { geheimnisse.entschluesseln(it) }?.toString(Charsets.UTF_8)
                ?: throw SicherungsFehler(FehlerGrund.WEBDAV_PASSWORT)
            WebDavZiel(url, k.webdavBenutzer.orEmpty(), passwort, client, ::heimnetzGesperrt)
        }
    }

    open fun webDav(url: String, benutzer: String, passwort: String): WebDavZiel {
        pruefeHttps(url)
        return WebDavZiel(url, benutzer, passwort, client, ::heimnetzGesperrt)
    }

    private fun heimnetzGesperrt(host: String) = Heimnetz.berechtigungFehlt(context) && Heimnetz.istLokal(host)

    open fun lokal(): SicherungsZiel = LokalesZiel(File(context.filesDir, "sicherheitskopien"))
}

/**
 * Sicherung und Wiederherstellung. Der Saldo wird nicht gesichert (er wird immer berechnet),
 * sondern alle Rohdaten inklusive gelöschter Datensätze und der fachlichen Einstellungen.
 */
@Singleton
class SicherungsDienst @Inject constructor(
    private val db: ZeitkontoDatabase,
    private val appPrefs: AppPreferences,
    private val prefs: SicherungPreferences,
    private val geheimnisse: GeheimnisSpeicher,
    private val ziele: SicherungsZielFabrik,
    private val zeit: Zeitgeber,
    private val appInfo: AppInfo,
) {
    private val sperre = Mutex()

    // --- Erstellen ---

    suspend fun erstelleDatei(): BackupDatei {
        val app = appPrefs.einstellungen.first()
        val daten = db.withTransaction {
            BackupDaten(
                zeitbuchungen = db.zeitbuchungDao().alleRoh().map { it.dto() }.sortedBy { it.id },
                abwesenheiten = db.abwesenheitDao().alleRoh().map { it.dto() }.sortedBy { it.id },
                tagesinfos = db.tagesinfoDao().alleRoh().map { it.dto() }.sortedBy { it.id },
                arbeitszeitmodelle = db.arbeitszeitmodellDao().alleRoh().map { it.dto() }.sortedBy { it.id },
                jahreskonfigs = db.jahreskonfigDao().alleRoh().map { it.dto() }.sortedBy { it.id },
                einstellungen = db.einstellungenDao().lade()?.dto(),
                appEinstellungen = AppEinstellungenDto(
                    erinnerungAktiv = app.erinnerungAktiv,
                    eintragErinnerungAktiv = app.eintragErinnerungAktiv,
                ),
            )
        }
        return BackupDatei(
            schemaVersion = BackupMigration.AKTUELL,
            appVersion = appInfo.version,
            erstelltAm = zeit.jetzt().toString(),
            geraetId = prefs.geraetId(),
            geraetName = appInfo.geraetName,
            daten = daten,
        )
    }

    private fun gespeicherterSchluessel(k: SicherungKonfig): AbgeleiteterSchluessel? {
        val geheim = k.schluesselGeheim ?: return null
        val salt = k.schluesselSalt ?: return null
        val bytes = geheimnisse.entschluesseln(geheim)
            ?: throw SicherungsFehler(FehlerGrund.SCHLUESSEL)
        return AbgeleiteterSchluessel(bytes, BackupVerschluesselung.unb64(salt), k.schluesselIterationen)
    }

    // --- Sichern ---

    suspend fun sichern(anlass: SicherungsAnlass): SicherungsErgebnis = sperre.withLock { sichernGesperrt(anlass) }

    private suspend fun sichernGesperrt(anlass: SicherungsAnlass): SicherungsErgebnis {
        val konfig = prefs.konfig.first()
        if (!konfig.zielKonfiguriert) return SicherungsErgebnis.KeinZiel
        return try {
            val datei = erstelleDatei()
            val hash = BackupCodec.pruefsumme(datei.daten)
            if (anlass == SicherungsAnlass.AUTOMATISCH && hash == konfig.letzterHash) return SicherungsErgebnis.Unveraendert
            val ziel = ziele.ziel(konfig) ?: return SicherungsErgebnis.KeinZiel
            val name = dateiname(datei)
            ziel.schreiben(name, BackupCodec.kodiere(datei, gespeicherterSchluessel(konfig)))
            // Vor einer Änderung nie aufräumen: Die gewählte Sicherung könnte die älteste sein
            if (anlass != SicherungsAnlass.VOR_AENDERUNG) aufraeumen(ziel, datei, konfig.versionen)
            prefs.erfolg(zeit.jetzt(), hash)
            SicherungsErgebnis.Gesichert(name)
        } catch (e: Exception) {
            // Abbruch (App verlassen, Auftrag gestoppt) ist kein Fehler: nichts als Fehler vermerken
            if (e is CancellationException) throw e
            currentCoroutineContext().ensureActive()
            val info = FehlerInfo.aus(e)
            prefs.fehler(zeit.jetzt(), info.alsText())
            SicherungsErgebnis.Fehler(info)
        }
    }

    /**
     * Führt [aenderung] – das Ersetzen oder Ergänzen von Daten – mit Sicherheitsnetz aus: Vorher
     * entsteht immer eine lokale Sicherheitskopie (schlägt sie fehl, wird nichts geändert) und,
     * falls ein Ziel eingerichtet ist, eine Sicherung dort; alte Versionen werden dabei nicht
     * aufgeräumt. Alles unter derselben Sperre wie [sichern], damit keine automatische Sicherung
     * einen Zwischenstand erfasst.
     */
    suspend fun <T> mitSicherheitsnetz(aenderung: suspend () -> T): T = mitSicherheitsnetz(null, aenderung)

    /** [geschuetzt]: lokale Kopie, die gerade wiederhergestellt wird – sie darf nicht weggeräumt werden. */
    private suspend fun <T> mitSicherheitsnetz(geschuetzt: String?, aenderung: suspend () -> T): T = sperre.withLock {
        sicherheitskopie(geschuetzt)
        sichernGesperrt(SicherungsAnlass.VOR_AENDERUNG)
        aenderung()
    }

    private fun dateiname(datei: BackupDatei) =
        BackupDateiname.erzeugen(Instant.parse(datei.erstelltAm), datei.geraetName, BackupDateiname.kennung(datei.geraetId))

    /** Löscht, was [BackupCodec.zuLoeschen] für dieses Gerät auswählt. */
    private suspend fun aufraeumen(ziel: SicherungsZiel, datei: BackupDatei, anzahl: Int, geschuetzt: String? = null) {
        BackupCodec.zuLoeschen(ziel.auflisten(), BackupDateiname.kennung(datei.geraetId), anzahl, geschuetzt)
            .forEach { ziel.loeschen(it) }
    }

    /** Lokale Sicherheitskopie des aktuellen Stands (unverschlüsselt im privaten App-Speicher, max. 5). */
    suspend fun sicherheitskopie(geschuetzt: String? = null): String {
        val datei = erstelleDatei()
        val lokal = ziele.lokal()
        val name = dateiname(datei)
        lokal.schreiben(name, BackupCodec.kodiere(datei, schluessel = null))
        aufraeumen(lokal, datei, LOKALE_KOPIEN, geschuetzt)
        return name
    }

    // --- Wiederherstellen ---

    suspend fun liste(): List<BackupEintrag> {
        val konfig = prefs.konfig.first()
        val ausZiel = ziele.ziel(konfig)?.auflisten().orEmpty().map { eintrag(BackupQuelle.ZIEL, it) }
        val lokal = ziele.lokal().auflisten().map { eintrag(BackupQuelle.LOKAL, it) }
        return (ausZiel + lokal).sortedByDescending { it.erstelltAm }
    }

    private fun eintrag(q: BackupQuelle, name: String) = BackupEintrag(q, name, BackupDateiname.zeitpunkt(name), BackupDateiname.geraet(name))

    private suspend fun lesen(e: BackupEintrag): ByteArray {
        val ziel = when (e.quelle) {
            BackupQuelle.ZIEL -> ziele.ziel(prefs.konfig.first()) ?: throw SicherungsFehler(FehlerGrund.KEIN_ZIEL)
            BackupQuelle.LOKAL -> ziele.lokal()
        }
        return ziel.lesen(e.name)
    }

    /** [BackupCodec.dekodiere] mit dem auf diesem Gerät gespeicherten Schlüssel, sofern lesbar. */
    suspend fun dekodiere(inhalt: ByteArray, passwort: CharArray?): Pair<BackupDatei, Boolean> {
        val gespeichert = if (BackupVerschluesselung.istVerschluesselt(inhalt)) {
            runCatching { gespeicherterSchluessel(prefs.konfig.first()) }.getOrNull()
        } else {
            null
        }
        return BackupCodec.dekodiere(inhalt, gespeichert, passwort)
    }

    suspend fun vorschau(e: BackupEintrag, passwort: CharArray?): BackupVorschau {
        val (datei, verschluesselt) = dekodiere(lesen(e), passwort)
        umwandeln(datei) // ungültige Inhalte schon in der Vorschau melden, nicht erst beim Wiederherstellen
        return BackupCodec.vorschau(e, datei, verschluesselt)
    }

    /** Ersetzt alle Daten durch den Inhalt des Backups, mit [mitSicherheitsnetz]. */
    suspend fun wiederherstellen(e: BackupEintrag, passwort: CharArray?) {
        val (datei, _) = dekodiere(lesen(e), passwort) // zuerst prüfen, dann erst überschreiben
        mitSicherheitsnetz(e.name.takeIf { e.quelle == BackupQuelle.LOKAL }) { importieren(datei) }
    }

    /**
     * Ersetzt alle Daten durch den Inhalt von [datei] – ohne Sicherheitsnetz; von außen über
     * [wiederherstellen]. Datenbank und App-Einstellungen liegen in getrennten Speichern und
     * werden nacheinander geschrieben.
     */
    suspend fun importieren(datei: BackupDatei) {
        val d = datei.daten
        // Erst vollständig umwandeln, damit ein Formatfehler nichts löscht
        val (buchungen, abwesenheiten, tagesinfos, modelle, jahre, einstellungen) = umwandeln(datei)
        db.withTransaction {
            db.zeitbuchungDao().leeren(); db.zeitbuchungDao().einfuegen(buchungen)
            db.abwesenheitDao().leeren(); db.abwesenheitDao().einfuegen(abwesenheiten)
            db.tagesinfoDao().leeren(); db.tagesinfoDao().einfuegen(tagesinfos)
            db.arbeitszeitmodellDao().leeren(); db.arbeitszeitmodellDao().einfuegen(modelle)
            db.jahreskonfigDao().leeren(); db.jahreskonfigDao().einfuegen(jahre)
            db.einstellungenDao().leeren(); db.einstellungenDao().einfuegen(listOfNotNull(einstellungen))
        }
        appPrefs.setzeErinnerungAktiv(d.appEinstellungen.erinnerungAktiv)
        appPrefs.setzeEintragErinnerung(d.appEinstellungen.eintragErinnerungAktiv)
    }

    private data class Umgewandelt(
        val buchungen: List<ZeitbuchungEntity>,
        val abwesenheiten: List<AbwesenheitEntity>,
        val tagesinfos: List<TagesinfoEntity>,
        val modelle: List<ArbeitszeitmodellEntity>,
        val jahre: List<JahreskonfigEntity>,
        val einstellungen: EinstellungenEntity?,
    )

    /** Wandelt den Inhalt in Datenbankzeilen; ungültige Werte (Typ, Datum, Zeitzone …) → [UngueltigeDateiException]. */
    private fun umwandeln(datei: BackupDatei): Umgewandelt {
        val d = datei.daten
        return try {
            Umgewandelt(
                d.zeitbuchungen.map { it.entity() },
                d.abwesenheiten.map { it.entity() },
                d.tagesinfos.map { it.entity() },
                d.arbeitszeitmodelle.map { it.entity() },
                d.jahreskonfigs.map { it.entity() },
                d.einstellungen?.entity(),
            )
        } catch (e: IllegalArgumentException) {
            throw UngueltigeDateiException("Invalid backup content: ${e.message}")
        } catch (e: java.time.DateTimeException) {
            throw UngueltigeDateiException("Invalid backup content: ${e.message}")
        }
    }

    // --- Verschlüsselung einrichten ---

    /** Leitet aus dem Passwort einen Schlüssel ab und speichert ihn Keystore-geschützt (nicht das Passwort). */
    suspend fun verschluesselungEinrichten(passwort: CharArray) {
        val s = BackupVerschluesselung.ableiten(passwort)
        prefs.setzeSchluessel(geheimnisse.verschluesseln(s.schluessel), BackupVerschluesselung.b64(s.salt), s.iterationen)
    }

    suspend fun verschluesselungEntfernen() = prefs.setzeSchluessel(null, null, BackupVerschluesselung.ITERATIONEN)

    companion object {
        const val LOKALE_KOPIEN = 5
    }
}
