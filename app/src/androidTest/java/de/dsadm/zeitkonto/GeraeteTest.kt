package de.dsadm.zeitkonto

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.backup.BackupVerschluesselung
import de.dsadm.zeitkonto.data.backup.KeystoreGeheimnisSpeicher
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.export.HomeofficeTag
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.export.ExportDienst
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Prüft auf echter Hardware, was Robolectric nicht abbildet: PDF-Erzeugung und Android Keystore.
 * Greift nicht auf die Daten der App zu (eigener Keystore-Alias, PDF nur aus Testdaten).
 */
@RunWith(AndroidJUnit4::class)
class GeraeteTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAlias = "zeitkonto_geraetetest"

    @After
    fun aufraeumen() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(testAlias)
    }

    @Test
    fun homeofficePdfMehrseitig() {
        val keineDaten = object : KontoRepository { override val kontoDaten: Flow<KontoDaten?> = flowOf(null) }
        val uhr = object : Zeitgeber {
            override fun jetzt(): Instant = Instant.parse("2026-11-29T12:00:00Z")
            override fun zone(): ZoneId = ZoneId.of("Europe/Berlin")
        }
        val tage = (0 until 120L).map { i ->
            HomeofficeTag(LocalDate.of(2026, 1, 5).plusDays(i), Duration.ofMinutes(480 + i), if (i % 30 == 0L) AbwesenheitsTyp.KRANK else null)
        }
        val pdf = ExportDienst(context, keineDaten, uhr).homeofficePdfRendern(2026, tage, LocalDate.of(2026, 11, 29))
        val text = pdf.toString(Charsets.ISO_8859_1)
        assertThat(text).startsWith("%PDF")
        // 120 Zeilen passen nicht auf eine A4-Seite
        assertThat(Regex("/Type\\s*/Page[^s]").findAll(text).count()).isAtLeast(2)
    }

    @Test
    fun keystoreVerschluesseltUndEntschluesselt() {
        val speicher = KeystoreGeheimnisSpeicher(testAlias)
        val geheim = "WebDAV-Passwort äöü".toByteArray()
        val abgelegt = speicher.verschluesseln(geheim)
        assertThat(abgelegt).doesNotContain("WebDAV")
        assertThat(speicher.entschluesseln(abgelegt)).isEqualTo(geheim)
        // Manipulierter Wert -> null statt Absturz
        assertThat(speicher.entschluesseln(abgelegt.dropLast(4) + "AAAA")).isNull()
    }

    @Test
    fun pbkdf2AufDemGeraetInVertretbarerZeit() {
        val start = System.nanoTime()
        val s = BackupVerschluesselung.ableiten("passwort123".toCharArray())
        val dauerMs = (System.nanoTime() - start) / 1_000_000
        assertThat(s.schluessel).hasLength(32)
        assertThat(dauerMs).isLessThan(10_000)
        println("PBKDF2 ${BackupVerschluesselung.ITERATIONEN} Iterationen: $dauerMs ms")
    }
}
