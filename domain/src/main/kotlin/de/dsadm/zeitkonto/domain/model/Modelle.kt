package de.dsadm.zeitkonto.domain.model

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Eine Zeitbuchung (Arbeitsintervall oder Pause). Zeitpunkte werden als UTC-Instant
 * mit der Zeitzone gespeichert, in der gestempelt wurde. Eine Buchung gehört zu dem Tag,
 * an dem sie beginnt. [ende] ist `null`, solange die Buchung offen ist.
 */
data class Zeitbuchung(
    val id: String,
    val beginn: Instant,
    val ende: Instant?,
    val zeitzone: ZoneId,
    val typ: BuchungsTyp,
    val notiz: String? = null,
) {
    val beginnZoned: ZonedDateTime get() = beginn.atZone(zeitzone)
    val endeZoned: ZonedDateTime? get() = ende?.atZone(zeitzone)
    val datum: LocalDate get() = beginnZoned.toLocalDate()
    val offen: Boolean get() = ende == null
}

data class Abwesenheit(
    val id: String,
    val datum: LocalDate,
    val typ: AbwesenheitsTyp,
    val umfang: Umfang = Umfang.GANZ,
    /** Nur für Dienstreise/Schulung: erfasste Stunden. `null` = Tagessoll. */
    val stunden: Duration? = null,
    val notiz: String? = null,
    /** Gemeinsame Kennung aller Tage, die als ein Zeitraum eingetragen wurden. */
    val blockId: String? = null,
)

data class Tagesinfo(
    val id: String,
    val datum: LocalDate,
    val homeoffice: Boolean,
)

/** Historisiertes Arbeitszeitmodell, gültig ab [gueltigAb] bis zum nächsten Modell. */
data class Arbeitszeitmodell(
    val id: String,
    val gueltigAb: LocalDate,
    val stundenJeWochentag: Map<DayOfWeek, Duration>,
) {
    fun stunden(tag: DayOfWeek): Duration = stundenJeWochentag[tag] ?: Duration.ZERO

    val wochenstunden: Duration
        get() = DayOfWeek.entries.fold(Duration.ZERO) { acc, d -> acc + stunden(d) }

    val arbeitstage: Set<DayOfWeek>
        get() = DayOfWeek.entries.filter { stunden(it) > Duration.ZERO }.toSet()

    /** Durchschnittliches Tagessoll (Wochenstunden / Anzahl Arbeitstage). */
    val durchschnittTagessoll: Duration
        get() = if (arbeitstage.isEmpty()) Duration.ZERO else wochenstunden.dividedBy(arbeitstage.size.toLong())

    companion object {
        /** Gleichmäßige Verteilung der Wochenstunden auf die Arbeitstage. */
        fun gleichverteilt(
            id: String,
            gueltigAb: LocalDate,
            wochenstunden: Duration,
            arbeitstage: Set<DayOfWeek>,
        ): Arbeitszeitmodell {
            val proTag = if (arbeitstage.isEmpty()) Duration.ZERO else wochenstunden.dividedBy(arbeitstage.size.toLong())
            return Arbeitszeitmodell(id, gueltigAb, arbeitstage.associateWith { proTag })
        }
    }
}

/**
 * Jahresbezogene Urlaubskonfiguration. `null`-Werte bedeuten „berechnen“.
 */
data class Jahreskonfig(
    val jahr: Int,
    /** Manuell gesetzter Anspruch; `null` = aus Einstellungen bzw. anteilig berechnet. */
    val urlaubsanspruch: Double? = null,
    /** Manuell gesetzter Übertrag; `null` = aus dem Vorjahr berechnet. */
    val uebertragVorjahr: Double? = null,
    /** Vor dem Stichtag bereits genommener Urlaub in diesem Jahr (Einstieg). */
    val bereitsGenommen: Double = 0.0,
)

/** Stufe der Pausenregel: Bei Arbeitszeit von mehr als [abMehrAls] mindestens [mindestpause]. */
data class PausenStufe(val abMehrAls: Duration, val mindestpause: Duration)

data class PausenRegel(
    val aktiv: Boolean = true,
    val stufen: List<PausenStufe> = ARBZG,
) {
    companion object {
        /** § 4 ArbZG. */
        val ARBZG = listOf(
            PausenStufe(Duration.ofHours(6), Duration.ofMinutes(30)),
            PausenStufe(Duration.ofHours(9), Duration.ofMinutes(45)),
        )
    }
}

/** Optional abschaltbare regionale Feiertage, die nicht landesweit gelten. */
data class RegionaleFeiertage(
    /** Bayern: in Gemeinden mit überwiegend katholischer Bevölkerung (Mehrheit der Gemeinden). */
    val mariaeHimmelfahrtBayern: Boolean = true,
    /** Bayern: nur Stadt Augsburg. */
    val augsburgerFriedensfest: Boolean = false,
    /** Sachsen/Thüringen: nur in einzelnen Gemeinden. */
    val fronleichnamSachsenThueringen: Boolean = false,
)

/**
 * Alle fachlichen Einstellungen. Die Fachlogik liest ausschließlich hieraus;
 * die Default-Werte sind die Werte des Autors.
 */
data class Einstellungen(
    val bundesland: Bundesland = Bundesland.BADEN_WUERTTEMBERG,
    val regionaleFeiertage: RegionaleFeiertage = RegionaleFeiertage(),
    val sondertagregel: Sondertagregel = Sondertagregel.HALBER_TAG,
    val pausenRegel: PausenRegel = PausenRegel(),
    /** Warnschwelle für die tägliche Arbeitszeit. */
    val maxTagesarbeitszeit: Duration = Duration.ofHours(10),
    /** Optionale Obergrenze für das Zeitkonto (nur Warnung, keine Kappung). */
    val saldoObergrenze: Duration? = null,
    /** Saldo zu Beginn des [stichtag]. */
    val startsaldo: Duration = Duration.ZERO,
    /** Ab diesem Tag wird gerechnet (Einstieg in die App). */
    val stichtag: LocalDate,
    /** Jährlicher Urlaubsanspruch in Arbeitstagen. */
    val urlaubsanspruchJahr: Double = 30.0,
    /** Eintrittsdatum beim Arbeitgeber, für anteiligen Urlaub; `null` = schon länger beschäftigt. */
    val eintrittsdatum: LocalDate? = null,
    /** Bis zu diesem Tag im Folgejahr muss übertragener Resturlaub genommen sein. */
    val verfallResturlaub: MonthDay = MonthDay.of(3, 31),
    /** Ab wie vielen Tagen vor dem Verfall ein Hinweis erscheint. */
    val verfallHinweisVorlaufTage: Int = 42,
)
