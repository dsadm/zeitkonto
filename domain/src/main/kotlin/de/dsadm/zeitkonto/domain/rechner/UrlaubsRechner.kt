package de.dsadm.zeitkonto.domain.rechner

import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round

data class UrlaubsKonto(
    val jahr: Int,
    val anspruch: Double,
    /** Übertrag aus dem Vorjahr (kann negativ sein, wenn das Vorjahr überzogen wurde). */
    val uebertrag: Double,
    val verfallsdatum: LocalDate,
    /** Teil des Übertrags, der bis zum Verfallsdatum nicht genommen ist bzw. wird. */
    val verfallen: Double,
    /** Genommen bis einschließlich heute (inkl. „bereits genommen“ beim Einstieg). */
    val genommen: Double,
    /** Eingetragen nach heute. */
    val geplant: Double,
    /** Hinweis anzeigen: Übertrag droht zu verfallen. */
    val verfallDroht: Boolean,
) {
    /** Resturlaub nach Abzug von genommen, geplant und verfallenem Übertrag. */
    val rest: Double get() = anspruch + uebertrag - verfallen - genommen - geplant
}

class UrlaubsRechner(
    private val einstellungen: Einstellungen,
    jahreskonfigs: List<Jahreskonfig>,
    private val tag: (LocalDate) -> TagesErgebnis,
) {
    private val konfig = jahreskonfigs.associateBy { it.jahr }
    private val cache = mutableMapOf<Int, Jahresverbrauch>()

    private data class Jahresverbrauch(val tage: Map<LocalDate, Double>)

    fun konto(jahr: Int, heute: LocalDate): UrlaubsKonto {
        val anspruch = anspruch(jahr)
        val uebertrag = uebertrag(jahr)
        val verfallsdatum = einstellungen.verfallResturlaub.atYear(jahr)
        val bereits = konfig[jahr]?.bereitsGenommen ?: 0.0
        val tage = verbrauch(jahr).tage

        val genommen = bereits + tage.filterKeys { !it.isAfter(heute) }.values.sum()
        val geplant = tage.filterKeys { it.isAfter(heute) }.values.sum()
        val verfallen = verfallen(jahr, uebertrag)
        val vorlaufStart = verfallsdatum.minusDays(einstellungen.verfallHinweisVorlaufTage.toLong())
        val droht = verfallen > 0 && !heute.isAfter(verfallsdatum) && !heute.isBefore(vorlaufStart)

        return UrlaubsKonto(jahr, anspruch, uebertrag, verfallsdatum, verfallen, genommen, geplant, droht)
    }

    /** Anspruch: manuell, sonst anteilig bei Eintritt im Jahr (1/12 je vollem Monat, § 5 BUrlG), sonst voll. */
    fun anspruch(jahr: Int): Double {
        konfig[jahr]?.urlaubsanspruch?.let { return it }
        val eintritt = einstellungen.eintrittsdatum ?: return einstellungen.urlaubsanspruchJahr
        return when {
            eintritt.year > jahr -> 0.0
            eintritt.year < jahr -> einstellungen.urlaubsanspruchJahr
            else -> anteilig(einstellungen.urlaubsanspruchJahr, eintritt)
        }
    }

    private fun uebertrag(jahr: Int): Double {
        konfig[jahr]?.uebertragVorjahr?.let { return it }
        if (jahr <= einstellungen.stichtag.year) return 0.0
        return restAmJahresende(jahr - 1)
    }

    private fun restAmJahresende(jahr: Int): Double {
        val uebertrag = uebertrag(jahr)
        val verbraucht = (konfig[jahr]?.bereitsGenommen ?: 0.0) + verbrauch(jahr).tage.values.sum()
        return anspruch(jahr) + uebertrag - verfallen(jahr, uebertrag) - verbraucht
    }

    /** Übertrag wird zuerst verbraucht; was bis zum Verfallsdatum nicht genommen ist, verfällt. */
    private fun verfallen(jahr: Int, uebertrag: Double): Double {
        if (uebertrag <= 0) return 0.0
        val datum = einstellungen.verfallResturlaub.atYear(jahr)
        val bisVerfall = (konfig[jahr]?.bereitsGenommen ?: 0.0) +
            verbrauch(jahr).tage.filterKeys { !it.isAfter(datum) }.values.sum()
        return max(0.0, uebertrag - bisVerfall)
    }

    private fun verbrauch(jahr: Int): Jahresverbrauch = cache.getOrPut(jahr) {
        val stichtag = einstellungen.stichtag
        val start = maxOf(LocalDate.of(jahr, 1, 1), stichtag)
        val ende = LocalDate.of(jahr, 12, 31)
        val map = mutableMapOf<LocalDate, Double>()
        var d = start
        while (!d.isAfter(ende)) {
            val t = tag(d).urlaubstage
            if (t > 0) map[d] = t
            d = d.plusDays(1)
        }
        Jahresverbrauch(map)
    }

    companion object {
        /**
         * Anteiliger Anspruch bei Eintritt im Jahr: 1/12 je vollem Beschäftigungsmonat.
         * Bruchteile ab 0,5 werden auf volle Tage aufgerundet (§ 5 Abs. 2 BUrlG), kleinere bleiben erhalten.
         */
        fun anteilig(jahresanspruch: Double, eintritt: LocalDate): Double {
            val volleMonate = if (eintritt.dayOfMonth == 1) 13 - eintritt.monthValue else 12 - eintritt.monthValue
            val roh = round(jahresanspruch * volleMonate / 12.0 * 10_000) / 10_000
            val bruch = roh - floor(roh)
            return if (bruch >= 0.5) ceil(roh) else roh
        }
    }
}
