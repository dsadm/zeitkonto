package de.dsadm.zeitkonto.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.prefs.AppPreferences
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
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

class PasswortNoetigException : Exception("Backup ist verschlüsselt")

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
            WebDavZiel(url, k.webdavBenutzer.orEmpty(), passwort, client)
        }
    }

    open fun webDav(url: String, benutzer: String, passwort: String): WebDavZiel {
        pruefeHttps(url)
        return WebDavZiel(url, benutzer, passwort, client)
    }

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
                    erinnerungMinuteDesTages = app.erinnerungUhrzeit.hour * 60 + app.erinnerungUhrzeit.minute,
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

    /** Prüfsumme über die Nutzdaten (ohne Zeitstempel der Datei) – erkennt „nichts geändert“. */
    fun pruefsumme(daten: BackupDaten): String {
        val bytes = BackupJson.json.encodeToString(BackupDaten.serializer(), daten).toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    /** Kodiert die Datei als JSON, verschlüsselt mit dem gespeicherten Schlüssel, falls eingerichtet. */
    fun kodiere(datei: BackupDatei, konfig: SicherungKonfig): ByteArray {
        val klartext = BackupJson.json.encodeToString(BackupDatei.serializer(), datei).toByteArray(Charsets.UTF_8)
        val schluessel = gespeicherterSchluessel(konfig) ?: return klartext
        return BackupVerschluesselung.verschluesseln(klartext, schluessel, datei.erstelltAm, datei.geraetName)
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
            val hash = pruefsumme(datei.daten)
            if (anlass == SicherungsAnlass.AUTOMATISCH && hash == konfig.letzterHash) return SicherungsErgebnis.Unveraendert
            val ziel = ziele.ziel(konfig) ?: return SicherungsErgebnis.KeinZiel
            val name = BackupDateiname.erzeugen(zeit.jetzt(), datei.geraetName)
            ziel.schreiben(name, kodiere(datei, konfig))
            // Vor einer Änderung nie aufräumen: Die gewählte Sicherung könnte die älteste sein
            if (anlass != SicherungsAnlass.VOR_AENDERUNG) aufraeumen(ziel, datei.geraetName, konfig.versionen)
            prefs.erfolg(zeit.jetzt(), hash)
            SicherungsErgebnis.Gesichert(name)
        } catch (e: Exception) {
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

    /**
     * Behält die [anzahl] neuesten Versionen dieses Geräts; Sicherungen anderer Geräte und
     * [geschuetzt] (die gerade wiederhergestellte Datei) bleiben unberührt.
     */
    private suspend fun aufraeumen(ziel: SicherungsZiel, geraetName: String, anzahl: Int, geschuetzt: String? = null) {
        val eigene = BackupDateiname.kuerzel(geraetName)
        ziel.auflisten()
            .filter { BackupDateiname.geraet(it) == eigene }
            .sortedByDescending { BackupDateiname.zeitpunkt(it) }
            .drop(anzahl.coerceAtLeast(1))
            .filter { it != geschuetzt }
            .forEach { ziel.loeschen(it) }
    }

    /** Lokale Sicherheitskopie des aktuellen Stands (unverschlüsselt im privaten App-Speicher, max. 5). */
    suspend fun sicherheitskopie(geschuetzt: String? = null): String {
        val datei = erstelleDatei()
        val lokal = ziele.lokal()
        val name = BackupDateiname.erzeugen(zeit.jetzt(), datei.geraetName)
        lokal.schreiben(name, BackupJson.json.encodeToString(BackupDatei.serializer(), datei).toByteArray(Charsets.UTF_8))
        aufraeumen(lokal, datei.geraetName, LOKALE_KOPIEN, geschuetzt)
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

    /**
     * Liest und entschlüsselt eine Backup-Datei und hebt sie auf das aktuelle Schema.
     * Verschlüsselte Dateien: zuerst mit dem gespeicherten Schlüssel (gleicher Salt), sonst per [passwort].
     * @throws PasswortNoetigException wenn verschlüsselt und kein passendes Passwort vorliegt
     * @throws FalschesPasswortException bei falschem Passwort
     * @throws BackupVersionException wenn die Datei von einer neueren App-Version stammt
     */
    suspend fun dekodiere(inhalt: ByteArray, passwort: CharArray?): Pair<BackupDatei, Boolean> {
        val verschluesselt = BackupVerschluesselung.istVerschluesselt(inhalt)
        val klartext = if (!verschluesselt) {
            inhalt
        } else {
            val huelle = BackupVerschluesselung.huelle(inhalt)
            val konfig = prefs.konfig.first()
            val eigener = runCatching { gespeicherterSchluessel(konfig) }.getOrNull()
                ?.takeIf { BackupVerschluesselung.b64(it.salt) == huelle.salt && it.iterationen == huelle.iterationen }
            when {
                eigener != null -> BackupVerschluesselung.entschluesseln(huelle, eigener.schluessel)
                passwort != null -> BackupVerschluesselung.entschluesseln(inhalt, passwort)
                else -> throw PasswortNoetigException()
            }
        }
        val json = BackupJson.json.parseToJsonElement(klartext.toString(Charsets.UTF_8)).jsonObject
        val aktuell: JsonObject = BackupMigration.aufAktuell(json)
        return BackupJson.json.decodeFromJsonElement(BackupDatei.serializer(), aktuell) to verschluesselt
    }

    suspend fun vorschau(e: BackupEintrag, passwort: CharArray?): BackupVorschau {
        val (datei, verschluesselt) = dekodiere(lesen(e), passwort)
        val tage = datei.daten.zeitbuchungen.filter { it.zeit.deletedAt == null }.map { it.beginn.take(10) }.map(LocalDate::parse) +
            datei.daten.abwesenheiten.filter { it.zeit.deletedAt == null }.map { LocalDate.parse(it.datum) }
        return BackupVorschau(
            eintrag = e,
            schemaVersion = datei.schemaVersion,
            appVersion = datei.appVersion,
            erstelltAm = Instant.parse(datei.erstelltAm),
            geraetName = datei.geraetName,
            anzahlBuchungen = datei.daten.zeitbuchungen.count { it.zeit.deletedAt == null },
            anzahlAbwesenheiten = datei.daten.abwesenheiten.count { it.zeit.deletedAt == null },
            von = tage.minOrNull(),
            bis = tage.maxOrNull(),
            verschluesselt = verschluesselt,
        )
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
        val buchungen = d.zeitbuchungen.map { it.entity() }
        val abwesenheiten = d.abwesenheiten.map { it.entity() }
        val tagesinfos = d.tagesinfos.map { it.entity() }
        val modelle = d.arbeitszeitmodelle.map { it.entity() }
        val jahre = d.jahreskonfigs.map { it.entity() }
        val einstellungen = d.einstellungen?.entity()
        db.withTransaction {
            db.zeitbuchungDao().leeren(); db.zeitbuchungDao().einfuegen(buchungen)
            db.abwesenheitDao().leeren(); db.abwesenheitDao().einfuegen(abwesenheiten)
            db.tagesinfoDao().leeren(); db.tagesinfoDao().einfuegen(tagesinfos)
            db.arbeitszeitmodellDao().leeren(); db.arbeitszeitmodellDao().einfuegen(modelle)
            db.jahreskonfigDao().leeren(); db.jahreskonfigDao().einfuegen(jahre)
            db.einstellungenDao().leeren(); db.einstellungenDao().einfuegen(listOfNotNull(einstellungen))
        }
        val m = d.appEinstellungen.erinnerungMinuteDesTages.coerceIn(0, 24 * 60 - 1)
        appPrefs.setzeErinnerung(LocalTime.of(m / 60, m % 60), d.appEinstellungen.erinnerungAktiv)
        appPrefs.setzeEintragErinnerung(d.appEinstellungen.eintragErinnerungAktiv)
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
