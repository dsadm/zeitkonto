package de.dsadm.zeitkonto.data.backup

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Zugriff auf Geräte im Heimnetz (z. B. ein NAS unter 192.168.x.x oder diskstation.local).
 *
 * Ab Android 17 (API 37) braucht eine App mit targetSdk 37 dafür die Laufzeitberechtigung
 * [BERECHTIGUNG]; ohne sie scheitert die Verbindung wie bei einem nicht erreichbaren Server.
 * Damit die Meldung stimmt, prüft die WebDAV-Sicherung nach einem Verbindungsfehler, ob das Ziel im
 * Heimnetz liegt und die Berechtigung fehlt.
 */
object Heimnetz {
    /** `Manifest.permission.ACCESS_LOCAL_NETWORK`, als Text: die Konstante gibt es erst ab API 37. */
    const val BERECHTIGUNG = "android.permission.ACCESS_LOCAL_NETWORK"

    /** Ab dieser API-Stufe gilt die Heimnetz-Sperre. */
    const val AB_API = 37

    /** Braucht die App die Berechtigung und hat sie nicht? */
    fun berechtigungFehlt(context: Context): Boolean =
        Build.VERSION.SDK_INT >= AB_API &&
            ContextCompat.checkSelfPermission(context, BERECHTIGUNG) != PackageManager.PERMISSION_GRANTED

    /**
     * Liegt [host] im Heimnetz? `.local`-Namen (mDNS) gelten immer als Heimnetz, andere Namen werden
     * mit [aufloesen] aufgelöst. Läuft im Netz-Thread (DNS).
     */
    fun istLokal(host: String, aufloesen: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() }): Boolean {
        if (host.trimEnd('.').endsWith(".local", ignoreCase = true)) return true
        val adressen = runCatching { aufloesen(host) }.getOrDefault(emptyList())
        return adressen.any(::istLokal)
    }

    /** Private, link-lokale und Loopback-Adressen; bei IPv6 auch Unique Local (fc00::/7). */
    fun istLokal(adresse: InetAddress): Boolean =
        adresse.isSiteLocalAddress || adresse.isLinkLocalAddress || adresse.isLoopbackAddress ||
            (adresse is Inet6Address && (adresse.address[0].toInt() and 0xFE) == 0xFC)
}
