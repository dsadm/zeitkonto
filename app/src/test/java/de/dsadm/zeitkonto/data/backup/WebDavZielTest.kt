package de.dsadm.zeitkonto.data.backup

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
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
