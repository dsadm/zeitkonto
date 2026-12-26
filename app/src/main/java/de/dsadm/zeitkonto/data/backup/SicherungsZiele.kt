package de.dsadm.zeitkonto.data.backup

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import javax.net.ssl.SSLException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Ein Ort, an dem Backup-Dateien liegen. Alle Operationen arbeiten mit reinen Dateinamen. */
interface SicherungsZiel {
    suspend fun schreiben(name: String, inhalt: ByteArray)
    suspend fun auflisten(): List<String>
    suspend fun lesen(name: String): ByteArray
    suspend fun loeschen(name: String)
}

/**
 * Gründe für Sicherungsfehler; die Texte liefert die UI aus strings.xml in der App-Sprache. Das
 * Detail ist bewusst technisch und sprachneutral (HTTP-Code, Dateiname, Englisch).
 */
enum class FehlerGrund {
    KEIN_ZUGRIFF, NICHT_ERREICHBAR, ZERTIFIKAT, ANMELDUNG, SERVER, DATEI, WEBDAV_PASSWORT, SCHLUESSEL, KEIN_ZIEL, UNSICHER, ZU_GROSS,
    PASSWORT_NOETIG, FALSCHES_PASSWORT, NEUERE_VERSION, UNBEKANNT,

    /** Ziel im Heimnetz, aber die Berechtigung dafür fehlt (ab Android 17, siehe [Heimnetz]). */
    HEIMNETZ,
}

class SicherungsFehler(val grund: FehlerGrund, val detail: String? = null, cause: Throwable? = null) :
    IOException(listOfNotNull(grund.name, detail).joinToString(": "), cause)

/**
 * Fehlergrund und technisches Detail für Anzeige und Status. Als Detail bleiben nur sprachneutrale
 * Angaben wie HTTP-Code, Größe oder Dateiname – nie der rohe Text einer Exception (der wäre z. B.
 * englisch mitten in der deutschen Oberfläche).
 */
data class FehlerInfo(val grund: FehlerGrund, val detail: String? = null) {
    fun alsText() = listOfNotNull(grund.name, detail).joinToString("|")

    /**
     * Lohnt eine automatische Wiederholung? Nur wenn der Fehler vorübergehend sein kann: Server nicht
     * erreichbar oder Serverfehler 5xx. Anmeldung (401), fehlende Rechte (403), Schlüssel usw. behebt
     * eine Wiederholung nicht.
     */
    val wiederholbar: Boolean
        get() = grund == FehlerGrund.NICHT_ERREICHBAR || (grund == FehlerGrund.SERVER && detail?.toIntOrNull() in 500..599)

    companion object {
        fun aus(t: Throwable): FehlerInfo = when (t) {
            is SicherungsFehler -> FehlerInfo(t.grund, t.detail)
            // Eigene Texte statt der Exception-Meldung, damit nichts in der falschen Sprache erscheint
            is PasswortNoetigException -> FehlerInfo(FehlerGrund.PASSWORT_NOETIG)
            is FalschesPasswortException -> FehlerInfo(FehlerGrund.FALSCHES_PASSWORT)
            is UngueltigeDateiException -> FehlerInfo(FehlerGrund.DATEI)
            is BackupVersionException -> FehlerInfo(FehlerGrund.NEUERE_VERSION)
            // Zertifikat ungültig oder nicht vertrauenswürdig: Wiederholen hilft nicht
            is SSLException -> FehlerInfo(FehlerGrund.ZERTIFIKAT)
            is IOException -> FehlerInfo(FehlerGrund.NICHT_ERREICHBAR)
            else -> FehlerInfo(FehlerGrund.UNBEKANNT)
        }

        /** Liest den gespeicherten Status; rohe Exception-Texte älterer Versionen fallen dabei weg. */
        fun ausText(text: String): FehlerInfo {
            val teile = text.split("|", limit = 2)
            val grund = runCatching { FehlerGrund.valueOf(teile[0]) }.getOrDefault(FehlerGrund.UNBEKANNT)
            return FehlerInfo(grund, teile.getOrNull(1)?.takeIf { grund in MIT_DETAIL })
        }

        /** Gründe, deren Detail sprachneutral ist (HTTP-Code, Größe, Dateiname). */
        private val MIT_DETAIL = setOf(FehlerGrund.ANMELDUNG, FehlerGrund.SERVER, FehlerGrund.ZU_GROSS, FehlerGrund.DATEI)
    }
}

/** Obergrenze für gelesene Dateien und Server-Antworten (Schutz vor Speicherüberlauf). */
const val MAX_DATEI_BYTES = 20 * 1024 * 1024

/** Liest höchstens [max] Bytes; größere Dateien werden mit [FehlerGrund.ZU_GROSS] abgelehnt. */
fun java.io.InputStream.lesenBegrenzt(max: Int = MAX_DATEI_BYTES): ByteArray {
    val puffer = java.io.ByteArrayOutputStream()
    val block = ByteArray(64 * 1024)
    var gesamt = 0L
    while (true) {
        val n = read(block)
        if (n < 0) break
        gesamt += n
        if (gesamt > max) throw SicherungsFehler(FehlerGrund.ZU_GROSS, "${max / (1024 * 1024)} MB")
        puffer.write(block, 0, n)
    }
    return puffer.toByteArray()
}

/** Nur verschlüsselte WebDAV-Verbindungen; Zugangsdaten gehen nie im Klartext über das Netz. */
fun pruefeHttps(url: String) {
    if (!url.trim().startsWith("https://", ignoreCase = true)) throw SicherungsFehler(FehlerGrund.UNSICHER)
}

/**
 * Dateinamen: zeitkonto-YYYYMMDD-HHMMSS-<geraet>_<kennung>.json (Zeit in UTC). Die Kennung stammt
 * aus der app-eigenen Geräte-Id und unterscheidet Geräte gleichen Modells; ältere Dateien haben
 * keine Kennung.
 */
object BackupDateiname {
    private val ZEIT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    private val MUSTER = Regex("""zeitkonto-(\d{8}-\d{6})-([A-Za-z0-9-]+?)(?:_([0-9a-f]{8}))?\.json""")

    fun erzeugen(zeitpunkt: Instant, geraet: String, kennung: String?): String =
        "zeitkonto-${ZEIT.format(zeitpunkt.atOffset(ZoneOffset.UTC))}-${kuerzel(geraet)}${kennung?.let { "_$it" }.orEmpty()}.json"

    /** Kurze Kennung aus der Geräte-Id (die ersten 8 Hex-Zeichen). */
    fun kennung(geraetId: String): String = geraetId.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }.take(8).padEnd(8, '0')

    /** Kennung aus einem Dateinamen; `null` bei älteren Dateien ohne Kennung. */
    fun kennungAus(name: String): String? = MUSTER.matchEntire(name)?.groupValues?.get(3)?.ifEmpty { null }

    fun kuerzel(geraet: String): String = geraet.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(40).ifEmpty { "geraet" }

    fun istBackup(name: String) = MUSTER.matches(name)

    fun zeitpunkt(name: String): Instant? = MUSTER.matchEntire(name)?.groupValues?.get(1)
        ?.let { LocalDateTime.parse(it, ZEIT).toInstant(ZoneOffset.UTC) }

    fun geraet(name: String): String? = MUSTER.matchEntire(name)?.groupValues?.get(2)
}

/** Lokaler Ordner im App-Speicher (für automatische Sicherheitskopien vor einer Wiederherstellung). */
class LokalesZiel(private val ordner: File) : SicherungsZiel {
    override suspend fun schreiben(name: String, inhalt: ByteArray) = withContext(Dispatchers.IO) {
        ordner.mkdirs()
        val tmp = File(ordner, "$name.tmp")
        tmp.writeBytes(inhalt)
        val ziel = File(ordner, name)
        // Gleicher Name (zwei Kopien in derselben Sekunde): nicht jedes Dateisystem überschreibt beim Umbenennen
        if (!tmp.renameTo(ziel) && !(ziel.delete() && tmp.renameTo(ziel))) throw SicherungsFehler(FehlerGrund.DATEI)
    }

    override suspend fun auflisten(): List<String> = withContext(Dispatchers.IO) {
        ordner.listFiles()?.map { it.name }?.filter(BackupDateiname::istBackup).orEmpty()
    }

    override suspend fun lesen(name: String): ByteArray = withContext(Dispatchers.IO) { File(ordner, name).readBytes() }

    override suspend fun loeschen(name: String) {
        withContext(Dispatchers.IO) { File(ordner, name).delete() }
    }
}

/** Vom Nutzer gewählter Ordner über das Storage Access Framework (lokal, Google Drive, Nextcloud, …). */
class SafZiel(private val context: Context, private val ordnerUri: Uri) : SicherungsZiel {
    private fun ordner(): DocumentFile = DocumentFile.fromTreeUri(context, ordnerUri)
        ?.takeIf { it.canWrite() } ?: throw SicherungsFehler(FehlerGrund.KEIN_ZUGRIFF)

    override suspend fun schreiben(name: String, inhalt: ByteArray) = withContext(Dispatchers.IO) {
        val o = ordner()
        o.findFile(name)?.delete()
        val datei = o.createFile("application/json", name) ?: throw SicherungsFehler(FehlerGrund.DATEI)
        context.contentResolver.openOutputStream(datei.uri, "wt")?.use { it.write(inhalt) }
            ?: throw SicherungsFehler(FehlerGrund.DATEI)
    }

    override suspend fun auflisten(): List<String> = withContext(Dispatchers.IO) {
        ordner().listFiles().mapNotNull { it.name }.filter(BackupDateiname::istBackup)
    }

    override suspend fun lesen(name: String): ByteArray = withContext(Dispatchers.IO) {
        val datei = ordner().findFile(name) ?: throw SicherungsFehler(FehlerGrund.DATEI, name)
        context.contentResolver.openInputStream(datei.uri)?.use { it.lesenBegrenzt() } ?: throw SicherungsFehler(FehlerGrund.DATEI)
    }

    override suspend fun loeschen(name: String) {
        withContext(Dispatchers.IO) { ordner().findFile(name)?.delete() }
    }
}

/**
 * WebDAV-Server (z. B. Synology-NAS, Nextcloud). Die URL zeigt auf den Sicherungsordner.
 * [heimnetzGesperrt] sagt nach einem Verbindungsfehler, ob der Host im Heimnetz liegt und die
 * Berechtigung dafür fehlt (läuft im Netz-Thread, darf DNS fragen).
 */
class WebDavZiel(
    url: String,
    private val benutzer: String,
    private val passwort: String,
    private val client: OkHttpClient,
    private val heimnetzGesperrt: (host: String) -> Boolean = { false },
) : SicherungsZiel {
    private val basis: HttpUrl = (if (url.endsWith("/")) url else "$url/").toHttpUrl()
    private val anmeldung = Credentials.basic(benutzer, passwort, Charsets.UTF_8)

    private fun anfrage(url: HttpUrl) = Request.Builder().url(url).header("Authorization", anmeldung)
    private fun datei(name: String) = basis.newBuilder().addPathSegment(name).build()

    private suspend fun <T> ausfuehren(request: Request, block: (Response) -> T): T = withContext(Dispatchers.IO) {
        try {
            client.newCall(request).execute().use(block)
        } catch (e: IOException) {
            if (e is SicherungsFehler) throw e
            val grund = when {
                e is SSLException -> FehlerGrund.ZERTIFIKAT
                heimnetzGesperrt(request.url.host) -> FehlerGrund.HEIMNETZ
                else -> FehlerGrund.NICHT_ERREICHBAR
            }
            throw SicherungsFehler(grund, cause = e)
        }
    }

    private fun pruefe(r: Response, vararg erlaubt: Int) {
        if (r.code == 401) throw SicherungsFehler(FehlerGrund.ANMELDUNG, "401")
        if (!r.isSuccessful && r.code !in erlaubt) throw SicherungsFehler(FehlerGrund.SERVER, r.code.toString())
    }

    /** Prüft die Verbindung und legt den Ordner an, falls er fehlt. */
    suspend fun verbindungTesten() {
        val vorhanden = ausfuehren(propfind(basis, tiefe = 0)) { r -> pruefe(r, 404); r.code != 404 }
        if (!vorhanden) ordnerAnlegen()
    }

    private suspend fun ordnerAnlegen() {
        ausfuehren(anfrage(basis).method("MKCOL", null).build()) { r -> pruefe(r, 405) }
    }

    override suspend fun schreiben(name: String, inhalt: ByteArray) {
        val body = inhalt.toRequestBody("application/json".toMediaType())
        val ok = ausfuehren(anfrage(datei(name)).put(body).build()) { r -> pruefe(r, 404, 409); r.isSuccessful }
        if (!ok) {
            // Ordner fehlt: anlegen und erneut versuchen
            ordnerAnlegen()
            ausfuehren(anfrage(datei(name)).put(body).build()) { r -> pruefe(r) }
        }
    }

    override suspend fun auflisten(): List<String> = ausfuehren(propfind(basis, tiefe = 1)) { r ->
        if (r.code == 404) return@ausfuehren emptyList()
        pruefe(r)
        hrefs(r.body.byteStream().lesenBegrenzt().toString(Charsets.UTF_8)).mapNotNull { href -> href.trimEnd('/').substringAfterLast('/').let(::dekodiere) }
            .filter(BackupDateiname::istBackup)
    }

    override suspend fun lesen(name: String): ByteArray =
        ausfuehren(anfrage(datei(name)).get().build()) { r -> pruefe(r); r.body.byteStream().lesenBegrenzt() }

    override suspend fun loeschen(name: String) {
        ausfuehren(anfrage(datei(name)).delete().build()) { r -> pruefe(r, 404) }
    }

    private fun propfind(url: HttpUrl, tiefe: Int): Request {
        val xml = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
        return anfrage(url).header("Depth", tiefe.toString())
            .method("PROPFIND", xml.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .build()
    }

    private fun dekodiere(s: String): String = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    companion object {
        /** Liest alle `href`-Elemente einer PROPFIND-Antwort (Namensraum-unabhängig). */
        fun hrefs(xml: String): List<String> {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(xml.reader())
            val ergebnis = mutableListOf<String>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name.equals("href", ignoreCase = true)) {
                    ergebnis += parser.nextText().trim()
                }
            }
            return ergebnis
        }
    }
}
