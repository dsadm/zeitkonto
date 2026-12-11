package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.MonthDay

private const val DELTA = 1e-9

/** Arbeitstag 08:00–16:30 mit 30 min gestempelter Pause = 8:00 netto. */
private fun achtStunden(tag: LocalDate): List<Zeitbuchung> =
    listOf(buchung(tag, "08:00", "16:30"), buchung(tag, "12:00", "12:30", BuchungsTyp.PAUSE))

class SaldoTest {
    private val modell = TestDaten.modell(d("2020-01-01"))

    @Test
    fun `Startsaldo plus Summe Ist minus Soll`() {
        val einst = TestDaten.einstellungen(d("2026-11-02")).copy(startsaldo = h(10))
        val buchungen = listOf(
            buchung(d("2026-11-02"), "08:00", "18:00"), // 10 h brutto -> 9:15 netto -> +1:15
            buchung(d("2026-11-03"), "08:00", "12:00"), // 4 h -> -4:00
        ) + achtStunden(d("2026-11-04"))
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen))
        // 05.11. und 06.11. ohne Buchung: je -8 h
        assertEquals(h(10).plusMinutes(75).minusHours(4), konto.saldo(d("2026-11-04")).saldo)
        assertEquals(h(10).plusMinutes(75).minusHours(4 + 16), konto.saldo(d("2026-11-08")).saldo)
        assertEquals(h(10), konto.saldo(d("2026-11-01")).saldo) // vor dem Stichtag
    }

    @Test
    fun `Saldo laeuft ueber den Jahreswechsel ohne Kappung`() {
        val einst = TestDaten.einstellungen(d("2026-12-28")).copy(startsaldo = h(100))
        val tage = listOf("2026-12-28", "2026-12-29", "2026-12-30", "2027-01-04", "2027-01-05", "2027-01-07", "2027-01-08")
        val buchungen = tage.flatMap { t -> listOf(buchung(d(t), "07:00", "17:45")) } + // je 10:00 netto
            buchung(d("2026-12-31"), "08:00", "12:00") // halber Tag erfüllt
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen))
        // 7 Tage à +2 h; 31.12. 4 h = Soll; 01.01. und 06.01. Feiertag (BW)
        val stand = konto.saldo(d("2027-01-10"))
        assertEquals(h(114), stand.saldo)
        assertEquals(114.0 / 8.0, stand.gleittage, DELTA)
    }

    @Test
    fun `Obergrenze erzeugt nur eine Warnung`() {
        val einst = TestDaten.einstellungen(d("2026-11-02")).copy(startsaldo = h(50), saldoObergrenze = h(40))
        val stand = Zeitkonto(KontoDaten(einst, listOf(modell))).saldo(d("2026-11-02"))
        assertEquals(h(42), stand.saldo) // nicht gekappt
        assertTrue(stand.obergrenzeUeberschritten)
    }

    @Test
    fun `Modellwechsel veraendert den vergangenen Saldo nicht`() {
        val einst = TestDaten.einstellungen(d("2026-06-01"))
        val buchungen = (1..30).map { d("2026-06-01").plusDays(it - 1L) }
            .filter { it.dayOfWeek <= DayOfWeek.FRIDAY && it != d("2026-06-04") }
            .flatMap(::achtStunden)
        val vorher = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen)).saldo(d("2026-06-30")).saldo
        val neuesModell = TestDaten.modell(d("2026-07-01"), 20)
        val nachher = Zeitkonto(KontoDaten(einst, listOf(modell, neuesModell), buchungen)).saldo(d("2026-06-30")).saldo
        assertEquals(Duration.ZERO, vorher)
        assertEquals(vorher, nachher)
        // ab Juli gilt 4 h je Tag
        val juli = Zeitkonto(KontoDaten(einst, listOf(modell, neuesModell), buchungen))
        assertEquals(h(-4), juli.saldo(d("2026-07-01")).saldo)
    }

    @Test
    fun `Wochenuebersicht nach KW`() {
        val einst = TestDaten.einstellungen(d("2026-11-23"))
        val buchungen = achtStunden(d("2026-11-23")) + listOf(buchung(d("2026-11-24"), "08:00", "18:00"))
        val jetzt = d("2026-11-29").atTime(20, 0).atZone(TestDaten.BERLIN).toInstant()
        val wochen = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen)).zeitraum(d("2026-11-23"), d("2026-11-29"), jetzt, TestDaten.BERLIN).wochen()
        assertEquals(1, wochen.size)
        assertEquals(48, wochen[0].kw)
        assertEquals(h(40), wochen[0].soll)
        assertEquals(h(17, 15), wochen[0].ist)
    }

    @Test
    fun `Homeoffice-Kennzeichen pro Tag`() {
        val einst = TestDaten.einstellungen()
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), tagesinfos = listOf(Tagesinfo("t", d("2026-11-25"), true))))
        assertTrue(konto.tag(d("2026-11-25")).homeoffice)
        assertFalse(konto.tag(d("2026-11-26")).homeoffice)
    }
}

class GleittagPlanungTest {
    private val modell = TestDaten.modell(d("2020-01-01"))
    private val einst = TestDaten.einstellungen(d("2026-01-01"))

    @Test
    fun `nur zukuenftige, gewertete Gleittage mit Soll zaehlen`() {
        val abw = listOf(
            abwesenheit(d("2026-11-27"), AbwesenheitsTyp.GLEITTAG), // Vergangenheit
            abwesenheit(d("2026-11-30"), AbwesenheitsTyp.GLEITTAG), // Mo, ganz
            abwesenheit(d("2026-12-01"), AbwesenheitsTyp.GLEITTAG, Umfang.HALB), // Di, halb
            abwesenheit(d("2026-12-02"), AbwesenheitsTyp.GLEITTAG), // Mi, von Urlaub verdrängt
            abwesenheit(d("2026-12-02"), AbwesenheitsTyp.URLAUB),
            abwesenheit(d("2026-12-05"), AbwesenheitsTyp.GLEITTAG), // Sa, kein Soll
            abwesenheit(d("2026-12-24"), AbwesenheitsTyp.GLEITTAG), // halber Sondertag
        )
        val p = Zeitkonto(KontoDaten(einst, listOf(modell), abwesenheiten = abw)).geplanteGleittage(d("2026-11-29"))
        assertEquals(2.0, p.tage, DELTA) // 1 + 0,5 + 0,5
        assertEquals(h(16), p.abzug) // 8 + 4 + 4
    }

    @Test
    fun `ohne geplante Gleittage`() {
        val p = Zeitkonto(KontoDaten(einst, listOf(modell))).geplanteGleittage(d("2026-11-29"))
        assertEquals(0.0, p.tage, DELTA)
        assertEquals(Duration.ZERO, p.abzug)
    }

    @Test
    fun `Abwesenheitstage je Art im Jahr, getrennt nach genommen und geplant`() {
        val abw = listOf(
            abwesenheit(d("2026-03-02"), AbwesenheitsTyp.GLEITTAG), // genommen
            abwesenheit(d("2026-03-03"), AbwesenheitsTyp.GLEITTAG, Umfang.HALB), // genommen, halb
            abwesenheit(d("2026-03-04"), AbwesenheitsTyp.URLAUB), // genommen
            abwesenheit(d("2026-03-05"), AbwesenheitsTyp.GLEITTAG), // von Krank verdrängt
            abwesenheit(d("2026-03-05"), AbwesenheitsTyp.KRANK),
            abwesenheit(d("2026-03-07"), AbwesenheitsTyp.GLEITTAG), // Sa, kein Soll
            abwesenheit(d("2026-11-30"), AbwesenheitsTyp.GLEITTAG), // geplant
            abwesenheit(d("2026-12-24"), AbwesenheitsTyp.URLAUB), // geplant, halber Sondertag
            abwesenheit(d("2027-01-04"), AbwesenheitsTyp.GLEITTAG), // anderes Jahr
        )
        val t = Zeitkonto(KontoDaten(einst, listOf(modell), abwesenheiten = abw)).abwesenheitstage(2026, d("2026-11-29"))
        assertEquals(TageBilanz(1.5, 1.0), t[AbwesenheitsTyp.GLEITTAG])
        assertEquals(TageBilanz(1.0, 0.5), t[AbwesenheitsTyp.URLAUB])
        assertEquals(TageBilanz(1.0, 0.0), t[AbwesenheitsTyp.KRANK])
        assertEquals(setOf(AbwesenheitsTyp.GLEITTAG, AbwesenheitsTyp.URLAUB, AbwesenheitsTyp.KRANK), t.keys)
    }
}

class UrlaubsRechnerTest {
    private val modell = TestDaten.modell(d("2020-01-01"))
    private val basis = TestDaten.einstellungen(d("2026-01-01"))

    private fun urlaubImZeitraum(einst: Einstellungen, von: String, bis: String, umfang: Umfang = Umfang.GANZ): List<Abwesenheit> =
        ZeitraumPlaner.arbeitstage(d(von), d(bis), SollRechner(einst, listOf(modell)))
            .map { abwesenheit(it, AbwesenheitsTyp.URLAUB, umfang) }

    private fun konto(einst: Einstellungen, abw: List<Abwesenheit>, jk: List<Jahreskonfig> = emptyList()) =
        Zeitkonto(KontoDaten(einst, listOf(modell), abwesenheiten = abw, jahreskonfigs = jk))

    @Test
    fun `Anspruch, genommen, geplant und Rest`() {
        val abw = urlaubImZeitraum(basis, "2026-08-03", "2026-08-07") +
            abwesenheit(d("2026-08-10"), AbwesenheitsTyp.URLAUB, Umfang.HALB) +
            urlaubImZeitraum(basis, "2026-12-21", "2026-12-31") // 21.–23., 24. (0,5), 28.–30., 31. (0,5)
        val u = konto(basis, abw).urlaub(2026, d("2026-11-29"))
        assertEquals(30.0, u.anspruch, DELTA)
        assertEquals(5.5, u.genommen, DELTA)
        assertEquals(7.0, u.geplant, DELTA)
        assertEquals(17.5, u.rest, DELTA)
    }

    @Test
    fun `Krank waehrend des Urlaubs verbraucht keinen Urlaub`() {
        val abw = urlaubImZeitraum(basis, "2026-08-03", "2026-08-07") +
            abwesenheit(d("2026-08-05"), AbwesenheitsTyp.KRANK)
        assertEquals(4.0, konto(basis, abw).urlaub(2026, d("2026-12-01")).genommen, DELTA)
    }

    @Test
    fun `Jahreswechsel mit Uebertrag und Verfall`() {
        val abw = urlaubImZeitraum(basis, "2026-08-03", "2026-09-04") + // 25 Tage 2026
            urlaubImZeitraum(basis, "2027-03-17", "2027-03-19") + // 3 Tage vor Verfall (Ostern 2027 ist am 28.03.)
            urlaubImZeitraum(basis, "2027-07-05", "2027-07-09") // 5 Tage nach Verfall
        val k = konto(basis, abw)
        val u2026 = k.urlaub(2026, d("2026-12-31"))
        assertEquals(5.0, u2026.rest, DELTA)

        val u2027 = k.urlaub(2027, d("2027-04-15"))
        assertEquals(5.0, u2027.uebertrag, DELTA)
        assertEquals(2.0, u2027.verfallen, DELTA) // 5 übertragen, 3 bis 31.03. genommen
        assertEquals(3.0, u2027.genommen, DELTA)
        assertEquals(5.0, u2027.geplant, DELTA)
        assertEquals(30.0 + 5 - 2 - 3 - 5, u2027.rest, DELTA)
        assertFalse(u2027.verfallDroht) // Verfall schon vorbei

        // Hinweis 42 Tage vor dem Verfall
        assertTrue(k.urlaub(2027, d("2027-03-01")).verfallDroht)
        assertFalse(k.urlaub(2027, d("2027-02-01")).verfallDroht)

        // Übertrag ins übernächste Jahr: Rest 2027 = 25
        assertEquals(25.0, k.urlaub(2028, d("2028-01-02")).uebertrag, DELTA)
    }

    @Test
    fun `Kein Verfall, wenn Uebertrag rechtzeitig genommen wird`() {
        val abw = urlaubImZeitraum(basis, "2026-08-03", "2026-09-04") +
            urlaubImZeitraum(basis, "2027-01-11", "2027-01-15")
        val u = konto(basis, abw).urlaub(2027, d("2027-02-20"))
        assertEquals(0.0, u.verfallen, DELTA)
        assertFalse(u.verfallDroht)
        assertEquals(30.0, u.rest, DELTA)
    }

    @Test
    fun `Konfigurierbares Verfallsdatum und manueller Uebertrag`() {
        val einst = basis.copy(verfallResturlaub = MonthDay.of(6, 30))
        val jk = listOf(Jahreskonfig(2027, uebertragVorjahr = 4.0))
        val abw = urlaubImZeitraum(einst, "2027-06-28", "2027-06-30")
        val u = konto(einst, abw, jk).urlaub(2027, d("2027-01-10"))
        assertEquals(4.0, u.uebertrag, DELTA)
        assertEquals(1.0, u.verfallen, DELTA)
        assertEquals(d("2027-06-30"), u.verfallsdatum)
    }

    @Test
    fun `Eintritt mitten im Jahr - anteiliger Anspruch`() {
        assertEquals(15.0, UrlaubsRechner.anteilig(30.0, d("2026-07-01")), DELTA) // 6 volle Monate
        assertEquals(13.0, UrlaubsRechner.anteilig(30.0, d("2026-07-15")), DELTA) // 5 Monate = 12,5 -> 13
        assertEquals(15.1667, UrlaubsRechner.anteilig(26.0, d("2026-06-01")), DELTA) // 7 Monate = 15,17 bleibt
        assertEquals(30.0, UrlaubsRechner.anteilig(30.0, d("2026-01-01")), DELTA)
        assertEquals(0.0, UrlaubsRechner.anteilig(30.0, d("2026-12-15")), DELTA)

        val einst = basis.copy(stichtag = d("2026-07-15"), eintrittsdatum = d("2026-07-15"))
        assertEquals(13.0, konto(einst, emptyList()).urlaub(2026, d("2026-08-01")).anspruch, DELTA)
        assertEquals(30.0, konto(einst, emptyList()).urlaub(2027, d("2027-01-02")).anspruch, DELTA)
        // manuell überschreibbar
        val jk = listOf(Jahreskonfig(2026, urlaubsanspruch = 14.0))
        assertEquals(14.0, konto(einst, emptyList(), jk).urlaub(2026, d("2026-08-01")).anspruch, DELTA)
    }

    @Test
    fun `Einstieg mitten im Jahr mit bereits genommenem Urlaub`() {
        val einst = basis.copy(stichtag = d("2026-06-01"))
        val jk = listOf(Jahreskonfig(2026, bereitsGenommen = 10.0))
        // Urlaub vor dem Stichtag wird nicht doppelt gezählt
        val abw = urlaubImZeitraum(einst, "2026-05-18", "2026-05-22") + urlaubImZeitraum(einst, "2026-08-03", "2026-08-07")
        val u = konto(einst, abw, jk).urlaub(2026, d("2026-09-01"))
        assertEquals(15.0, u.genommen, DELTA)
        assertEquals(15.0, u.rest, DELTA)
    }

    @Test
    fun `Urlaubsanspruch bezieht sich auf Arbeitstage des Nutzers`() {
        val dreiTage = TestDaten.modell(d("2020-01-01"), 24, setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY))
        val einst = basis.copy(urlaubsanspruchJahr = 18.0)
        val tage = ZeitraumPlaner.arbeitstage(d("2026-08-03"), d("2026-08-16"), SollRechner(einst, listOf(dreiTage)))
        assertEquals(6, tage.size)
        val k = Zeitkonto(
            KontoDaten(einst, listOf(dreiTage), abwesenheiten = tage.map { abwesenheit(it, AbwesenheitsTyp.URLAUB) }),
        )
        assertEquals(12.0, k.urlaub(2026, d("2026-12-01")).rest, DELTA)
    }
}

class ZeitraumPlanerTest {
    private val soll = SollRechner(TestDaten.einstellungen(), listOf(TestDaten.modell(d("2020-01-01"))))

    @Test
    fun `Wochenenden und Feiertage werden ausgelassen`() {
        // 30.05.–07.06.2026: Fronleichnam 04.06. (BW)
        val tage = ZeitraumPlaner.arbeitstage(d("2026-05-30"), d("2026-06-07"), soll)
        assertEquals(listOf("2026-06-01", "2026-06-02", "2026-06-03", "2026-06-05").map(::d), tage)
    }

    @Test
    fun `Halber Sondertag bleibt enthalten, freier Sondertag nicht`() {
        assertEquals(
            listOf("2026-12-23", "2026-12-24").map(::d),
            ZeitraumPlaner.arbeitstage(d("2026-12-23"), d("2026-12-27"), soll),
        )
        val frei = SollRechner(
            TestDaten.einstellungen().copy(sondertagregel = de.dsadm.zeitkonto.domain.model.Sondertagregel.FREI),
            listOf(TestDaten.modell(d("2020-01-01"))),
        )
        assertEquals(listOf(d("2026-12-23")), ZeitraumPlaner.arbeitstage(d("2026-12-23"), d("2026-12-27"), frei))
    }

    @Test
    fun `Ende vor Beginn ist ein Fehler`() {
        assertThrows<IllegalArgumentException> { ZeitraumPlaner.arbeitstage(d("2026-06-02"), d("2026-06-01"), soll) }
    }
}

class StempelnTest {
    private val regel = de.dsadm.zeitkonto.domain.model.PausenRegel()
    private val tag = d("2026-11-25")
    private fun um(zeit: String) = tag.atTime(java.time.LocalTime.parse(zeit)).atZone(TestDaten.BERLIN).toInstant()

    @Test
    fun `Status aus offenen Buchungen`() {
        assertEquals(StempelStatus.NICHT_ANWESEND, Stempeln.status(emptyList()))
        assertEquals(StempelStatus.ARBEITET, Stempeln.status(listOf(buchung(tag, "08:00", null))))
        assertEquals(
            StempelStatus.IN_PAUSE,
            Stempeln.status(listOf(buchung(tag, "08:00", null), buchung(tag, "12:00", null, BuchungsTyp.PAUSE))),
        )
    }

    @Test
    fun `Voraussichtliche Gehen-Zeit beruecksichtigt die automatische Pause`() {
        val buchungen = listOf(buchung(tag, "08:00", null))
        val gehen = Stempeln.voraussichtlichesGehen(um("12:00"), TestDaten.BERLIN, buchungen, h(8), regel)
        assertEquals(java.time.LocalTime.of(16, 30), gehen?.toLocalTime())
    }

    @Test
    fun `Gehen-Zeit im gleitenden Bereich`() {
        val buchungen = listOf(buchung(tag, "08:00", null))
        // 6:15 netto brauchen 6:45 brutto
        val gehen = Stempeln.voraussichtlichesGehen(um("13:00"), TestDaten.BERLIN, buchungen, h(6, 15), regel)
        assertEquals(java.time.LocalTime.of(14, 45), gehen?.toLocalTime())
    }

    @Test
    fun `Gehen-Zeit mit gestempelter Pause und Unterbrechung`() {
        val mitPause = listOf(buchung(tag, "08:00", null), buchung(tag, "12:00", "12:20", BuchungsTyp.PAUSE))
        // 20 min gestempelt, auf 30 min aufgefüllt -> 16:30
        assertEquals(
            java.time.LocalTime.of(16, 30),
            Stempeln.voraussichtlichesGehen(um("13:00"), TestDaten.BERLIN, mitPause, h(8), regel)?.toLocalTime(),
        )
        val mitUnterbrechung = listOf(buchung(tag, "07:00", "11:00"), buchung(tag, "11:45", null))
        // 45 min Unterbrechung gelten als Pause -> kein weiterer Abzug -> 15:45
        assertEquals(
            java.time.LocalTime.of(15, 45),
            Stempeln.voraussichtlichesGehen(um("12:00"), TestDaten.BERLIN, mitUnterbrechung, h(8), regel)?.toLocalTime(),
        )
    }

    @Test
    fun `Keine Gehen-Zeit in der Pause, bei erreichtem Soll oder ohne laufende Arbeit`() {
        val inPause = listOf(buchung(tag, "08:00", null), buchung(tag, "12:00", null, BuchungsTyp.PAUSE))
        assertNull(Stempeln.voraussichtlichesGehen(um("12:10"), TestDaten.BERLIN, inPause, h(8), regel))
        assertNull(Stempeln.voraussichtlichesGehen(um("15:00"), TestDaten.BERLIN, listOf(buchung(tag, "06:00", null)), h(8), regel))
        assertNull(Stempeln.voraussichtlichesGehen(um("15:00"), TestDaten.BERLIN, listOf(buchung(tag, "08:00", "12:00")), h(8), regel))
    }

    @Test
    fun `Ausstempeln vergessen - offene Buchung ueber der Grenze`() {
        val alt = buchung(d("2026-11-24"), "08:00", null)
        val heute = buchung(tag, "08:00", null)
        assertEquals(listOf(alt), Stempeln.vergesseneBuchungen(listOf(alt, heute), um("12:00"), h(12)))
        // Die heutige gilt erst ab 20:00 als vergessen
        assertEquals(listOf(alt, heute), Stempeln.vergesseneBuchungen(listOf(alt, heute), um("20:00"), h(12)))
    }

    @Test
    fun `Grenze ist Hoechstarbeitszeit plus zwei Stunden`() {
        assertEquals(h(12), Stempeln.grenze(TestDaten.einstellungen()))
    }
}
