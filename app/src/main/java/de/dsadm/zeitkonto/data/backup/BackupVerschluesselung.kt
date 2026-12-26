package de.dsadm.zeitkonto.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Aus einem Passwort abgeleiteter Schlüssel samt Ableitungsparametern. Das Passwort selbst wird nie gespeichert. */
class AbgeleiteterSchluessel(val schluessel: ByteArray, val salt: ByteArray, val iterationen: Int)

/** Hülle einer verschlüsselten Backup-Datei. Metadaten (Zeitpunkt, Gerät) bleiben lesbar für die Auswahlliste. */
@Serializable
data class VerschluesselteDatei(
    val format: String = FORMAT,
    val version: Int = 1,
    val kdf: String = KDF,
    val iterationen: Int,
    val salt: String,
    val iv: String,
    val erstelltAm: String,
    val geraetName: String,
    val daten: String,
) {
    companion object {
        const val FORMAT = "zeitkonto-verschluesselt"
        const val KDF = "PBKDF2WithHmacSHA256"
    }
}

class FalschesPasswortException : Exception("Wrong password or damaged file")

/** Die Datei ist kein gültiges Backup, z. B. mit unsinnigen Ableitungsparametern. */
class UngueltigeDateiException(meldung: String) : Exception(meldung)

/**
 * AES-256-GCM mit Schlüsselableitung per PBKDF2-HMAC-SHA256.
 * Jede Datei erhält einen neuen zufälligen IV; der Salt gehört zum abgeleiteten Schlüssel.
 */
object BackupVerschluesselung {
    /**
     * Für neu abgeleitete Schlüssel (OWASP-Empfehlung für PBKDF2-HMAC-SHA256). Jede Datei trägt die
     * Zahl, mit der ihr Schlüssel abgeleitet wurde. Ein schon eingerichteter Schlüssel behält seine
     * Zahl, bis die Verschlüsselung mit dem Passwort neu eingerichtet wird.
     */
    const val ITERATIONEN = 600_000

    /** Bisheriger Wert; gilt für gespeicherte Schlüssel ohne vermerkte Iterationszahl. */
    const val ITERATIONEN_BISHER = 310_000

    /** Obergrenze für die Iterationszahl aus einer Datei; reichlich Luft für künftige Erhöhungen. */
    const val MAX_ITERATIONEN = 5_000_000
    private const val SCHLUESSEL_BITS = 256
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val zufall = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun ableiten(passwort: CharArray, salt: ByteArray = zufall(16), iterationen: Int = ITERATIONEN): AbgeleiteterSchluessel {
        val spec = PBEKeySpec(passwort, salt, iterationen, SCHLUESSEL_BITS)
        try {
            val schluessel = SecretKeyFactory.getInstance(VerschluesselteDatei.KDF).generateSecret(spec).encoded
            return AbgeleiteterSchluessel(schluessel, salt, iterationen)
        } finally {
            spec.clearPassword()
        }
    }

    fun verschluesseln(klartext: ByteArray, s: AbgeleiteterSchluessel, erstelltAm: String, geraetName: String): ByteArray {
        val iv = zufall(IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(s.schluessel, "AES"), GCMParameterSpec(TAG_BITS, iv))
        // Metadaten als zusätzliche authentifizierte Daten: Manipulation fällt beim Entschlüsseln auf
        cipher.updateAAD(aad(erstelltAm, geraetName))
        val geheim = cipher.doFinal(klartext)
        val datei = VerschluesselteDatei(
            iterationen = s.iterationen,
            salt = b64(s.salt),
            iv = b64(iv),
            erstelltAm = erstelltAm,
            geraetName = geraetName,
            daten = b64(geheim),
        )
        return json.encodeToString(VerschluesselteDatei.serializer(), datei).toByteArray(Charsets.UTF_8)
    }

    fun istVerschluesselt(inhalt: ByteArray): Boolean = runCatching { huelle(inhalt) }.isSuccess

    fun huelle(inhalt: ByteArray): VerschluesselteDatei {
        val d = json.decodeFromString(VerschluesselteDatei.serializer(), inhalt.toString(Charsets.UTF_8))
        require(d.format == VerschluesselteDatei.FORMAT) { "Not an encrypted Zeitkonto backup" }
        return d
    }

    /** @throws UngueltigeDateiException bei unsinniger Iterationszahl – eine manipulierte Datei soll die App nicht lahmlegen */
    fun entschluesseln(inhalt: ByteArray, passwort: CharArray): ByteArray {
        val d = huelle(inhalt)
        if (d.iterationen !in 1..MAX_ITERATIONEN) throw UngueltigeDateiException("Invalid iteration count: ${d.iterationen}")
        val s = ableiten(passwort, unb64(d.salt), d.iterationen)
        return entschluesseln(d, s.schluessel)
    }

    fun entschluesseln(d: VerschluesselteDatei, schluessel: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(schluessel, "AES"), GCMParameterSpec(TAG_BITS, unb64(d.iv)))
        cipher.updateAAD(aad(d.erstelltAm, d.geraetName))
        return try {
            cipher.doFinal(unb64(d.daten))
        } catch (_: AEADBadTagException) {
            throw FalschesPasswortException()
        }
    }

    private fun aad(erstelltAm: String, geraetName: String) = "$erstelltAm|$geraetName".toByteArray(Charsets.UTF_8)
    private fun zufall(n: Int) = ByteArray(n).also(zufall::nextBytes)
    fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)
}
