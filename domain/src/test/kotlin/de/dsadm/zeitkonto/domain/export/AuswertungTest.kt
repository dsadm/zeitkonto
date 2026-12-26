package de.dsadm.zeitkonto.domain.export

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.BERLIN
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.YearMonth

class AuswertungTest {
    private val modell = TestDaten.modell(d("2026-01-01"))
    private val einst = TestDaten.einstellungen(d("2026-01-01"))

    private fun abend(tag: String): Instant = d(tag).atTime(23, 59).atZone(BERLIN).toInstant()

    @Test
    fun `Homeoffice-Tage eines Jahres mit Arbeitszeit`() {
        val buchungen = listOf(
            buchung(d("2026-03-02"), "08:00", "16:30"),
            buchung(d("2026-03-02"), "12:00", "12:30", BuchungsTyp.PAUSE),
            buchung(d("2026-03-05"), "08:00", "12:00"),
        )
        val infos = listOf(
            Tagesinfo("1", d("2026-03-02"), true),
            Tagesinfo("2", d("2026-03-03"), true),
            Tagesinfo("3", d("2026-03-04"), false),
            Tagesinfo("4", d("2025-12-31"), true),
            Tagesinfo("5", d("2026-03-05"), true),
            Tagesinfo("6", d("2026-03-06"), true),
        )
        val abwesenheiten = listOf(
            abwesenheit(d("2026-03-03"), AbwesenheitsTyp.KRANK),
            abwesenheit(d("2026-03-05"), AbwesenheitsTyp.URLAUB, Umfang.HALB),
            abwesenheit(d("2026-03-06"), AbwesenheitsTyp.SCHULUNG),
        )
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen, abwesenheiten, infos))
        val tage = Auswertung.homeofficeTage(konto, 2026, abend("2026-12-31"), BERLIN)
        // Wie in der Steuerübersicht: nur Tage mit Arbeit (oder Schulung) – der Kranktag am 03.03. zählt nicht
        assertEquals(listOf(d("2026-03-02"), d("2026-03-05"), d("2026-03-06")), tage.map { it.datum })
        assertEquals(h(8), tage[0].arbeitszeit)
        assertEquals(AbwesenheitsTyp.URLAUB, tage[1].abwesenheit)
        assertEquals(AbwesenheitsTyp.SCHULUNG, tage[2].abwesenheit)
        val steuer = Auswertung.steuer(konto, 2026, abend("2026-12-31"), BERLIN)
        assertEquals(steuer.tage.count { it.ort == Arbeitsort.HOMEOFFICE }, tage.size)
    }

    @Test
    fun `Tagesauswertung mit Beginn, Ende, Pausen, Feiertag und Notizen`() {
        val vormittag = buchung(d("2026-06-03"), "07:00", "11:00").copy(notiz = "Kunde A")
        val nachmittag = buchung(d("2026-06-03"), "11:45", "16:00")
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), listOf(vormittag, nachmittag)))
        val zeilen = Auswertung.tage(konto, konto.zeitraum(d("2026-06-03"), d("2026-06-04"), abend("2026-06-04"), BERLIN))
        val mi = zeilen[0]
        assertEquals(LocalTime.of(7, 0), mi.beginn)
        assertEquals(LocalTime.of(16, 0), mi.ende)
        assertEquals(Duration.ofMinutes(45), mi.pause)
        assertEquals(h(8, 15), mi.arbeitszeit)
        assertEquals(Duration.ofMinutes(15), mi.saldo)
        assertEquals(listOf("Kunde A"), mi.notizen)
        val fronleichnam = zeilen[1]
        assertEquals(FeiertagArt.FRONLEICHNAM, fronleichnam.feiertag)
        assertNull(fronleichnam.beginn)
        assertEquals(Duration.ZERO, fronleichnam.soll)
    }

    private fun acht(tag: String) = listOf(
        buchung(d(tag), "08:00", "16:30"),
        buchung(d(tag), "12:00", "12:30", BuchungsTyp.PAUSE),
    )

    @Test
    fun `Steuer ordnet jedem Arbeitstag einen Ort zu`() {
        val buchungen = acht("2026-03-02") + acht("2026-03-03") + acht("2026-03-04") + acht("2026-03-09")
        val infos = listOf(
            Tagesinfo("1", d("2026-03-03"), true), // Homeoffice mit Arbeit
            Tagesinfo("2", d("2026-03-05"), true), // Homeoffice, aber krank → kein Tag
            Tagesinfo("3", d("2026-03-10"), true), // Online-Schulung zu Hause
        )
        val abw = listOf(
            abwesenheit(d("2026-03-04"), AbwesenheitsTyp.DIENSTREISE), // Dienstreise schlägt Stempel
            abwesenheit(d("2026-03-05"), AbwesenheitsTyp.KRANK),
            abwesenheit(d("2026-03-06"), AbwesenheitsTyp.SCHULUNG),
            abwesenheit(d("2026-03-10"), AbwesenheitsTyp.SCHULUNG),
            abwesenheit(d("2026-03-11"), AbwesenheitsTyp.DIENSTREISE), // nach „heute“
        )
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen, abw, infos))
        val s = Auswertung.steuer(konto, 2026, abend("2026-03-10"), BERLIN)
        assertEquals(d("2026-03-10"), s.stand)
        assertEquals(
            listOf(
                d("2026-03-02") to Arbeitsort.BUERO,
                d("2026-03-03") to Arbeitsort.HOMEOFFICE,
                d("2026-03-04") to Arbeitsort.DIENSTREISE,
                d("2026-03-06") to Arbeitsort.SCHULUNG,
                d("2026-03-09") to Arbeitsort.BUERO,
                d("2026-03-10") to Arbeitsort.HOMEOFFICE,
            ),
            s.tage.map { it.datum to it.ort },
        )
        assertEquals(2, s.anzahl(Arbeitsort.BUERO))
        assertEquals(LocalTime.of(8, 0), s.tage[0].beginn)
        assertEquals(h(8), s.tage[0].arbeitszeit)
        assertEquals(h(8), s.tage[3].arbeitszeit) // Schulung ohne Stempel: Gutschrift = Tagessoll
    }

    @Test
    fun `Steuer fuer ein Jahr in der Zukunft ist leer`() {
        val s = Auswertung.steuer(Zeitkonto(KontoDaten(einst, listOf(modell))), 2027, abend("2026-11-29"), BERLIN)
        assertNull(s.stand)
        assertEquals(0, s.tage.size)
    }

    @Test
    fun `Monatsabschluss mit Vortrag, Abwesenheiten und Stand heute`() {
        val e = TestDaten.einstellungen(d("2026-10-01")).copy(startsaldo = h(5))
        val buchungen = acht("2026-10-30") + acht("2026-11-02") + listOf(buchung(d("2026-11-03"), "08:00", "18:30"))
        val abw = listOf(
            abwesenheit(d("2026-11-04"), AbwesenheitsTyp.URLAUB),
            abwesenheit(d("2026-11-05"), AbwesenheitsTyp.GLEITTAG, Umfang.HALB),
            abwesenheit(d("2026-11-07"), AbwesenheitsTyp.URLAUB), // Samstag zählt nicht
        )
        val infos = listOf(Tagesinfo("1", d("2026-11-02"), true), Tagesinfo("2", d("2026-11-04"), true))
        val konto = Zeitkonto(KontoDaten(e, listOf(TestDaten.modell(d("2026-10-01"))), buchungen, abw, infos))
        val m = Auswertung.monatsabschluss(konto, YearMonth.of(2026, 11), abend("2026-11-06"), BERLIN)

        // Oktober: 22 Arbeitstage, nur 30.10. gearbeitet → 5 h − 21 × 8 h
        assertEquals(h(5).minusHours(21 * 8), m.saldoVormonat)
        assertEquals(d("2026-11-06"), m.stand)
        assertEquals(6, m.tage.size)
        assertEquals(h(40), m.soll) // Mo–Fr 02.–06.11.
        // 02.: 8:00, 03.: 10:30 − 45 min Pause = 9:45, 04.: Urlaub 8:00, 05.: Gleittag 0, 06.: 0
        assertEquals(h(25, 45), m.ist)
        assertEquals(m.saldoVormonat + h(25, 45) - h(40), m.saldoEnde)
        assertEquals(konto.saldo(d("2026-11-06")).saldo, m.saldoEnde)
        assertEquals(mapOf(AbwesenheitsTyp.URLAUB to 1.0, AbwesenheitsTyp.GLEITTAG to 0.5), m.abwesenheiten)
        assertEquals(1, m.homeofficeTage) // 04.11. Homeoffice, aber Urlaub
    }

    @Test
    fun `Monatsabschluss vor dem Stichtag und in der Zukunft`() {
        val e = TestDaten.einstellungen(d("2026-11-15")).copy(startsaldo = h(3))
        val konto = Zeitkonto(KontoDaten(e, listOf(modell)))
        val vorher = Auswertung.monatsabschluss(konto, YearMonth.of(2026, 10), abend("2026-11-29"), BERLIN)
        assertNull(vorher.stand)
        assertEquals(h(3), vorher.saldoEnde)
        val zukunft = Auswertung.monatsabschluss(konto, YearMonth.of(2027, 1), abend("2026-11-29"), BERLIN)
        assertNull(zukunft.stand)
        // Vortrag ist der heutige Stand, künftige Tage ohne Buchung zählen nicht
        assertEquals(konto.saldo(d("2026-11-29")).saldo, zukunft.saldoVormonat)
    }

    @Test
    fun `Homeoffice zaehlt in Export, Steuerübersicht und Monatsabschluss gleich`() {
        val buchungen = listOf(
            buchung(d("2026-03-02"), "08:00", "16:30"), // Homeoffice mit Arbeit
            buchung(d("2026-03-03"), "08:00", "12:00"), // Homeoffice + Dienstreise + 4 h gestempelt
            buchung(d("2026-03-06"), "08:00", "16:30"), // Büro
        )
        val infos = listOf(
            Tagesinfo("1", d("2026-03-02"), true),
            Tagesinfo("2", d("2026-03-03"), true),
            Tagesinfo("3", d("2026-03-04"), true), // Homeoffice + Schulung, nichts gestempelt
            Tagesinfo("4", d("2026-03-05"), true), // Homeoffice + krank
        )
        val abwesenheiten = listOf(
            abwesenheit(d("2026-03-03"), AbwesenheitsTyp.DIENSTREISE),
            abwesenheit(d("2026-03-04"), AbwesenheitsTyp.SCHULUNG),
            abwesenheit(d("2026-03-05"), AbwesenheitsTyp.KRANK),
        )
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen, abwesenheiten, infos))
        val jetzt = abend("2026-03-31")
        val erwartet = listOf(d("2026-03-02"), d("2026-03-04"))

        val export = Auswertung.homeofficeTage(konto, 2026, jetzt, BERLIN)
        val steuer = Auswertung.steuer(konto, 2026, jetzt, BERLIN)
        val monat = Auswertung.monatsabschluss(konto, YearMonth.of(2026, 3), jetzt, BERLIN)

        assertEquals(erwartet, export.map { it.datum })
        assertEquals(erwartet, steuer.tage.filter { it.ort == Arbeitsort.HOMEOFFICE }.map { it.datum })
        assertEquals(erwartet.size, monat.homeofficeTage)
        assertEquals(Arbeitsort.DIENSTREISE, steuer.tage.single { it.datum == d("2026-03-03") }.ort)
        // Schulung ohne Stempel: dieselbe gutgeschriebene Zeit wie in der Steuerübersicht
        assertEquals(steuer.tage.single { it.datum == d("2026-03-04") }.arbeitszeit, export[1].arbeitszeit)
        assertEquals(h(8), export[1].arbeitszeit)
    }

    @Test
    fun `Monatsabschluss waehrend einer Nachtschicht ueber den Monatswechsel`() {
        // Sa 31.10. 22:00 gekommen, jetzt So 01.11. 02:00
        val e = TestDaten.einstellungen(d("2026-10-01"))
        val konto = Zeitkonto(KontoDaten(e, listOf(modell), listOf(buchung(d("2026-10-31"), "22:00", null))))
        val jetzt = d("2026-11-01").atTime(2, 0).atZone(BERLIN).toInstant()
        val m = Auswertung.monatsabschluss(konto, YearMonth.of(2026, 11), jetzt, BERLIN)
        assertEquals(konto.saldo(d("2026-10-30")).saldo + h(4), m.saldoVormonat)
        assertEquals(konto.saldoJetzt(jetzt, BERLIN).saldo, m.saldoEnde)
    }
}
