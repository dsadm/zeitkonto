package de.dsadm.zeitkonto.domain.feiertage

import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Bundesland.BADEN_WUERTTEMBERG
import de.dsadm.zeitkonto.domain.model.Bundesland.BAYERN
import de.dsadm.zeitkonto.domain.model.Bundesland.BERLIN
import de.dsadm.zeitkonto.domain.model.Bundesland.BRANDENBURG
import de.dsadm.zeitkonto.domain.model.Bundesland.BREMEN
import de.dsadm.zeitkonto.domain.model.Bundesland.HAMBURG
import de.dsadm.zeitkonto.domain.model.Bundesland.HESSEN
import de.dsadm.zeitkonto.domain.model.Bundesland.MECKLENBURG_VORPOMMERN
import de.dsadm.zeitkonto.domain.model.Bundesland.NIEDERSACHSEN
import de.dsadm.zeitkonto.domain.model.Bundesland.NORDRHEIN_WESTFALEN
import de.dsadm.zeitkonto.domain.model.Bundesland.RHEINLAND_PFALZ
import de.dsadm.zeitkonto.domain.model.Bundesland.SAARLAND
import de.dsadm.zeitkonto.domain.model.Bundesland.SACHSEN
import de.dsadm.zeitkonto.domain.model.Bundesland.SACHSEN_ANHALT
import de.dsadm.zeitkonto.domain.model.Bundesland.SCHLESWIG_HOLSTEIN
import de.dsadm.zeitkonto.domain.model.Bundesland.THUERINGEN
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Art des Feiertags; der Anzeigename kommt in der App aus den String-Ressourcen. */
enum class FeiertagArt {
    NEUJAHR,
    HEILIGE_DREI_KOENIGE,
    FRAUENTAG,
    KARFREITAG,
    OSTERSONNTAG,
    OSTERMONTAG,
    TAG_DER_ARBEIT,
    TAG_DER_BEFREIUNG,
    CHRISTI_HIMMELFAHRT,
    PFINGSTSONNTAG,
    PFINGSTMONTAG,
    FRONLEICHNAM,
    AUGSBURGER_FRIEDENSFEST,
    MARIAE_HIMMELFAHRT,
    WELTKINDERTAG,
    TAG_DER_DEUTSCHEN_EINHEIT,
    REFORMATIONSTAG,
    ALLERHEILIGEN,
    BUSS_UND_BETTAG,
    ERSTER_WEIHNACHTSTAG,
    ZWEITER_WEIHNACHTSTAG,
}

data class Feiertag(val datum: LocalDate, val art: FeiertagArt)

object Ostern {
    /**
     * Ostersonntag nach der Gauß'schen Osterformel in der ergänzten Form nach Lichtenberg
     * (gregorianischer Kalender, inkl. der Sonderregeln für den 25./26. April).
     */
    fun ostersonntag(jahr: Int): LocalDate {
        val k = jahr / 100
        val m = 15 + (3 * k + 3) / 4 - (8 * k + 13) / 25
        val s = 2 - (3 * k + 3) / 4
        val a = jahr % 19
        val d = (19 * a + m) % 30
        val r = (d + a / 11) / 29
        val og = 21 + d - r
        val sz = 7 - (jahr + jahr / 4 + s) % 7
        val oe = 7 - (og - sz) % 7
        val os = og + oe // Tag im März, Werte > 31 liegen im April
        return LocalDate.of(jahr, 3, 1).plusDays((os - 1).toLong())
    }
}

/**
 * Berechnet die gesetzlichen Feiertage je Bundesland. Feiertage werden nie gespeichert.
 * Stand der Rechtslage: 2026 (inkl. historischer Einführungsjahre ab 1995).
 */
class FeiertagsRechner(
    private val bundesland: Bundesland,
    private val regional: RegionaleFeiertage = RegionaleFeiertage(),
) {
    private val cache = ConcurrentHashMap<Int, Map<LocalDate, Feiertag>>()

    fun feiertage(jahr: Int): List<Feiertag> = jahresMap(jahr).values.sortedBy { it.datum }

    fun feiertag(datum: LocalDate): Feiertag? = jahresMap(datum.year)[datum]

    fun istFeiertag(datum: LocalDate): Boolean = feiertag(datum) != null

    private fun jahresMap(jahr: Int): Map<LocalDate, Feiertag> =
        cache.getOrPut(jahr) { berechne(jahr).associateBy { it.datum } }

    private fun berechne(jahr: Int): List<Feiertag> {
        val ostern = Ostern.ostersonntag(jahr)
        val bl = bundesland
        val liste = mutableListOf<Feiertag>()
        fun add(datum: LocalDate, art: FeiertagArt) = liste.add(Feiertag(datum, art))
        fun tag(monat: Int, tag: Int) = LocalDate.of(jahr, monat, tag)

        // Bundesweit
        add(tag(1, 1), FeiertagArt.NEUJAHR)
        add(ostern.minusDays(2), FeiertagArt.KARFREITAG)
        add(ostern.plusDays(1), FeiertagArt.OSTERMONTAG)
        add(tag(5, 1), FeiertagArt.TAG_DER_ARBEIT)
        add(ostern.plusDays(39), FeiertagArt.CHRISTI_HIMMELFAHRT)
        add(ostern.plusDays(50), FeiertagArt.PFINGSTMONTAG)
        add(tag(10, 3), FeiertagArt.TAG_DER_DEUTSCHEN_EINHEIT)
        add(tag(12, 25), FeiertagArt.ERSTER_WEIHNACHTSTAG)
        add(tag(12, 26), FeiertagArt.ZWEITER_WEIHNACHTSTAG)

        // Länderspezifisch
        if (bl in setOf(BADEN_WUERTTEMBERG, BAYERN, SACHSEN_ANHALT)) {
            add(tag(1, 6), FeiertagArt.HEILIGE_DREI_KOENIGE)
        }
        if ((bl == BERLIN && jahr >= 2019) || (bl == MECKLENBURG_VORPOMMERN && jahr >= 2023)) {
            add(tag(3, 8), FeiertagArt.FRAUENTAG)
        }
        if (bl == BRANDENBURG) {
            add(ostern, FeiertagArt.OSTERSONNTAG)
            add(ostern.plusDays(49), FeiertagArt.PFINGSTSONNTAG)
        }
        if (bl == BERLIN && (jahr == 2020 || jahr == 2025)) {
            // Einmalige Feiertage: 75. und 80. Jahrestag des Kriegsendes
            add(tag(5, 8), FeiertagArt.TAG_DER_BEFREIUNG)
        }
        val fronleichnamLaender = setOf(BADEN_WUERTTEMBERG, BAYERN, HESSEN, NORDRHEIN_WESTFALEN, RHEINLAND_PFALZ, SAARLAND)
        if (bl in fronleichnamLaender ||
            (regional.fronleichnamSachsenThueringen && (bl == SACHSEN || bl == THUERINGEN))
        ) {
            add(ostern.plusDays(60), FeiertagArt.FRONLEICHNAM)
        }
        if (bl == BAYERN && regional.augsburgerFriedensfest) {
            add(tag(8, 8), FeiertagArt.AUGSBURGER_FRIEDENSFEST)
        }
        if (bl == SAARLAND || (bl == BAYERN && regional.mariaeHimmelfahrtBayern)) {
            add(tag(8, 15), FeiertagArt.MARIAE_HIMMELFAHRT)
        }
        if (bl == THUERINGEN && jahr >= 2019) {
            add(tag(9, 20), FeiertagArt.WELTKINDERTAG)
        }
        val reformationstag = when {
            jahr == 2017 -> true // 500. Jahrestag, einmalig bundesweit
            bl in setOf(BRANDENBURG, MECKLENBURG_VORPOMMERN, SACHSEN, SACHSEN_ANHALT, THUERINGEN) -> true
            bl in setOf(BREMEN, HAMBURG, NIEDERSACHSEN, SCHLESWIG_HOLSTEIN) && jahr >= 2018 -> true
            else -> false
        }
        if (reformationstag) add(tag(10, 31), FeiertagArt.REFORMATIONSTAG)
        if (bl in setOf(BADEN_WUERTTEMBERG, BAYERN, NORDRHEIN_WESTFALEN, RHEINLAND_PFALZ, SAARLAND)) {
            add(tag(11, 1), FeiertagArt.ALLERHEILIGEN)
        }
        if (bl == SACHSEN) {
            add(bussUndBettag(jahr), FeiertagArt.BUSS_UND_BETTAG)
        }
        return liste
    }

    companion object {
        /** Buß- und Bettag: Mittwoch vor dem 23. November. */
        fun bussUndBettag(jahr: Int): LocalDate {
            var d = LocalDate.of(jahr, 11, 22)
            while (d.dayOfWeek != DayOfWeek.WEDNESDAY) d = d.minusDays(1)
            return d
        }
    }
}
