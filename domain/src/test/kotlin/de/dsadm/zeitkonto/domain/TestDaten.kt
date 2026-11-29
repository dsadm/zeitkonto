package de.dsadm.zeitkonto.domain

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

object TestDaten {
    val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
    private val zaehler = AtomicInteger()
    fun id() = "id-${zaehler.incrementAndGet()}"

    val MO_FR = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    fun modell(ab: LocalDate, wochenstunden: Long = 40, tage: Set<DayOfWeek> = MO_FR) =
        Arbeitszeitmodell.gleichverteilt(id(), ab, Duration.ofHours(wochenstunden), tage)

    fun einstellungen(stichtag: LocalDate = LocalDate.of(2026, 1, 1)) = Einstellungen(stichtag = stichtag)

    fun d(text: String): LocalDate = LocalDate.parse(text)
    fun h(stunden: Long, minuten: Long = 0): Duration = Duration.ofHours(stunden).plusMinutes(minuten)

    fun buchung(
        datum: LocalDate,
        von: String,
        bis: String?,
        typ: BuchungsTyp = BuchungsTyp.ARBEIT,
        zone: ZoneId = BERLIN,
    ): Zeitbuchung {
        val beginn = datum.atTime(LocalTime.parse(von)).atZone(zone).toInstant()
        val ende = bis?.let {
            val t = LocalTime.parse(it)
            val endDatum = if (t.isBefore(LocalTime.parse(von))) datum.plusDays(1) else datum
            endDatum.atTime(t).atZone(zone).toInstant()
        }
        return Zeitbuchung(id(), beginn, ende, zone, typ)
    }

    fun abwesenheit(datum: LocalDate, typ: AbwesenheitsTyp, umfang: Umfang = Umfang.GANZ, stunden: Duration? = null) =
        Abwesenheit(id(), datum, typ, umfang, stunden)
}
