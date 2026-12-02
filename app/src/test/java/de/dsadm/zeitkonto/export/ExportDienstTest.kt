package de.dsadm.zeitkonto.export

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportDienstTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun dienst() = ExportDienst(context, konto, zeit)

    private fun testdaten() {
        modellAb(LocalDate.of(2026, 11, 2))
        blockierend {
            buchungen.speichern(Zeitbuchung("a", um(23, 8), um(23, 17), BERLIN, BuchungsTyp.ARBEIT).copy(notiz = "Kunde; A"))
            buchungen.speichern(Zeitbuchung("p", um(23, 12), um(23, 12, 30), BERLIN, BuchungsTyp.PAUSE))
            konfig.setzeHomeoffice(LocalDate.of(2026, 11, 23), true)
            konfig.setzeHomeoffice(LocalDate.of(2026, 11, 24), true)
            abwesenheiten.eintragen(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 24), AbwesenheitsTyp.KRANK)
        }
        zeit.aktuell = um(25, 20)
    }

    private fun zeilen(bytes: ByteArray): List<String> {
        val text = bytes.toString(Charsets.UTF_8)
        assertThat(text).startsWith("﻿")
        return text.removePrefix("﻿").split("\r\n").filter { it.isNotEmpty() }
    }

    @Test
    fun `Homeoffice-CSV`() {
        testdaten()
        val z = zeilen(runBlocking { dienst().homeofficeCsv(2026) })
        assertThat(z.first()).isEqualTo("Datum;Wochentag;Arbeitszeit;Stunden (dezimal);Hinweis")
        assertThat(z[1]).isEqualTo("23.11.2026;Mo.;8:30;8,50;")
        // 24.11.: Homeoffice angetippt, dann krank, nichts gestempelt → kein Homeoffice-Tag
        assertThat(z.none { it.startsWith("24.11.2026") }).isTrue()
        assertThat(z[2]).isEqualTo("Summe;;8:30;8,50;")
        assertThat(z.last()).isEqualTo("Homeoffice-Tage 2026;1")
    }

    @Test
    fun `Arbeitszeit-CSV pro Monat mit Summe und maskierter Notiz`() {
        testdaten()
        val z = zeilen(runBlocking { dienst().arbeitszeitenMonatCsv(YearMonth.of(2026, 11)) })
        assertThat(z.first()).startsWith("Datum;Wochentag;Soll;Ist;Saldo;Beginn;Ende;Pause")
        // Stichtag 02.11., bis heute 25.11. -> 24 Tage + Kopf + Summe
        assertThat(z).hasSize(26)
        val mo = z.single { it.startsWith("23.11.2026") }
        assertThat(mo).isEqualTo("23.11.2026;Mo.;8:00;8:30;+0:30;08:00;17:00;0:30;8:30;;;;ja;\"Kunde; A\"")
        assertThat(z.single { it.startsWith("24.11.2026") }).contains(";Krank;Ganzer Tag;")
        assertThat(z.last()).startsWith("Summe;;")
    }

    @Test
    fun `Steuer-CSV mit Ort je Tag und Summen`() {
        testdaten()
        blockierend {
            buchungen.speichern(Zeitbuchung("b", um(20, 7, 30), um(20, 15, 30), BERLIN, BuchungsTyp.ARBEIT))
            abwesenheiten.eintragen(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 25), AbwesenheitsTyp.DIENSTREISE)
        }
        val z = zeilen(runBlocking { dienst().let { it.steuerCsv(it.steuerUebersicht(2026)) } })
        assertThat(z.first()).isEqualTo("Datum;Wochentag;Art;Beginn;Ende;Arbeitszeit;Stunden (dezimal);Notiz")
        assertThat(z[1]).isEqualTo("20.11.2026;Fr.;Büro;07:30;15:30;7:30;7,50;")
        assertThat(z[2]).isEqualTo("23.11.2026;Mo.;Homeoffice;08:00;17:00;8:30;8,50;\"Kunde; A\"")
        assertThat(z[3]).isEqualTo("25.11.2026;Mi.;Dienstreise;;;8:00;8,00;")
        assertThat(z.takeLast(3)).containsExactly("Fahrtage (Büro);1", "Homeoffice-Tage;1", "Dienstreisetage;1").inOrder()
    }

    @Test
    fun `Arbeitszeit-CSV vor dem Stichtag enthaelt nur den Kopf`() {
        testdaten()
        val z = zeilen(runBlocking { dienst().arbeitszeitenJahrCsv(2025) })
        assertThat(z).hasSize(1)
    }

    /**
     * Robolectric bildet android.graphics.pdf.PdfDocument nicht nativ ab („document is closed!“ schon
     * bei startPage). Dann wird der Test übersprungen; auf einem Gerät/Emulator läuft er vollständig.
     */
    @Test
    fun `Homeoffice-PDF wird erzeugt`() {
        testdaten()
        val pdf = try {
            runBlocking { dienst().homeofficePdf(2026) }
        } catch (e: IllegalStateException) {
            assumeTrue("PdfDocument in Robolectric nicht verfügbar", e.message != "document is closed!")
            throw e
        }
        assertThat(pdf.copyOfRange(0, 4).toString(Charsets.US_ASCII)).isEqualTo("%PDF")
    }
}
