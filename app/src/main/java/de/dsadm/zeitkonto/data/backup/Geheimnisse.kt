package de.dsadm.zeitkonto.data.backup

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Verschlüsselt kleine Geheimnisse (WebDAV-Passwort, Backup-Schlüssel) für die Ablage im DataStore. */
interface GeheimnisSpeicher {
    fun verschluesseln(klartext: ByteArray): String
    /** @return `null`, wenn nicht entschlüsselbar (z. B. nach Gerätewechsel – Keystore-Schlüssel fehlt). */
    fun entschluesseln(text: String): ByteArray?
}

/** AES-256-GCM mit einem nicht exportierbaren Schlüssel im Android Keystore. */
@Singleton
class KeystoreGeheimnisSpeicher(private val alias: String) : GeheimnisSpeicher {
    @Inject constructor() : this(ALIAS)

    companion object {
        const val ALIAS = "zeitkonto_geheimnisse"
    }

    private fun schluessel(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    override fun verschluesseln(klartext: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, schluessel())
        val geheim = cipher.doFinal(klartext)
        val enc = Base64.getEncoder()
        return enc.encodeToString(cipher.iv) + ":" + enc.encodeToString(geheim)
    }

    override fun entschluesseln(text: String): ByteArray? = runCatching {
        val (iv, geheim) = text.split(":", limit = 2).map { Base64.getDecoder().decode(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, schluessel(), GCMParameterSpec(128, iv))
        cipher.doFinal(geheim)
    }.getOrNull()
}
