package de.dsadm.zeitkonto.export

import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.export.Arbeitsort
import de.dsadm.zeitkonto.domain.export.HomeofficeTag
import de.dsadm.zeitkonto.domain.export.Monatsabschluss
import de.dsadm.zeitkonto.domain.export.SteuerUebersicht
import de.dsadm.zeitkonto.domain.export.TagesAuswertung
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Zeitraum
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/**
 * Inhalt aller Exporte aus den fertigen Auswertungen: CSV-Tabellen und PDF-[Bericht]e. Rein (ohne
 * Datenbank und Android-Zeichnen); Texte kommen über [Texte]. Die Vorschau auf der Export-Seite
 * und die Datei entstehen aus derselben Auswertung.
 */
class Berichte(private val texte: Texte) {
    private fun t(id: Int, vararg args: Any) = texte.text(id, *args)
    private fun wochentag(d: LocalDate) = Formatierung.wochentag(d.dayOfWeek)
    private fun uhr(zeitpunkt: LocalTime?) = zeitpunkt?.let(Formatierung::uhrzeit).orEmpty()
    private fun mitVorzeichen(d: Duration) = Formatierung.dauer(d, vorzeichen = true)
    private fun mitVorzeichenCsv(d: Duration) = Formatierung.dauerCsv(d, vorzeichen = true)
    private fun spalten(vararg ids: Int) = ids.map { t(it) }

    private fun untertitel(stand: LocalDate?, erstellt: LocalDate) =
        listOfNotNull(stand?.let { t(R.string.ber_stand, Formatierung.datum(it)) }, t(R.string.exp_pdf_erstellt, Formatierung.datum(erstellt)))
            .joinToString(" · ")

    /** Abwesenheiten eines Tages, jede Art einmal, z. B. „Krank + Urlaub“. */
    private fun abwesenheitsText(typen: List<AbwesenheitsTyp>): String = typen.distinct().joinToString(" + ") { t(it.bezeichnung) }

    // --- Homeoffice ---

    fun homeofficeCsv(jahr: Int, tage: List<HomeofficeTag>): List<List<String>> = buildList {
        add(spalten(R.string.exp_spalte_datum, R.string.exp_spalte_wochentag, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_stunden, R.string.exp_spalte_hinweis))
        tage.forEach { h ->
            add(listOf(Formatierung.datum(h.datum), wochentag(h.datum), Formatierung.dauerCsv(h.arbeitszeit), Csv.stunden(h.arbeitszeit),
                abwesenheitsText(h.abwesenheiten)))
        }
        val summe = homeofficeSumme(tage)
        add(listOf(t(R.string.exp_summe), "", Formatierung.dauerCsv(summe), Csv.stunden(summe), ""))
        add(emptyList())
        add(listOf(t(R.string.exp_summe_homeoffice, jahr), tage.size.toString()))
    }

    fun homeoffice(jahr: Int, tage: List<HomeofficeTag>, erstellt: LocalDate) = Bericht(
        titel = t(R.string.exp_pdf_titel, jahr),
        untertitel = t(R.string.exp_pdf_erstellt, Formatierung.datum(erstellt)),
        fusszeile = t(R.string.ueber_hinweis_privat),
        bausteine = buildList {
            add(Baustein.Tabelle(spalten(R.string.exp_spalte_datum, R.string.exp_spalte_wochentag, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_hinweis),
                listOf(0f, 110f, 190f, 290f)))
            tage.forEach { h ->
                add(Baustein.Zeile(listOf(Formatierung.datum(h.datum), wochentag(h.datum), Formatierung.dauer(h.arbeitszeit),
                    abwesenheitsText(h.abwesenheiten))))
            }
            add(Baustein.Linie)
            add(Baustein.Zeile(listOf(t(R.string.exp_summe), "", Formatierung.dauer(homeofficeSumme(tage)), ""), hervorheben = true))
            add(Baustein.Abstand(8f))
            add(Baustein.Kennzahl(t(R.string.exp_summe_homeoffice, jahr), tage.size.toString(), hervorheben = true))
        },
    )

    private fun homeofficeSumme(tage: List<HomeofficeTag>): Duration = tage.fold(Duration.ZERO) { s, h -> s + h.arbeitszeit }

    // --- Arbeitszeiten und Abwesenheiten ---

    /** Je gewertetem Tag eine Zeile, darunter die Summe des [zeitraum]s. */
    fun arbeitszeitenCsv(tage: List<TagesAuswertung>, zeitraum: Zeitraum): List<List<String>> = buildList {
        add(spalten(R.string.exp_spalte_datum, R.string.exp_spalte_wochentag, R.string.exp_spalte_soll, R.string.exp_spalte_ist,
            R.string.exp_spalte_saldo, R.string.exp_spalte_beginn, R.string.exp_spalte_ende, R.string.exp_spalte_pause,
            R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_abwesenheit, R.string.exp_spalte_umfang,
            R.string.exp_spalte_feiertag, R.string.exp_spalte_homeoffice, R.string.exp_spalte_notiz))
        if (tage.isEmpty()) return@buildList
        tage.forEach { a ->
            add(listOf(
                Formatierung.datum(a.datum), wochentag(a.datum), Formatierung.dauerCsv(a.soll), Formatierung.dauerCsv(a.ist),
                mitVorzeichenCsv(a.saldo), uhr(a.beginn), uhr(a.ende),
                if (a.pause > Duration.ZERO) Formatierung.dauerCsv(a.pause) else "",
                if (a.arbeitszeit > Duration.ZERO) Formatierung.dauerCsv(a.arbeitszeit) else "",
                // Zwei halbe Abwesenheiten (z. B. halb krank, halb Urlaub): beide nennen; gleiche Art = ganzer Tag
                abwesenheitsText(a.abwesenheiten),
                when {
                    a.zweiteAbwesenheit == a.abwesenheit && a.zweiteAbwesenheit != null -> t(R.string.umfang_ganz)
                    a.zweiteAbwesenheit != null -> t(R.string.umfang_halb) + " + " + t(R.string.umfang_halb)
                    a.abwesenheitUmfang == Umfang.HALB -> t(R.string.umfang_halb)
                    a.abwesenheitUmfang == Umfang.GANZ -> t(R.string.umfang_ganz)
                    else -> ""
                },
                a.feiertag?.let { t(it.bezeichnung) }.orEmpty(),
                if (a.homeoffice) t(R.string.exp_ja) else "",
                a.notizen.joinToString(" | "),
            ))
        }
        add(listOf(t(R.string.exp_summe), "", Formatierung.dauerCsv(zeitraum.soll), Formatierung.dauerCsv(zeitraum.ist), mitVorzeichenCsv(zeitraum.saldo)))
    }

    // --- Steuerübersicht (Büro-/Fahrtage, Homeoffice, Dienstreisen) ---

    private fun ortName(o: Arbeitsort) = t(
        when (o) {
            Arbeitsort.BUERO -> R.string.ber_ort_buero
            Arbeitsort.HOMEOFFICE -> R.string.ber_ort_homeoffice
            Arbeitsort.DIENSTREISE -> R.string.ber_ort_dienstreise
            Arbeitsort.SCHULUNG -> R.string.ber_ort_schulung
        },
    )

    private fun steuerSummen(s: SteuerUebersicht): List<Pair<String, Int>> = buildList {
        add(t(R.string.ber_fahrtage) to s.anzahl(Arbeitsort.BUERO))
        add(t(R.string.ber_homeofficetage) to s.anzahl(Arbeitsort.HOMEOFFICE))
        add(t(R.string.ber_dienstreisetage) to s.anzahl(Arbeitsort.DIENSTREISE))
        s.anzahl(Arbeitsort.SCHULUNG).takeIf { it > 0 }?.let { add(t(R.string.ber_schulungstage) to it) }
    }

    fun steuerCsv(s: SteuerUebersicht): List<List<String>> = buildList {
        add(spalten(R.string.exp_spalte_datum, R.string.exp_spalte_wochentag, R.string.ber_spalte_art, R.string.exp_spalte_beginn,
            R.string.exp_spalte_ende, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_stunden, R.string.exp_spalte_notiz))
        s.tage.forEach { tag ->
            add(listOf(Formatierung.datum(tag.datum), wochentag(tag.datum), ortName(tag.ort), uhr(tag.beginn), uhr(tag.ende),
                Formatierung.dauerCsv(tag.arbeitszeit), Csv.stunden(tag.arbeitszeit), tag.notizen.joinToString(" | ")))
        }
        add(emptyList())
        steuerSummen(s).forEach { (name, n) -> add(listOf(name, n.toString())) }
    }

    fun steuer(s: SteuerUebersicht, erstellt: LocalDate) = Bericht(
        titel = t(R.string.ber_steuer_pdf_titel, s.jahr),
        untertitel = untertitel(s.stand, erstellt),
        fusszeile = t(R.string.ueber_hinweis_privat),
        bausteine = buildList {
            add(Baustein.Abschnitt(t(R.string.ber_abschnitt_orte)))
            steuerSummen(s).forEach { (name, n) -> add(Baustein.Kennzahl(name, n.toString(), hervorheben = true)) }
            add(Baustein.Abstand(4f))
            add(Baustein.Hinweis(t(R.string.ber_steuer_regeln)))

            val reisen = s.tage.filter { it.ort == Arbeitsort.DIENSTREISE }
            if (reisen.isNotEmpty()) {
                add(Baustein.Abschnitt(t(R.string.ber_abschnitt_dienstreisen)))
                add(Baustein.Hinweis(t(R.string.ber_steuer_dienstreise_hinweis)))
                add(Baustein.Tabelle(spalten(R.string.exp_spalte_datum, R.string.ber_spalte_tag, R.string.exp_spalte_beginn, R.string.exp_spalte_ende,
                    R.string.ber_spalte_dauer, R.string.exp_spalte_notiz), listOf(0f, 62f, 100f, 145f, 190f, 240f)))
                reisen.forEach {
                    add(Baustein.Zeile(listOf(Formatierung.datum(it.datum), wochentag(it.datum), uhr(it.beginn), uhr(it.ende),
                        Formatierung.dauer(it.arbeitszeit), it.notizen.joinToString(" | "))))
                }
            }

            add(Baustein.Abschnitt(t(R.string.ber_abschnitt_tage)))
            add(Baustein.Tabelle(spalten(R.string.exp_spalte_datum, R.string.ber_spalte_tag, R.string.ber_spalte_art, R.string.exp_spalte_beginn,
                R.string.exp_spalte_ende, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_notiz), listOf(0f, 62f, 100f, 210f, 250f, 290f, 345f)))
            s.tage.forEach {
                add(Baustein.Zeile(listOf(Formatierung.datum(it.datum), wochentag(it.datum), ortName(it.ort), uhr(it.beginn), uhr(it.ende),
                    Formatierung.dauer(it.arbeitszeit), it.notizen.joinToString(" | "))))
            }
        },
    )

    // --- Monatsabschluss ---

    private fun hinweis(a: TagesAuswertung): String = buildList {
        val zweiHaelften = a.zweiteAbwesenheit != null
        when {
            // Zwei Hälften gleicher Art: ein ganzer Tag
            zweiHaelften && a.zweiteAbwesenheit == a.abwesenheit -> add(t(a.abwesenheit!!.bezeichnung))
            else -> {
                a.abwesenheit?.let { typ ->
                    val name = t(typ.bezeichnung)
                    add(if (a.abwesenheitUmfang == Umfang.HALB) t(R.string.ber_hinweis_halb, name) else name)
                }
                a.zweiteAbwesenheit?.let { add(t(R.string.ber_hinweis_halb, t(it.bezeichnung))) }
            }
        }
        a.feiertag?.let { add(t(it.bezeichnung)) }
        if (a.homeoffice) add(t(R.string.ber_ort_homeoffice))
        addAll(a.notizen)
    }.joinToString(", ")

    /** „Saldo Ende Monat“ für abgeschlossene Monate, sonst „Saldo am <Stand>“. */
    fun saldoBezeichnung(m: Monatsabschluss): String {
        val stand = m.stand
        return if (stand == null || stand == m.monat.atEndOfMonth()) t(R.string.ber_saldo_ende) else t(R.string.ber_saldo_stand, Formatierung.datum(stand))
    }

    fun monatsabschluss(m: Monatsabschluss, erstellt: LocalDate) = Bericht(
        titel = t(R.string.ber_monat_pdf_titel, Formatierung.monat(m.monat)),
        untertitel = untertitel(m.stand, erstellt),
        fusszeile = t(R.string.ueber_hinweis_privat),
        bausteine = buildList {
            add(Baustein.Abschnitt(t(R.string.ber_abschnitt_saldo)))
            add(Baustein.Kennzahl(t(R.string.ber_saldo_vormonat), mitVorzeichen(m.saldoVormonat)))
            add(Baustein.Kennzahl(t(R.string.ber_soll), Formatierung.dauer(m.soll)))
            add(Baustein.Kennzahl(t(R.string.ber_ist), Formatierung.dauer(m.ist)))
            add(Baustein.Kennzahl(t(R.string.ber_differenz), mitVorzeichen(m.differenz)))
            add(Baustein.Kennzahl(saldoBezeichnung(m), mitVorzeichen(m.saldoEnde), hervorheben = true))

            add(Baustein.Abschnitt(t(R.string.ber_abschnitt_abwesenheiten)))
            if (m.abwesenheiten.isEmpty()) add(Baustein.Kennzahl(t(R.string.ber_keine_abwesenheiten), ""))
            m.abwesenheiten.forEach { (typ, tage) ->
                add(Baustein.Kennzahl(t(typ.bezeichnung), t(if (tage == 1.0) R.string.ber_tag else R.string.ber_tage, Formatierung.tage(tage))))
            }
            add(Baustein.Kennzahl(t(R.string.ber_homeofficetage), m.homeofficeTage.toString()))

            add(Baustein.Abschnitt(t(R.string.ber_abschnitt_tagesliste)))
            if (m.tage.isEmpty()) {
                add(Baustein.Hinweis(t(R.string.ber_keine_tage)))
            } else {
                add(Baustein.Tabelle(spalten(R.string.exp_spalte_datum, R.string.ber_spalte_tag, R.string.exp_spalte_beginn, R.string.exp_spalte_ende,
                    R.string.exp_spalte_pause, R.string.exp_spalte_arbeitszeit, R.string.exp_spalte_soll, R.string.exp_spalte_ist,
                    R.string.exp_spalte_saldo, R.string.exp_spalte_hinweis), listOf(0f, 58f, 88f, 122f, 156f, 192f, 240f, 276f, 312f, 352f)))
                m.tage.forEach { a ->
                    add(Baustein.Zeile(listOf(
                        Formatierung.datum(a.datum), wochentag(a.datum), uhr(a.beginn), uhr(a.ende),
                        if (a.pause > Duration.ZERO) Formatierung.dauer(a.pause) else "",
                        if (a.arbeitszeit > Duration.ZERO) Formatierung.dauer(a.arbeitszeit) else "",
                        Formatierung.dauer(a.soll), Formatierung.dauer(a.ist), mitVorzeichen(a.saldo), hinweis(a),
                    )))
                }
                add(Baustein.Linie)
                add(Baustein.Zeile(
                    listOf(t(R.string.exp_summe), "", "", "", "", "", Formatierung.dauer(m.soll), Formatierung.dauer(m.ist), mitVorzeichen(m.differenz), ""),
                    hervorheben = true,
                ))
            }
            add(Baustein.Unterschriften(listOf(t(R.string.ber_unterschrift_mitarbeiter), t(R.string.ber_unterschrift_vorgesetzt))))
        },
    )
}
