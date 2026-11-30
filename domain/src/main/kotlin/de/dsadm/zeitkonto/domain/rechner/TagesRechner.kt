package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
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

data class TagesErgebnis(
    val datum: LocalDate,
    val soll: TagesSoll,
    val arbeitszeit: Arbeitszeit,
    /** Die gewertete Abwesenheit (nach Vorrang), falls vorhanden. */
    val abwesenheit: Abwesenheit?,
    /** Weitere eingetragene, aber nicht gewertete Abwesenheiten. */
    val verdraengteAbwesenheiten: List<Abwesenheit>,
    /** Gutschrift durch die Abwesenheit. */
    val gutschrift: Duration,
    /**
     * Wie viele Tage die gewertete Abwesenheit zählt (0, 0,5 oder 1; 0 an Tagen ohne Soll).
     * Am halben Sondertag ist sie die kleinste Einheit und zählt 0,5.
     */
    val abwesenheitTage: Double,
    /** Der Teil des Tagessolls, den die gewertete Abwesenheit abdeckt (bei Gleittag: der freie Anteil). */
    val abwesenheitSoll: Duration,
    /** Verbrauchte Urlaubstage (0, 0,5 oder 1). */
    val urlaubstage: Double,
    val homeoffice: Boolean,
    val warnungen: Set<TagesWarnung>,
) {
    val ist: Duration get() = arbeitszeit.netto + gutschrift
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

        val anteil = when {
            gewertet == null -> 0.0
            soll.halberTag -> 1.0 // halber Tag: kleinste Einheit, Soll ist bereits halbiert
            else -> gewertet.umfang.faktor
        }
        val anteiligesSoll = soll.soll.multipliedBy((anteil * 1000).toLong()).dividedBy(1000)

        val gutschrift = when (gewertet?.typ?.wirkung) {
            null -> Duration.ZERO
            AbwesenheitsTyp.Wirkung.ERFUELLT -> anteiligesSoll
            AbwesenheitsTyp.Wirkung.KEINE_GUTSCHRIFT -> Duration.ZERO
            AbwesenheitsTyp.Wirkung.ARBEITSZEIT -> gewertet.stunden ?: anteiligesSoll
        }

        val abwesenheitTage = when {
            gewertet == null || !soll.arbeitstag -> 0.0
            soll.halberTag -> 0.5
            else -> gewertet.umfang.faktor
        }
        val urlaubstage = if (gewertet?.typ?.verbrauchtUrlaub == true) abwesenheitTage else 0.0

        val warnungen = buildSet {
            val arbeit = arbeitszeit.netto +
                (if (gewertet?.typ?.wirkung == AbwesenheitsTyp.Wirkung.ARBEITSZEIT) gutschrift else Duration.ZERO)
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
            verdraengteAbwesenheiten = sortiert.drop(1),
            gutschrift = gutschrift,
            abwesenheitTage = abwesenheitTage,
            abwesenheitSoll = anteiligesSoll,
            urlaubstage = urlaubstage,
            homeoffice = homeoffice,
            warnungen = warnungen,
        )
    }
}
