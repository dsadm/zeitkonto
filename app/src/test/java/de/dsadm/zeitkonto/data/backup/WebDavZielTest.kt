package de.dsadm.zeitkonto.data.backup

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import de.dsadm.zeitkonto.di.DataModule
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WebDavZielTest {
    private val server = MockWebServer()
    private lateinit var ziel: WebDavZiel

    @Before
    fun setUp() {
        server.start()
        ziel = WebDavZiel(server.url("/dav/zeitkonto").toString(), "david", "pw", OkHttpClient())
    }

    @After
    fun tearDown() = server.close()

    private fun antwort(code: Int, body: String = "") = MockResponse.Builder().code(code).body(body).build()

    @Test
    fun `gesperrtes Heimnetz wird als eigener Fehler gemeldet`() {
        val url = server.url("/dav/zeitkonto").toString()
        server.close() // Verbindung schlägt fehl wie bei fehlender Heimnetz-Berechtigung
        val gesperrt = WebDavZiel(url, "david", "pw", OkHttpClient(), heimnetzGesperrt = { true })
        val e = assertThrows(SicherungsFehler::class.java) { runBlocking { gesperrt.verbindungTesten() } }
        assertThat(e.grund).isEqualTo(FehlerGrund.HEIMNETZ)
        assertThat(FehlerInfo.aus(e).wiederholbar).isFalse()
    }

    @Test
    fun `ohne Heimnetz-Sperre bleibt es bei nicht erreichbar`() {
        val url = server.url("/dav/zeitkonto").toString()
        server.close()
        val offen = WebDavZiel(url, "david", "pw", OkHttpClient(), heimnetzGesperrt = { false })
        val e = assertThrows(SicherungsFehler::class.java) { runBlocking { offen.verbindungTesten() } }
        assertThat(e.grund).isEqualTo(FehlerGrund.NICHT_ERREICHBAR)
    }

    @Test
    fun `Datei hochladen mit Basic-Auth`() {
        server.enqueue(antwort(201))
        runBlocking { ziel.schreiben("zeitkonto-20261129-100000-Pixel.json", "{}".toByteArray()) }
        val r = server.takeRequest()
        assertThat(r.method).isEqualTo("PUT")
        assertThat(r.url.encodedPath).isEqualTo("/dav/zeitkonto/zeitkonto-20261129-100000-Pixel.json")
        assertThat(r.headers["Authorization"]).isEqualTo("Basic ZGF2aWQ6cHc=")
        assertThat(r.body?.utf8()).isEqualTo("{}")
    }

    @Test
    fun `Fehlender Ordner wird angelegt`() {
        server.enqueue(antwort(409))
        server.enqueue(antwort(201))
        server.enqueue(antwort(201))
        runBlocking { ziel.schreiben("zeitkonto-20261129-100000-Pixel.json", "{}".toByteArray()) }
        assertThat(server.takeRequest().method).isEqualTo("PUT")
        val mkcol = server.takeRequest()
        assertThat(mkcol.method).isEqualTo("MKCOL")
        assertThat(mkcol.url.encodedPath).isEqualTo("/dav/zeitkonto/")
        assertThat(server.takeRequest().method).isEqualTo("PUT")
    }

    @Test
    fun `Auflisten liest PROPFIND-Antwort`() {
        val xml = """<?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response><d:href>/dav/zeitkonto/</d:href></d:response>
              <d:response><d:href>/dav/zeitkonto/zeitkonto-20261129-100000-Pixel.json</d:href></d:response>
              <d:response><d:href>/dav/zeitkonto/zeitkonto-20261128-100000-Pixel%2010.json</d:href></d:response>
              <d:response><d:href>/dav/zeitkonto/notiz.txt</d:href></d:response>
            </d:multistatus>"""
        server.enqueue(antwort(207, xml))
        val namen = runBlocking { ziel.auflisten() }
        assertThat(namen).containsExactly("zeitkonto-20261129-100000-Pixel.json")
        val r = server.takeRequest()
        assertThat(r.method).isEqualTo("PROPFIND")
        assertThat(r.headers["Depth"]).isEqualTo("1")
    }

    @Test
    fun `Lesen, Loeschen und leerer Ordner`() {
        server.enqueue(antwort(200, "inhalt"))
        server.enqueue(antwort(204))
        server.enqueue(antwort(404))
        assertThat(runBlocking { ziel.lesen("zeitkonto-20261129-100000-Pixel.json") }.toString(Charsets.UTF_8)).isEqualTo("inhalt")
        runBlocking { ziel.loeschen("zeitkonto-20261129-100000-Pixel.json") }
        assertThat(server.takeRequest().method).isEqualTo("GET")
        assertThat(server.takeRequest().method).isEqualTo("DELETE")
        assertThat(runBlocking { ziel.auflisten() }).isEmpty()
    }

    @Test
    fun `Anmeldung abgelehnt und Server nicht erreichbar`() {
        server.enqueue(antwort(401))
        val e = assertThrows(SicherungsFehler::class.java) { runBlocking { ziel.verbindungTesten() } }
        assertThat(e.grund).isEqualTo(FehlerGrund.ANMELDUNG)
        server.close()
        val weg = assertThrows(SicherungsFehler::class.java) { runBlocking { ziel.lesen("x") } }
        assertThat(weg.grund).isEqualTo(FehlerGrund.NICHT_ERREICHBAR)
    }

    @Test
    fun `Verbindungstest legt fehlenden Ordner an`() {
        server.enqueue(antwort(404))
        server.enqueue(antwort(201))
        runBlocking { ziel.verbindungTesten() }
        assertThat(server.takeRequest().method).isEqualTo("PROPFIND")
        assertThat(server.takeRequest().method).isEqualTo("MKCOL")
    }
}

/**
 * Echte Weiterleitung von https auf http: Mit dem Client der App (followSslRedirects = false) darf beim
 * unverschlüsselten Server nichts ankommen – sonst gingen Zugangsdaten bzw. Backups im Klartext übers Netz.
 */
@RunWith(RobolectricTestRunner::class)
class WebDavWeiterleitungTest {
    private val localhost = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
    private val serverZertifikat = HandshakeCertificates.Builder().heldCertificate(localhost).build()
    private val clientVertrauen = HandshakeCertificates.Builder().addTrustedCertificate(localhost.certificate).build()
    private val https = MockWebServer()
    private val http = MockWebServer()

    @Before
    fun setUp() {
        https.useHttps(serverZertifikat.sslSocketFactory())
        https.start()
        http.start()
        https.enqueue(MockResponse.Builder().code(302).addHeader("Location", http.url("/dav/zeitkonto/").toString()).build())
        http.enqueue(MockResponse.Builder().code(207).body("<d:multistatus xmlns:d=\"DAV:\"/>").build())
    }

    @After
    fun tearDown() {
        https.close()
        http.close()
    }

    private fun ziel(client: OkHttpClient) = WebDavZiel(
        https.url("/dav/zeitkonto").toString().replace("127.0.0.1", "localhost"), "david", "pw",
        client.newBuilder().sslSocketFactory(clientVertrauen.sslSocketFactory(), clientVertrauen.trustManager).build(),
    )

    @Test
    fun `Weiterleitung auf http wird mit dem App-Client nicht verfolgt`() {
        val e = assertThrows(SicherungsFehler::class.java) { runBlocking { ziel(DataModule.httpClient()).verbindungTesten() } }
        assertThat(e.grund).isEqualTo(FehlerGrund.SERVER)
        assertThat(e.detail).isEqualTo("302")
        assertThat(https.requestCount).isEqualTo(1)
        assertThat(http.requestCount).isEqualTo(0)
    }

    @Test
    fun `Gegenprobe - ohne die Einstellung wuerde OkHttp auf http weiterleiten`() {
        runBlocking { ziel(OkHttpClient.Builder().followSslRedirects(true).build()).verbindungTesten() }
        assertThat(http.requestCount).isEqualTo(1)
    }
}
