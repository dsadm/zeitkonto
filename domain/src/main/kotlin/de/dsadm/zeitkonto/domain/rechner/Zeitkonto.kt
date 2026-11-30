package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields

/** Unveränderlicher Schnappschuss aller Daten, aus dem alles berechnet wird. Gelöschte Einträge sind bereits entfernt. */
data class KontoDaten(
    val einstellungen: Einstellungen,
    val modelle: List<Arbeitszeitmodell>,
    val buchungen: List<Zeitbuchung> = emptyList(),
    val abwesenheiten: List<Abwesenheit> = emptyList(),
    val tagesinfos: List<Tagesinfo> = emptyList(),
    val jahreskonfigs: List<Jahreskonfig> = emptyList(),
)

data class SaldoStand(
    val saldo: Duration,
    /** Saldo umgerechnet in Gleittage (bezogen auf das durchschnittliche Tagessoll des aktuellen Modells). */
    val gleittage: Double,
    val obergrenzeUeberschritten: Boolean,
)

/** Bereits eingetragene, aber noch nicht erreichte Gleittage. */
data class GleittagPlanung(
    /** Verplante Gleittage (halbe zählen 0,5). */
    val tage: Double,
    /** Freier Anteil des Tagessolls dieser Tage – um so viel sinkt der Saldo voraussichtlich. */
    val abzug: Duration,
)

data class Wochenuebersicht(
    val jahr: Int,
    val kw: Int,
    val tage: List<TagesErgebnis>,
) {
    val soll: Duration get() = tage.fold(Duration.ZERO) { a, t -> a + t.soll.soll }
    val ist: Duration get() = tage.fold(Duration.ZERO) { a, t -> a + t.ist }
    val saldo: Duration get() = ist - soll
}

/**
 * Fassade über die Domain-Rechner. Saldo und Resturlaub werden nie gespeichert, sondern
 * stets aus den Buchungen berechnet.
 */
class Zeitkonto(private val daten: KontoDaten) {
    val einstellungen: Einstellungen get() = daten.einstellungen
    val sollRechner = SollRechner(daten.einstellungen, daten.modelle)
    private val tagesRechner = TagesRechner(daten.einstellungen, sollRechner)

    private val buchungenJeTag = daten.buchungen.groupBy { it.datum }
    private val abwesenheitenJeTag = daten.abwesenheiten.groupBy { it.datum }
    private val homeofficeTage = daten.tagesinfos.filter { it.homeoffice }.map { it.datum }.toSet()

    fun tag(datum: LocalDate, jetzt: Instant? = null): TagesErgebnis = tagesRechner.bewerte(
        datum = datum,
        buchungen = buchungenJeTag[datum].orEmpty(),
        abwesenheiten = abwesenheitenJeTag[datum].orEmpty(),
        homeoffice = datum in homeofficeTage,
        jetzt = jetzt,
    )

    /** Stand des Tages, in den [jetzt] in [zone] fällt. */
    fun heute(jetzt: Instant, zone: ZoneId): Tagesstand = Tagesstand.berechne(this, daten.buchungen, jetzt, zone)

    /**
     * Vorgeschlagenes Ende für eine offene (vergessene) Arbeitsbuchung: wann das Soll ihres Tages
     * erreicht gewesen wäre.
     */
    fun vorgeschlagenesEnde(offen: Zeitbuchung): Instant = Erinnerung.vorgeschlagenesEnde(
        offen = offen,
        buchungenDesTages = buchungenJeTag[offen.datum].orEmpty(),
        tagessoll = tag(offen.datum).soll.soll,
        regel = einstellungen.pausenRegel,
    )

    fun tage(von: LocalDate, bis: LocalDate, jetzt: Instant? = null): List<TagesErgebnis> =
        generateSequence(von) { it.plusDays(1) }.takeWhile { !it.isAfter(bis) }.map { tag(it, jetzt) }.toList()

    /**
     * Saldo zum Ende des Tages [bis] (inklusive): Startsaldo + Σ(Ist − Soll) ab Stichtag.
     * Keine Kappung, läuft über Jahreswechsel weiter.
     */
    fun saldo(bis: LocalDate, jetzt: Instant? = null): SaldoStand {
        val stichtag = einstellungen.stichtag
        var saldo = einstellungen.startsaldo
        if (!bis.isBefore(stichtag)) {
            for (t in tage(stichtag, bis, jetzt)) saldo += t.saldo
        }
        val tagessoll = sollRechner.modellAm(bis)?.durchschnittTagessoll ?: Duration.ZERO
        val gleittage = if (tagessoll.isZero) 0.0 else saldo.toMinutes().toDouble() / tagessoll.toMinutes()
        val grenze = einstellungen.saldoObergrenze
        return SaldoStand(saldo, gleittage, grenze != null && saldo > grenze)
    }

    /**
     * Gleittage nach [nach], die tatsächlich gewertet werden (nicht von Krank/Urlaub o. Ä. verdrängt)
     * und ein Soll haben. Normale zukünftige Arbeitstage zählen bewusst nicht mit; bei einem halben
     * Gleittag wird angenommen, dass die andere Hälfte gearbeitet wird.
     */
    fun geplanteGleittage(nach: LocalDate): GleittagPlanung {
        val stichtag = einstellungen.stichtag
        var tage = 0.0
        var abzug = Duration.ZERO
        daten.abwesenheiten.asSequence()
            .filter { it.typ == AbwesenheitsTyp.GLEITTAG && it.datum.isAfter(nach) && !it.datum.isBefore(stichtag) }
            .map { it.datum }
            .distinct()
            .map { tag(it) }
            .filter { it.abwesenheit?.typ == AbwesenheitsTyp.GLEITTAG && !it.soll.soll.isZero }
            .forEach {
                // Halber Gleittag: die andere Hälfte wird gearbeitet → nur der freie Anteil zählt.
                // Am halben Sondertag ist das Soll bereits halbiert und der Gleittag die kleinste Einheit.
                val anteil = if (it.soll.halberTag) 1.0 else it.abwesenheit!!.umfang.faktor
                tage += if (it.soll.halberTag) 0.5 else anteil
                abzug += it.soll.soll.multipliedBy((anteil * 1000).toLong()).dividedBy(1000)
            }
        return GleittagPlanung(tage, abzug)
    }

    /** Tage gruppiert nach ISO-Kalenderwoche (Mo–So). */
    fun wochen(von: LocalDate, bis: LocalDate, jetzt: Instant? = null): List<Wochenuebersicht> {
        val start = von.with(DayOfWeek.MONDAY)
        val ende = bis.with(DayOfWeek.SUNDAY)
        return tage(start, ende, jetzt)
            .groupBy { it.datum.get(IsoFields.WEEK_BASED_YEAR) to it.datum.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) }
            .map { (k, v) -> Wochenuebersicht(k.first, k.second, v) }
    }

    fun urlaub(jahr: Int, heute: LocalDate): UrlaubsKonto =
        UrlaubsRechner(daten.einstellungen, daten.jahreskonfigs, ::tag).konto(jahr, heute)

    /** Arbeitstage eines Zeitraums für das Eintragen von Abwesenheiten. */
    fun arbeitstageImZeitraum(von: LocalDate, bis: LocalDate): List<LocalDate> =
        ZeitraumPlaner.arbeitstage(von, bis, sollRechner)
}

object ZeitraumPlaner {
    /** Lässt Wochenenden, freie Wochentage, Feiertage und freie Sondertage aus. */
    fun arbeitstage(von: LocalDate, bis: LocalDate, sollRechner: SollRechner): List<LocalDate> {
        require(!bis.isBefore(von)) { "Ende vor Beginn" }
        return generateSequence(von) { it.plusDays(1) }
            .takeWhile { !it.isAfter(bis) }
            .filter { sollRechner.soll(it).arbeitstag }
            .toList()
    }
}
