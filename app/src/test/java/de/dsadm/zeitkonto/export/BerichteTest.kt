package de.dsadm.zeitkonto.export

import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.export.Arbeitsort
import de.dsadm.zeitkonto.domain.export.HomeofficeTag
import de.dsadm.zeitkonto.domain.export.Monatsabschluss
import de.dsadm.zeitkonto.domain.export.SteuerTag
import de.dsadm.zeitkonto.domain.export.SteuerUebersicht
import de.dsadm.zeitkonto.domain.export.TagesAuswertung
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Zeitraum
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Reine JVM-Tests des Export-Inhalts: Texte als Ressourcen-Id, ohne Robolectric. */
class BerichteTest {
    private val berichte = Berichte { id, args -> if (args.isEmpty()) "#$id" else "#$id${args.toList()}" }
    private fun t(id: Int) = "#$id"
    private val erstellt = LocalDate.of(2026, 11, 30)

    private fun tag(d: Int, abw: AbwesenheitsTyp? = null) = TagesAuswertung(
        LocalDate.of(2026, 11, d), Duration.ofHours(8), Duration.ofHours(8), Duration.ZERO, LocalTime.of(8, 0), LocalTime.of(16, 30),
        Duration.ofMinutes(30), Duration.ofHours(8), abw, null, null, false, emptyList(),
    )

    @Test
    fun `Monatsabschluss - Saldo hervorgehoben, Summenzeile, Unterschriften am Ende`() {
        val m = Monatsabschluss(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 30), Duration.ofHours(2), Duration.ofHours(16),
            Duration.ofHours(17), mapOf(AbwesenheitsTyp.URLAUB to 1.0), 0, listOf(tag(2), tag(3, AbwesenheitsTyp.URLAUB)))
        val b = berichte.monatsabschluss(m, erstellt).bausteine
        assertThat(b).contains(Baustein.Kennzahl(t(R.string.ber_saldo_ende), "+3:00", hervorheben = true))
        val zeilen = b.filterIsInstance<Baustein.Zeile>()
        assertThat(zeilen).hasSize(3) // 2 Tage + Summe
        assertThat(zeilen.last()).isEqualTo(
            Baustein.Zeile(listOf(t(R.string.exp_summe), "", "", "", "", "", "16:00", "17:00", "+1:00", ""), hervorheben = true),
        )
        assertThat(b.last()).isInstanceOf(Baustein.Unterschriften::class.java)
    }

    @Test
    fun `Negativer Saldo - CSV mit Bindestrich fuer Tabellenprogramme, PDF mit Minuszeichen`() {
        val minus = tag(2).copy(ist = Duration.ofMinutes(390), saldo = Duration.ofMinutes(-90))
        val csv = berichte.arbeitszeitenCsv(listOf(minus), Zeitraum(emptyList()))[1]
        assertThat(csv[4]).isEqualTo("-1:30")
        val m = Monatsabschluss(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 30), Duration.ZERO, Duration.ofHours(8),
            Duration.ofMinutes(390), emptyMap(), 0, listOf(minus))
        val pdf = berichte.monatsabschluss(m, erstellt).bausteine.filterIsInstance<Baustein.Zeile>().first()
        assertThat(pdf.werte[8]).isEqualTo("−1:30")
    }

    @Test
    fun `Monatsabschluss ohne Tage zeigt Hinweis statt Tabelle`() {
        val leer = Monatsabschluss(YearMonth.of(2027, 1), null, Duration.ZERO, Duration.ZERO, Duration.ZERO, emptyMap(), 0, emptyList())
        val b = berichte.monatsabschluss(leer, erstellt).bausteine
        assertThat(b.filterIsInstance<Baustein.Tabelle>()).isEmpty()
        assertThat(b).contains(Baustein.Hinweis(t(R.string.ber_keine_tage)))
        assertThat(b).contains(Baustein.Kennzahl(t(R.string.ber_keine_abwesenheiten), ""))
    }

    @Test
    fun `Halb krank und halb Urlaub - Export und Monatsabschluss nennen beide Haelften`() {
        val halb = tag(2, AbwesenheitsTyp.KRANK).copy(abwesenheitUmfang = Umfang.HALB, zweiteAbwesenheit = AbwesenheitsTyp.URLAUB)
        val zeile = berichte.arbeitszeitenCsv(listOf(halb), Zeitraum(emptyList()))[1]
        assertThat(zeile[9]).isEqualTo("${t(R.string.abw_krank)} + ${t(R.string.abw_urlaub)}")
        assertThat(zeile[10]).isEqualTo("${t(R.string.umfang_halb)} + ${t(R.string.umfang_halb)}")

        val m = Monatsabschluss(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 30), Duration.ZERO, Duration.ofHours(8),
            Duration.ofHours(8), mapOf(AbwesenheitsTyp.KRANK to 0.5, AbwesenheitsTyp.URLAUB to 0.5), 0, listOf(halb))
        val tageszeile = berichte.monatsabschluss(m, erstellt).bausteine.filterIsInstance<Baustein.Zeile>().first()
        assertThat(tageszeile.werte.last()).isEqualTo(
            "#${R.string.ber_hinweis_halb}[${t(R.string.abw_krank)}], #${R.string.ber_hinweis_halb}[${t(R.string.abw_urlaub)}]",
        )
    }

    @Test
    fun `Homeoffice-Nachweis nennt beide Haelften`() {
        val tage = listOf(HomeofficeTag(LocalDate.of(2026, 3, 2), Duration.ofHours(4), AbwesenheitsTyp.URLAUB, AbwesenheitsTyp.SCHULUNG))
        val erwartet = "${t(R.string.abw_urlaub)} + ${t(R.string.abw_schulung)}"
        assertThat(berichte.homeofficeCsv(2026, tage)[1].last()).isEqualTo(erwartet)
        val zeile = berichte.homeoffice(2026, tage, erstellt).bausteine.filterIsInstance<Baustein.Zeile>().first()
        assertThat(zeile.werte.last()).isEqualTo(erwartet)
    }

    @Test
    fun `Zwei halbe Abwesenheiten gleicher Art werden einmal als ganzer Tag genannt`() {
        val zwei = tag(2, AbwesenheitsTyp.DIENSTREISE).copy(abwesenheitUmfang = Umfang.HALB, zweiteAbwesenheit = AbwesenheitsTyp.DIENSTREISE)
        val zeile = berichte.arbeitszeitenCsv(listOf(zwei), Zeitraum(emptyList()))[1]
        assertThat(zeile[9]).isEqualTo(t(R.string.abw_dienstreise))
        assertThat(zeile[10]).isEqualTo(t(R.string.umfang_ganz))
    }

    @Test
    fun `Langer Hinweis wird umgebrochen statt abgeschnitten`() {
        // Ein Zeichen = 1 Einheit Breite
        val zeilen = PdfBericht.umbrechen("Kind krank (½), Sonderurlaub (½), Homeoffice, Arzt", 20f) { it.length.toFloat() }
        assertThat(zeilen).containsExactly("Kind krank (½),", "Sonderurlaub (½),", "Homeoffice, Arzt").inOrder()
        assertThat(PdfBericht.umbrechen("kurz", 20f) { it.length.toFloat() }).containsExactly("kurz")
        assertThat(PdfBericht.umbrechen("", 20f) { it.length.toFloat() }).containsExactly("")
        // Ein einzelnes zu langes Wort wird hart getrennt
        assertThat(PdfBericht.umbrechen("Donaudampfschifffahrt", 10f) { it.length.toFloat() })
            .containsExactly("Donaudampf", "schifffahr", "t").inOrder()
    }

    @Test
    fun `Saldo-Bezeichnung - Monatsende oder Stand`() {
        fun m(stand: LocalDate?) = Monatsabschluss(YearMonth.of(2026, 11), stand, Duration.ZERO, Duration.ZERO, Duration.ZERO, emptyMap(), 0, emptyList())
        assertThat(berichte.saldoBezeichnung(m(LocalDate.of(2026, 11, 30)))).isEqualTo(t(R.string.ber_saldo_ende))
        assertThat(berichte.saldoBezeichnung(m(null))).isEqualTo(t(R.string.ber_saldo_ende))
        assertThat(berichte.saldoBezeichnung(m(LocalDate.of(2026, 11, 20)))).isEqualTo("#${R.string.ber_saldo_stand}[20.11.2026]")
    }

    @Test
    fun `Steuer - Summen, Schulung nur wenn vorhanden, Dienstreisen eigener Abschnitt`() {
        val tage = listOf(
            SteuerTag(LocalDate.of(2026, 3, 2), Arbeitsort.BUERO, Duration.ofHours(8), LocalTime.of(8, 0), LocalTime.of(16, 30), emptyList()),
            SteuerTag(LocalDate.of(2026, 3, 3), Arbeitsort.DIENSTREISE, Duration.ofHours(8), null, null, emptyList()),
        )
        val s = SteuerUebersicht(2026, LocalDate.of(2026, 3, 10), tage)
        val csv = berichte.steuerCsv(s)
        assertThat(csv).hasSize(1 + 2 + 1 + 3) // Kopf, Tage, Leerzeile, drei Summen (keine Schulung)
        assertThat(csv.last()).isEqualTo(listOf(t(R.string.ber_dienstreisetage), "1"))
        val b = berichte.steuer(s, erstellt).bausteine
        assertThat(b).contains(Baustein.Abschnitt(t(R.string.ber_abschnitt_dienstreisen)))
        assertThat(b.filterIsInstance<Baustein.Tabelle>()).hasSize(2)
        assertThat(b.filterIsInstance<Baustein.Zeile>()).hasSize(1 + 2) // Dienstreise + alle Tage
    }

    @Test
    fun `Homeoffice - eine Zeile je Tag und Summe`() {
        val tage = listOf(HomeofficeTag(LocalDate.of(2026, 3, 2), Duration.ofHours(8), null), HomeofficeTag(LocalDate.of(2026, 3, 3), Duration.ofHours(4), AbwesenheitsTyp.URLAUB))
        val b = berichte.homeoffice(2026, tage, erstellt)
        assertThat(b.titel).isEqualTo("#${R.string.exp_pdf_titel}[2026]")
        assertThat(b.bausteine.filterIsInstance<Baustein.Zeile>().filterNot { it.hervorheben }.map { it.werte }).containsExactly(
            listOf("02.03.2026", "Mo.", "8:00", ""),
            listOf("03.03.2026", "Di.", "4:00", t(R.string.abw_urlaub)),
        ).inOrder()
        // Summe der Arbeitszeit fett unter der Spalte „Arbeitszeit“, die Anzahl abgesetzt darunter
        val summe = b.bausteine.filterIsInstance<Baustein.Zeile>().single { it.hervorheben }
        assertThat(summe.werte).isEqualTo(listOf(t(R.string.exp_summe), "", "12:00", ""))
        assertThat(b.bausteine.last()).isEqualTo(Baustein.Kennzahl("#${R.string.exp_summe_homeoffice}[2026]", "2", hervorheben = true))
        assertThat(b.bausteine[b.bausteine.size - 2]).isInstanceOf(Baustein.Abstand::class.java)
        val csv = berichte.homeofficeCsv(2026, tage)
        assertThat(csv[csv.size - 3]).isEqualTo(listOf(t(R.string.exp_summe), "", "12:00", Csv.stunden(Duration.ofHours(12)), ""))
        assertThat(csv.last()).isEqualTo(listOf("#${R.string.exp_summe_homeoffice}[2026]", "2"))
    }
}
