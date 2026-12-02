package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

enum class TagesWarnung {
    /** Arbeitszeit über der konfigurierten Höchstgrenze (Default 10 h). */
    HOECHSTARBEITSZEIT_UEBERSCHRITTEN,

    /** Eine Buchung des Tages ist noch offen. */
    OFFENE_BUCHUNG,

    /** An einem als erfüllt geltenden Abwesenheitstag wurde zusätzlich gearbeitet. */
    ARBEIT_AN_ABWESENHEITSTAG,
}

/** Eine gewertete Abwesenheit und was sie an einem Tag ausmacht. */
data class AbwesenheitsAnteil(
    val abwesenheit: Abwesenheit,
    /** Tage (0, 0,5 oder 1; 0 an Tagen ohne Soll). */
    val tage: Double,
    /** Abgedeckter Teil des Tagessolls. */
    val soll: Duration,
    val gutschrift: Duration,
    /** Verbrauchte Urlaubstage. */
    val urlaubstage: Double,
)

data class TagesErgebnis(
    val datum: LocalDate,
    val soll: TagesSoll,
    val arbeitszeit: Arbeitszeit,
    /** Die gewertete Abwesenheit mit Vorrang, falls vorhanden (für Anzeige und Kürzel). */
    val abwesenheit: Abwesenheit?,
    /** Weitere eingetragene, aber nicht gewertete Abwesenheiten. */
    val verdraengteAbwesenheiten: List<Abwesenheit>,
    /** Gutschrift durch die Abwesenheit(en). */
    val gutschrift: Duration,
    /**
     * Wie viele Tage die gewerteten Abwesenheiten zählen (0, 0,5 oder 1; 0 an Tagen ohne Soll).
     * Am halben Sondertag ist eine Abwesenheit die kleinste Einheit und zählt 0,5.
     */
    val abwesenheitTage: Double,
    /** Der Teil des Tagessolls, den die gewerteten Abwesenheiten abdecken (bei Gleittag: der freie Anteil). */
    val abwesenheitSoll: Duration,
    /** Verbrauchte Urlaubstage (0, 0,5 oder 1). */
    val urlaubstage: Double,
    val homeoffice: Boolean,
    val warnungen: Set<TagesWarnung>,
    /**
     * Die gewerteten Abwesenheiten mit ihrem Anteil: meist eine; zwei, wenn die mit Vorrang nur halb ist und
     * eine weitere die andere Hälfte abdeckt (z. B. halb krank, halb Urlaub).
     */
    val anteile: List<AbwesenheitsAnteil> = emptyList(),
) {
    val ist: Duration get() = arbeitszeit.netto + gutschrift

    /** Gewertete Abwesenheitstage je Art (nur Tage mit Soll). */
    val tageJeTyp: Map<AbwesenheitsTyp, Double>
        get() = anteile.filter { it.tage > 0 }.groupBy { it.abwesenheit.typ }.mapValues { (_, l) -> l.sumOf { it.tage } }

    /** Vom Soll abgedeckter Anteil einer Art, z. B. der freie Anteil eines Gleittags. */
    fun sollFuer(typ: AbwesenheitsTyp): Duration =
        anteile.filter { it.abwesenheit.typ == typ }.fold(Duration.ZERO) { s, a -> s + a.soll }

    /** Anteil einer bestimmten Abwesenheit (z. B. eines Entwurfs in der Vorschau); `null`, wenn sie nicht gewertet wird. */
    fun anteilVon(id: String): AbwesenheitsAnteil? = anteile.firstOrNull { it.abwesenheit.id == id }
    val saldo: Duration get() = ist - soll.soll
}

class TagesRechner(
    private val einstellungen: Einstellungen,
    private val sollRechner: SollRechner,
) {
    /**
     * Bewertet einen Tag.
     *
     * Regeln:
     * - Gibt es mehrere Abwesenheiten, zählt nur die mit dem höchsten Vorrang
     *   (KRANK > KIND_KRANK > SONDERURLAUB > URLAUB > GLEITTAG > DIENSTREISE > SCHULUNG).
     *   Krank an einem Urlaubstag verbraucht daher keinen Urlaub (§ 9 BUrlG).
     * - „Erfüllt“-Abwesenheiten schreiben das Soll (bzw. halbe Soll) gut; gestempelte Arbeit kommt hinzu.
     * - Ein halber Sondertag (24./31.12.) ist die kleinste Urlaubseinheit: ganzer wie halber Urlaub
     *   zählen dort 0,5 Urlaubstage und schreiben das (halbe) Tagessoll gut.
     * - Urlaub an Tagen ohne Soll (Wochenende, Feiertag, freier Tag) verbraucht keinen Urlaub.
     *
     * @param jetzt nur für die Live-Anzeige: offene Buchungen laufen bis zu diesem Zeitpunkt.
     */
    fun bewerte(
        datum: LocalDate,
        buchungen: List<Zeitbuchung>,
        abwesenheiten: List<Abwesenheit>,
        homeoffice: Boolean = false,
        jetzt: Instant? = null,
    ): TagesErgebnis {
        val soll = sollRechner.soll(datum)
        val arbeitszeit = ArbeitszeitRechner.berechne(buchungen, einstellungen.pausenRegel, jetzt)
        val sortiert = abwesenheiten.sortedBy { it.typ.vorrang }
        val gewertet = sortiert.firstOrNull()
        // Ist die Abwesenheit mit Vorrang nur halb, deckt die nächste die andere Hälfte ab (nicht am halben Sondertag)
        val zweite = sortiert.getOrNull(1)?.takeIf { gewertet?.umfang == Umfang.HALB && !soll.halberTag }

        fun anteil(a: Abwesenheit, faktor: Double, stunden: Duration?): AbwesenheitsAnteil {
            val anteilFaktor = if (soll.halberTag) 1.0 else faktor // halber Tag: kleinste Einheit, Soll ist bereits halbiert
            val anteiligesSoll = soll.soll.multipliedBy((anteilFaktor * 1000).toLong()).dividedBy(1000)
            val gutschrift = when (a.typ.wirkung) {
                AbwesenheitsTyp.Wirkung.ERFUELLT -> anteiligesSoll
                AbwesenheitsTyp.Wirkung.KEINE_GUTSCHRIFT -> Duration.ZERO
                AbwesenheitsTyp.Wirkung.ARBEITSZEIT -> stunden ?: anteiligesSoll
            }
            val tage = when {
                !soll.arbeitstag -> 0.0
                soll.halberTag -> 0.5
                else -> faktor
            }
            return AbwesenheitsAnteil(a, tage, anteiligesSoll, gutschrift, if (a.typ.verbrauchtUrlaub) tage else 0.0)
        }

        val anteile = listOfNotNull(
            gewertet?.let { anteil(it, it.umfang.faktor, it.stunden) },
            // Die zweite Abwesenheit zählt höchstens die freie Hälfte; Stunden nur, wenn sie selbst halb ist
            zweite?.let { anteil(it, Umfang.HALB.faktor, it.stunden.takeIf { _ -> it.umfang == Umfang.HALB }) },
        )
        val gutschrift = anteile.fold(Duration.ZERO) { s, a -> s + a.gutschrift }
        val anteiligesSoll = anteile.fold(Duration.ZERO) { s, a -> s + a.soll }
        val abwesenheitTage = anteile.sumOf { it.tage }
        val urlaubstage = anteile.sumOf { it.urlaubstage }

        val warnungen = buildSet {
            // Gutschriften aller Hälften, die als Arbeitszeit zählen (Dienstreise, Schulung)
            val arbeit = anteile.filter { it.abwesenheit.typ.wirkung == AbwesenheitsTyp.Wirkung.ARBEITSZEIT }
                .fold(arbeitszeit.netto) { s, a -> s + a.gutschrift }
            if (arbeit > einstellungen.maxTagesarbeitszeit) add(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN)
            if (arbeitszeit.offen) add(TagesWarnung.OFFENE_BUCHUNG)
            if (gewertet?.typ?.wirkung == AbwesenheitsTyp.Wirkung.ERFUELLT && arbeitszeit.netto > Duration.ZERO) {
                add(TagesWarnung.ARBEIT_AN_ABWESENHEITSTAG)
            }
        }

        return TagesErgebnis(
            datum = datum,
            soll = soll,
            arbeitszeit = arbeitszeit,
            abwesenheit = gewertet,
            verdraengteAbwesenheiten = sortiert.drop(if (zweite != null) 2 else 1),
            gutschrift = gutschrift,
            abwesenheitTage = abwesenheitTage,
            abwesenheitSoll = anteiligesSoll,
            urlaubstage = urlaubstage,
            homeoffice = homeoffice,
            warnungen = warnungen,
            anteile = anteile,
        )
    }
}
