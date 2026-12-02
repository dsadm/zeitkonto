package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.export.Auswertung
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.YearMonth

/**
 * Regressionsschutz für Randfälle aus der Prüfung vom 02.12.2026: Zeitumstellung, Schaltjahr,
 * Jahreswechsel, Pausenschwellen, Urlaubsrechnung und Saldo. Alle Regeln sind fachlich bestätigt.
 */
class RandfaelleTest {
    private val modell = TestDaten.modell(d("2020-01-01"))

    private fun konto(
        stichtag: LocalDate = d("2026-01-01"),
        buchungen: List<Zeitbuchung> = emptyList(),
        abw: List<Abwesenheit> = emptyList(),
        jk: List<Jahreskonfig> = emptyList(),
        einst: (Einstellungen) -> Einstellungen = { it },
        modelle: List<Arbeitszeitmodell> = listOf(modell),
    ) = Zeitkonto(KontoDaten(einst(TestDaten.einstellungen(stichtag)), modelle, buchungen, abw, emptyList(), jk))

    // --- Zeitumstellung und Pausen ---

    @Test
    fun `Nachtschicht ueber die Zeitumstellung im Oktober dauert eine Stunde laenger`() {
        val az = ArbeitszeitRechner.berechne(listOf(buchung(d("2026-10-24"), "22:00", "06:00")), PausenRegel())
        assertEquals(h(9), az.brutto)
        assertEquals(h(8, 30), az.netto)
    }

    @Test
    fun `Nachtschicht ueber die Zeitumstellung im Maerz dauert eine Stunde kuerzer`() {
        val az = ArbeitszeitRechner.berechne(listOf(buchung(d("2026-03-28"), "22:00", "06:00")), PausenRegel())
        assertEquals(h(7), az.brutto)
        assertEquals(h(6, 30), az.netto)
    }

    @Test
    fun `Gleitender Pausenabzug an den Schwellen`() {
        val faelle = mapOf(
            h(6) to h(6), h(6, 30) to h(6), h(9, 30) to h(9), h(9, 44) to h(9), h(9, 46) to h(9, 1), h(12) to h(11, 15),
        )
        for ((brutto, netto) in faelle) {
            assertEquals(netto, brutto - PausenRechner.automatischerAbzug(brutto, Duration.ZERO, PausenRegel()), "brutto $brutto")
        }
    }

    @Test
    fun `Ueberlappende Arbeitsbloecke zaehlen einmal, Pause darin wird abgezogen`() {
        val tag = d("2026-11-02")
        val b = listOf(buchung(tag, "08:00", "12:00"), buchung(tag, "10:00", "14:00"), buchung(tag, "11:00", "11:30", BuchungsTyp.PAUSE))
        assertEquals(h(5, 30), ArbeitszeitRechner.berechne(b, PausenRegel()).netto)
    }

    @Test
    fun `Vergessene offene Pause an einem vergangenen Tag bekommt die Mindestpause`() {
        val tag = d("2026-11-02")
        val b = listOf(buchung(tag, "08:00", "17:00"), buchung(tag, "12:00", null, BuchungsTyp.PAUSE))
        assertEquals(h(8, 30), konto(buchungen = b).tag(tag).arbeitszeit.netto)
    }

    @Test
    fun `Vorschlag fuer eine vergessene Buchung mit offener Pause`() {
        val tag = d("2026-11-02")
        val arbeit = buchung(tag, "08:00", null)
        val k = konto(buchungen = listOf(arbeit, buchung(tag, "12:00", null, BuchungsTyp.PAUSE)))
        assertEquals(LocalTime.of(16, 30), k.vorgeschlagenesEnde(arbeit).atZone(TestDaten.BERLIN).toLocalTime())
    }

    // --- Urlaub ---

    @Test
    fun `Schaltjahr - Urlaub am 29-02 und Verfallsdatum 29-02 in einem Nicht-Schaltjahr`() {
        val k = konto(
            stichtag = d("2027-01-01"),
            abw = listOf(abwesenheit(d("2028-02-29"), AbwesenheitsTyp.URLAUB)),
            einst = { it.copy(verfallResturlaub = MonthDay.of(2, 29)) },
        )
        assertEquals(1.0, k.urlaub(2028, d("2028-03-01")).genommen)
        assertEquals(d("2027-02-28"), k.urlaub(2027, d("2027-01-10")).verfallsdatum)
    }

    @Test
    fun `Negativer Resturlaub wird uebertragen und verfaellt nicht`() {
        val tage = konto().arbeitstageImZeitraum(d("2026-01-05"), d("2026-03-31")).take(32)
        val k = konto(abw = tage.map { abwesenheit(it, AbwesenheitsTyp.URLAUB) })
        assertEquals(-2.0, k.urlaub(2026, d("2026-12-31")).rest, 1e-9)
        val u27 = k.urlaub(2027, d("2027-06-01"))
        assertEquals(-2.0, u27.uebertrag, 1e-9)
        assertEquals(0.0, u27.verfallen, 1e-9)
        assertEquals(28.0, u27.rest, 1e-9)
    }

    @Test
    fun `Uebertrag wird zuerst verbraucht, der Rest verfaellt`() {
        val feb = konto().arbeitstageImZeitraum(d("2027-02-01"), d("2027-02-03"))
        val mai = konto().arbeitstageImZeitraum(d("2027-05-03"), d("2027-05-06"))
        val k = konto(abw = (feb + mai).map { abwesenheit(it, AbwesenheitsTyp.URLAUB) }, jk = listOf(Jahreskonfig(2027, uebertragVorjahr = 5.0)))
        val u = k.urlaub(2027, d("2027-06-01"))
        assertEquals(2.0, u.verfallen, 1e-9)
        assertEquals(30.0 + 5 - 2 - (feb.size + mai.size), u.rest, 1e-9)
    }

    @Test
    fun `Anteiliger Anspruch mit Rundung nach Paragraf 5 BUrlG`() {
        val faelle = listOf(
            Triple(30.0, d("2026-07-01"), 15.0),
            Triple(30.0, d("2026-06-15"), 15.0),
            Triple(30.0, d("2026-02-15"), 25.0),
            Triple(28.0, d("2026-08-01"), 12.0), // 11,67 → 12
            Triple(30.0, d("2026-12-02"), 0.0),
            Triple(30.0, d("2026-01-01"), 30.0),
            Triple(27.0, d("2026-10-01"), 7.0), // 6,75 → 7
        )
        for ((anspruch, eintritt, erwartet) in faelle) {
            assertEquals(erwartet, UrlaubsRechner.anteilig(anspruch, eintritt), 1e-9, "$anspruch ab $eintritt")
        }
        assertEquals(2.1667, UrlaubsRechner.anteilig(26.0, d("2026-12-01")), 1e-4) // unter 0,5 bleibt der Bruchteil
    }

    @Test
    fun `Urlaub ueber den Jahreswechsel verteilt sich auf beide Jahre`() {
        val v = konto().vorschau(AbwesenheitsEntwurf(d("2026-12-28"), d("2027-01-05"), AbwesenheitsTyp.URLAUB))
        assertEquals(5.5, v.urlaubstage, 1e-9) // 31.12. halb, 01.01. Feiertag
        val k = konto(abw = v.tage.map { abwesenheit(it, AbwesenheitsTyp.URLAUB) })
        assertEquals(3.5, k.urlaub(2026, d("2026-12-01")).geplant, 1e-9)
        assertEquals(2.0, k.urlaub(2027, d("2026-12-01")).geplant, 1e-9)
    }

    // --- Feiertage und Abwesenheiten ---

    @Test
    fun `Feiertag mit Krankmeldung bzw Dienstreise mit Stunden`() {
        val feiertag = d("2026-05-01")
        assertEquals(Duration.ZERO, konto(abw = listOf(abwesenheit(feiertag, AbwesenheitsTyp.KRANK))).tag(feiertag).saldo)
        val dienstreise = konto(abw = listOf(abwesenheit(feiertag, AbwesenheitsTyp.DIENSTREISE, stunden = h(5))))
        assertEquals(h(5), dienstreise.tag(feiertag).saldo)
    }

    @Test
    fun `Heiligabend als halber Tag - Gleittag und halber Urlaub`() {
        val heiligabend = d("2026-12-24")
        assertEquals(h(-4), konto(abw = listOf(abwesenheit(heiligabend, AbwesenheitsTyp.GLEITTAG))).tag(heiligabend).saldo)
        val halb = konto(abw = listOf(abwesenheit(heiligabend, AbwesenheitsTyp.URLAUB, Umfang.HALB))).tag(heiligabend)
        assertEquals(0.5, halb.urlaubstage)
        assertEquals(Duration.ZERO, halb.saldo)
    }

    // --- Saldo und Zeiträume ---

    @Test
    fun `Negativer Startsaldo in Gleittagen`() {
        val s = konto(stichtag = d("2026-11-07"), einst = { it.copy(startsaldo = h(-10)) }).saldo(d("2026-11-08"))
        assertEquals(h(-10), s.saldo)
        assertEquals(-1.25, s.gleittage, 1e-9)
    }

    @Test
    fun `Teilzeitwechsel - Soll folgt dem gueltigen Modell`() {
        val tag = d("2026-07-06")
        val k = konto(
            stichtag = tag,
            buchungen = listOf(buchung(tag, "08:00", "16:00")),
            modelle = listOf(TestDaten.modell(d("2026-01-01"), 40), TestDaten.modell(d("2026-07-01"), 20)),
        )
        assertEquals(h(3, 30), k.saldo(tag).saldo) // 8 h brutto → 7:30 netto − 4 h Soll
    }

    @Test
    fun `KW 53 ueber den Jahreswechsel bleibt eine Woche`() {
        val k = konto(stichtag = d("2026-12-28"))
        val z = k.zeitraum(d("2026-12-28"), d("2027-01-03"), d("2027-01-04").atStartOfDay(TestDaten.BERLIN).toInstant(), TestDaten.BERLIN)
        val woche = z.wochen().single()
        assertEquals(53, woche.kw)
    }

    @Test
    fun `Monatsabschluss im Stichtagsmonat - Vortrag ist der Startsaldo`() {
        val k = konto(stichtag = d("2026-11-16"), einst = { it.copy(startsaldo = h(3)) })
        val m = Auswertung.monatsabschluss(k, YearMonth.of(2026, 11), d("2026-12-01").atStartOfDay(TestDaten.BERLIN).toInstant(), TestDaten.BERLIN)
        assertEquals(h(3), m.saldoVormonat)
        assertEquals(h(88), m.soll) // 16.–30.11. = 11 Arbeitstage
    }
}
