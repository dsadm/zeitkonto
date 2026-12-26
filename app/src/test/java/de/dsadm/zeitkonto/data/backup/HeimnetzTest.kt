package de.dsadm.zeitkonto.data.backup

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class HeimnetzTest {
    private fun ip(text: String) = InetAddress.getByName(text)

    /** Löst nur feste Namen auf; alles andere ist unbekannt (kein echtes DNS im Test). */
    private fun aufloeser(vararg eintraege: Pair<String, String>): (String) -> List<InetAddress> {
        val karte = eintraege.toMap()
        return { host -> karte[host]?.let { listOf(ip(it)) } ?: throw UnknownHostException(host) }
    }

    @Test
    fun `private IPv4-Bereiche sind Heimnetz`() {
        listOf("192.168.1.20", "10.0.0.5", "172.16.3.4", "172.31.255.1", "169.254.10.10", "127.0.0.1").forEach {
            assertWithMessage(it).that(Heimnetz.istLokal(ip(it))).isTrue()
        }
    }

    @Test
    fun `oeffentliche Adressen sind kein Heimnetz`() {
        listOf("8.8.8.8", "172.32.0.1", "100.64.0.1", "2a00:1450:4001::200e").forEach {
            assertWithMessage(it).that(Heimnetz.istLokal(ip(it))).isFalse()
        }
    }

    @Test
    fun `IPv6 link-local und ULA sind Heimnetz`() {
        listOf("fe80::1", "fd12:3456::1", "fc00::1", "::1").forEach {
            assertWithMessage(it).that(Heimnetz.istLokal(ip(it))).isTrue()
        }
    }

    @Test
    fun `Hostname wird aufgeloest`() {
        val aufloesen = aufloeser("nas.fritz.box" to "192.168.178.5", "cloud.example.org" to "93.184.216.34")
        assertThat(Heimnetz.istLokal("nas.fritz.box", aufloesen)).isTrue()
        assertThat(Heimnetz.istLokal("cloud.example.org", aufloesen)).isFalse()
    }

    @Test
    fun `local-Namen zaehlen auch ohne Aufloesung als Heimnetz`() {
        assertThat(Heimnetz.istLokal("diskstation.local", aufloeser())).isTrue()
        assertThat(Heimnetz.istLokal("DiskStation.LOCAL.", aufloeser())).isTrue()
    }

    @Test
    fun `unbekannter Name ist kein Heimnetz`() {
        assertThat(Heimnetz.istLokal("gibt-es-nicht.example", aufloeser())).isFalse()
    }
}
