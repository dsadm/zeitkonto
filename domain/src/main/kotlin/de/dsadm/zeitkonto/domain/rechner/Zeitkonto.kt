package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.util.concurrent.ConcurrentHashMap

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
 * Die gewerteten Tage eines Zeitraums, erzeugt über [Zeitkonto.zeitraum]: höchstens bis heute,
 * heute live bis jetzt; frühere Tage abgeschlossen (eine vergessene offene Buchung zählt dort 0).
 */
data class Zeitraum(val tage: List<TagesErgebnis>) {
    val soll: Duration get() = tage.fold(Duration.ZERO) { a, t -> a + t.soll.soll }
    val ist: Duration get() = tage.fold(Duration.ZERO) { a, t -> a + t.ist }
    val saldo: Duration get() = ist - soll

    /** Letzter gewerteter Tag; `null`, wenn kein Tag gewertet wird. */
    val bis: LocalDate? get() = tage.lastOrNull()?.datum

    fun teil(von: LocalDate, bis: LocalDate): Zeitraum = Zeitraum(tage.filter { !it.datum.isBefore(von) && !it.datum.isAfter(bis) })

    /** Nach ISO-Kalenderwoche (Mo–So) gruppiert; Wochen enthalten nur die gewerteten Tage. */
    fun wochen(): List<Wochenuebersicht> =
        tage.groupBy { it.datum.get(IsoFields.WEEK_BASED_YEAR) to it.datum.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) }
            .map { (k, v) -> Wochenuebersicht(k.first, k.second, v) }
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

    /** Abgeschlossene Tage ändern sich im Schnappschuss nicht – einmal rechnen genügt. */
    private val abgeschlossen = ConcurrentHashMap<LocalDate, TagesErgebnis>()

    /**
     * Bewertet einen Tag. [jetzt] nur für den laufenden Tag angeben: offene Buchungen zählen dann
     * bis zu diesem Zeitpunkt, sonst 0.
     */
    fun tag(datum: LocalDate, jetzt: Instant? = null): TagesErgebnis =
        if (jetzt == null) abgeschlossen.getOrPut(datum) { bewerte(datum, null) } else bewerte(datum, jetzt)

    private fun bewerte(datum: LocalDate, jetzt: Instant?) = tagesRechner.bewerte(
        datum = datum,
        buchungen = buchungenJeTag[datum].orEmpty(),
        abwesenheiten = abwesenheitenJeTag[datum].orEmpty(),
        homeoffice = datum in homeofficeTage,
        jetzt = jetzt,
    )

    /** Buchungen, die an [datum] begonnen haben. */
    fun buchungen(datum: LocalDate): List<Zeitbuchung> = buchungenJeTag[datum].orEmpty()

    /**
     * Die gewerteten Tage zwischen [von] und [bis]: ab Stichtag (außer [abStichtag] ist `false`)
     * und höchstens bis heute; heute live bis [jetzt].
     */
    fun zeitraum(von: LocalDate, bis: LocalDate, jetzt: Instant, zone: ZoneId, abStichtag: Boolean = true): Zeitraum {
        val heute = jetzt.atZone(zone).toLocalDate()
        val start = if (abStichtag) maxOf(von, einstellungen.stichtag) else von
        val ende = minOf(bis, heute)
        if (ende.isBefore(start)) return Zeitraum(emptyList())
        return Zeitraum(
            generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(ende) }
                .map { tag(it, if (it == heute) jetzt else null) }
                .toList(),
        )
    }

    /** Stand des Tages, in den [jetzt] in [zone] fällt. */
    fun heute(jetzt: Instant, zone: ZoneId): Tagesstand = Tagesstand.berechne(this, daten.buchungen, jetzt, zone)

    /**
     * Vorgeschlagenes Ende für eine offene (vergessene) Arbeitsbuchung: wann das Soll ihres Tages
     * erreicht gewesen wäre.
     */
    fun vorgeschlagenesEnde(offen: Zeitbuchung): Instant = Erinnerung.vorgeschlagenesEnde(
        offen = offen,
        buchungenDesTages = buchungen(offen.datum),
        tagessoll = tag(offen.datum).soll.soll,
        regel = einstellungen.pausenRegel,
    )

    /** Abgeschlossene Tage von [von] bis [bis], ohne Begrenzung auf Stichtag oder heute. */
    fun tage(von: LocalDate, bis: LocalDate): List<TagesErgebnis> =
        generateSequence(von) { it.plusDays(1) }.takeWhile { !it.isAfter(bis) }.map { tag(it) }.toList()

    /**
     * Saldo zum Ende des abgeschlossenen Tages [bis] (inklusive): Startsaldo + Σ(Ist − Soll) ab
     * Stichtag. Keine Kappung, läuft über Jahreswechsel weiter.
     */
    fun saldo(bis: LocalDate): SaldoStand {
        val stichtag = einstellungen.stichtag
        var saldo = einstellungen.startsaldo
        if (!bis.isBefore(stichtag)) {
            for (t in tage(stichtag, bis)) saldo += t.saldo
        }
        return stand(saldo, bis)
    }

    /** Saldo bis gestern plus heute live bis [jetzt]. */
    fun saldoJetzt(jetzt: Instant, zone: ZoneId): SaldoStand {
        val heute = jetzt.atZone(zone).toLocalDate()
        var saldo = saldo(heute.minusDays(1)).saldo
        if (!heute.isBefore(einstellungen.stichtag)) saldo += tag(heute, jetzt).saldo
        return stand(saldo, heute)
    }

    private fun stand(saldo: Duration, bis: LocalDate): SaldoStand {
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
