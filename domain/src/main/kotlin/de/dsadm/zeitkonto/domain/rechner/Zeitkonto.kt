package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Umfang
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

/** Eingabe für eine neue Abwesenheit über einen Zeitraum. */
data class AbwesenheitsEntwurf(
    val von: LocalDate,
    val bis: LocalDate,
    val typ: AbwesenheitsTyp,
    val umfang: Umfang = Umfang.GANZ,
    /** Nur für Dienstreise/Schulung; `null` = Tagessoll. */
    val stunden: Duration? = null,
)

/** Bestehende Abwesenheit (ganzer Block oder Einzeltag), die durch eine neue Eingabe ersetzt wird. */
data class Ersetzung(
    /** blockId bzw. bei einem Einzeltag ohne Block die Id der Abwesenheit. */
    val schluessel: String,
    val istBlock: Boolean,
) {
    fun trifft(a: Abwesenheit): Boolean = if (istBlock) a.blockId == schluessel else a.id == schluessel
}

/** Ergebnis von [Zeitkonto.vorschau]. */
data class AbwesenheitsVorschau(
    /** Tage, an denen eingetragen wird (ohne Wochenenden, freie Tage, Feiertage). */
    val tage: List<LocalDate>,
    /** Verbrauchte Urlaubstage – nur an Tagen, an denen die neue Abwesenheit gewertet wird. */
    val urlaubstage: Double,
    /** Abgedeckter Teil des Solls; bei Gleittagen die Wirkung auf den Saldo. */
    val freiesSoll: Duration,
    /** Tage, an denen eine andere Abwesenheit Vorrang hat (z. B. Krank). */
    val verdraengt: Int,
)

/** Bereits eingetragene, aber noch nicht erreichte Gleittage. */
data class GleittagPlanung(
    /** Verplante Gleittage (halbe zählen 0,5). */
    val tage: Double,
    /** Freier Anteil des Tagessolls dieser Tage – um so viel sinkt der Saldo voraussichtlich. */
    val abzug: Duration,
)

/** Tage einer Abwesenheitsart: genommen bis einschließlich heute, geplant danach. */
data class TageBilanz(val genommen: Double, val geplant: Double) {
    val gesamt: Double get() = genommen + geplant
}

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
 * stets aus den Buchungen berechnet. Unveränderlich und thread-sicher: Eine Instanz je
 * Datenstand kann von allen Abnehmern geteilt werden; abgeschlossene Tage rechnet sie nur einmal.
 */
class Zeitkonto(val daten: KontoDaten) {
    val einstellungen: Einstellungen get() = daten.einstellungen
    val sollRechner = SollRechner(daten.einstellungen, daten.modelle)
    private val tagesRechner = TagesRechner(daten.einstellungen, sollRechner)

    /** Wie lange eine Arbeitsbuchung offen sein darf, bevor sie als vergessen gilt ([Stempeln.grenze]). */
    val grenze: Duration = Stempeln.grenze(daten.einstellungen)

    private val buchungenJeTag = Tageszuordnung.jeTag(daten.buchungen, grenze)
    private val zuordnung: Map<String, LocalDate> by lazy {
        buchungenJeTag.flatMap { (tag, liste) -> liste.map { it.id to tag } }.toMap()
    }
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

    /** Die zu [jetzt] laufende Arbeitsbuchung, auch vom Vortag (Nachtschicht); siehe [Stempeln.laufendeSchicht]. */
    fun laufendeSchicht(jetzt: Instant): Zeitbuchung? = Stempeln.laufendeSchicht(daten.buchungen, jetzt, grenze)

    /** Der Tag, zu dem [buchung] zählt (siehe [Tageszuordnung]). */
    fun zuordnungstag(buchung: Zeitbuchung): LocalDate = zuordnung[buchung.id] ?: buchung.datum

    /** Der Tag der zu [jetzt] laufenden Schicht; `null`, wenn keine läuft. */
    fun schichttag(jetzt: Instant): LocalDate? = laufendeSchicht(jetzt)?.let { zuordnungstag(it) }

    /** Offene Buchungen, die zu [jetzt] als „Ausstempeln vergessen?“ gelten. */
    fun vergesseneBuchungen(jetzt: Instant): List<Zeitbuchung> = Stempeln.vergesseneBuchungen(daten.buchungen, jetzt, grenze)

    /**
     * Wird [datum] live gerechnet? Heute und der Tag einer laufenden Schicht: Ihre offene Buchung
     * zählt bis [jetzt]. Alle anderen Tage sind abgeschlossen.
     */
    fun laeuft(datum: LocalDate, jetzt: Instant, zone: ZoneId): Boolean =
        datum == jetzt.atZone(zone).toLocalDate() || datum == schichttag(jetzt)

    /** Bewertet [datum] – live bis [jetzt], wenn der Tag noch läuft ([laeuft]). */
    fun tag(datum: LocalDate, jetzt: Instant, zone: ZoneId): TagesErgebnis =
        tag(datum, if (laeuft(datum, jetzt, zone)) jetzt else null)

    /** Buchungen, die zu [datum] zählen (siehe [Tageszuordnung]). */
    fun buchungen(datum: LocalDate): List<Zeitbuchung> = buchungenJeTag[datum].orEmpty()

    /**
     * Die gewerteten Tage zwischen [von] und [bis]: ab Stichtag (außer [abStichtag] ist `false`)
     * und höchstens bis heute; heute und der Tag einer laufenden Schicht live bis [jetzt].
     */
    fun zeitraum(von: LocalDate, bis: LocalDate, jetzt: Instant, zone: ZoneId, abStichtag: Boolean = true): Zeitraum {
        val heute = jetzt.atZone(zone).toLocalDate()
        val start = if (abStichtag) maxOf(von, einstellungen.stichtag) else von
        val ende = minOf(bis, heute)
        if (ende.isBefore(start)) return Zeitraum(emptyList())
        val schichttag = schichttag(jetzt)
        return Zeitraum(
            generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(ende) }
                .map { tag(it, if (it == heute || it == schichttag) jetzt else null) }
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
        buchungenDesTages = buchungen(zuordnungstag(offen)),
        tagessoll = tag(zuordnungstag(offen)).soll.soll,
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

    /**
     * Saldo bis gestern plus heute live bis [jetzt]. Läuft eine Schicht vom Vortag noch, zählt ihr
     * Tag ebenfalls live – sonst fiele der Saldo um Mitternacht.
     */
    fun saldoJetzt(jetzt: Instant, zone: ZoneId): SaldoStand {
        val heute = jetzt.atZone(zone).toLocalDate()
        val ab = minOf(heute, schichttag(jetzt) ?: heute)
        var saldo = saldo(ab.minusDays(1)).saldo
        var d = maxOf(ab, einstellungen.stichtag)
        while (!d.isAfter(heute)) {
            saldo += tag(d, jetzt).saldo
            d = d.plusDays(1)
        }
        return stand(saldo, heute)
    }

    /**
     * Saldo zu Beginn des Tages [datum] (höchstens heute), also der Vortrag. Läuft die Schicht eines
     * früheren Tages noch, zählt ihr Tag wie in [saldoJetzt] live bis [jetzt].
     */
    fun saldoVor(datum: LocalDate, jetzt: Instant): SaldoStand {
        val bis = datum.minusDays(1)
        var saldo = saldo(bis).saldo
        val schichttag = schichttag(jetzt)
        if (schichttag != null && schichttag.isBefore(datum) && !schichttag.isBefore(einstellungen.stichtag)) {
            saldo += tag(schichttag, jetzt).saldo - tag(schichttag).saldo
        }
        return stand(saldo, bis)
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
            .filter { (it.tageJeTyp[AbwesenheitsTyp.GLEITTAG] ?: 0.0) > 0 && !it.soll.soll.isZero }
            .forEach {
                // Halber Gleittag: die andere Hälfte wird gearbeitet (oder ist anders frei) → nur der freie Anteil zählt
                tage += it.tageJeTyp.getValue(AbwesenheitsTyp.GLEITTAG)
                abzug += it.sollFuer(AbwesenheitsTyp.GLEITTAG)
            }
        return GleittagPlanung(tage, abzug)
    }

    /**
     * Was das Eintragen von [entwurf] bewirken würde, berechnet mit denselben Regeln wie der
     * gespeicherte Stand (Vorrang, halbe Sondertage). Die [ersetzt]e Abwesenheit gilt als entfernt
     * (Ändern einer bestehenden Abwesenheit).
     */
    fun vorschau(entwurf: AbwesenheitsEntwurf, ersetzt: Ersetzung? = null): AbwesenheitsVorschau {
        val tage = arbeitstageImZeitraum(entwurf.von, entwurf.bis)
        var urlaubstage = 0.0
        var freiesSoll = Duration.ZERO
        var verdraengt = 0
        for (datum in tage) {
            val neu = Abwesenheit(VORSCHAU_ID, datum, entwurf.typ, entwurf.umfang, entwurf.stunden)
            val t = tagesRechner.bewerte(
                datum = datum,
                buchungen = buchungen(datum),
                abwesenheiten = abwesenheitenJeTag[datum].orEmpty().filterNot { ersetzt?.trifft(it) == true } + neu,
                homeoffice = datum in homeofficeTage,
            )
            val anteil = t.anteilVon(VORSCHAU_ID)
            if (anteil == null) {
                verdraengt++
                continue
            }
            urlaubstage += anteil.urlaubstage
            freiesSoll += anteil.soll
        }
        return AbwesenheitsVorschau(tage, urlaubstage, freiesSoll, verdraengt)
    }

    private companion object {
        const val VORSCHAU_ID = "\u0000vorschau"
    }

    /**
     * Gewertete Abwesenheitstage je Art im Jahr [jahr] (ab Stichtag), getrennt nach genommen
     * (bis einschließlich [heute]) und geplant. Es zählt wie beim Urlaub nur die Abwesenheit mit
     * Vorrang und nur an Tagen mit Soll; halbe Tage zählen 0,5.
     */
    fun abwesenheitstage(jahr: Int, heute: LocalDate): Map<AbwesenheitsTyp, TageBilanz> {
        val stichtag = einstellungen.stichtag
        val genommen = mutableMapOf<AbwesenheitsTyp, Double>()
        val geplant = mutableMapOf<AbwesenheitsTyp, Double>()
        abwesenheitenJeTag.keys
            .filter { it.year == jahr && !it.isBefore(stichtag) }
            .forEach { datum ->
                val ziel = if (datum.isAfter(heute)) geplant else genommen
                tag(datum).tageJeTyp.forEach { (typ, tage) -> ziel[typ] = (ziel[typ] ?: 0.0) + tage }
            }
        return (genommen.keys + geplant.keys).associateWith { TageBilanz(genommen[it] ?: 0.0, geplant[it] ?: 0.0) }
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
