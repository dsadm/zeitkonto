package de.dsadm.zeitkonto.ui.common

import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Tage, die noch offen sind und deren Minus deshalb keine Wertung ist: der Tag des Tagesstands
 * (heute oder – bei einer Nachtschicht – der Tag der Schicht) und, während diese Schicht noch läuft,
 * auch der neue, noch nicht begonnene Kalendertag.
 */
fun Zeitkonto.laufendeTage(jetzt: Instant, zone: ZoneId): Set<LocalDate> {
    val stand = heute(jetzt, zone)
    if (!stand.laeuftNoch) return emptySet()
    val kalendertag = jetzt.atZone(zone).toLocalDate()
    return if (stand.datum != kalendertag && buchungen(kalendertag).isEmpty()) setOf(stand.datum, kalendertag) else setOf(stand.datum)
}
