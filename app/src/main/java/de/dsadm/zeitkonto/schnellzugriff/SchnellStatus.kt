package de.dsadm.zeitkonto.schnellzugriff

import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.Stempeln
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Was Widget und Schnelleinstellungs-Kachel anzeigen. Bewusst nur Werte, die zwischen zwei
 * Aktualisierungen nicht veralten (Beginnzeiten, voraussichtliches Gehen, Saldo bis gestern);
 * die Ist-Zeit von heute trägt ihren Stand mit.
 */
data class SchnellStatus(
    /** `false`, solange der Einrichtungsassistent nicht abgeschlossen ist. */
    val eingerichtet: Boolean,
    val status: StempelStatus = StempelStatus.NICHT_ANWESEND,
    /** Beginn der laufenden Arbeit bzw. der laufenden Pause. */
    val seit: LocalTime? = null,
    val istHeute: Duration = Duration.ZERO,
    val sollHeute: Duration = Duration.ZERO,
    val gehenUm: LocalTime? = null,
    val saldoVortag: Duration = Duration.ZERO,
    /** Offene Buchung von einem Vortag: Stempeln ist dann nur in der App sinnvoll (Ende eintragen). */
    val vergessen: Boolean = false,
    /** Zeitpunkt der Berechnung (für „Stand“). */
    val stand: LocalTime = LocalTime.MIDNIGHT,
) {
    /** Direktes Stempeln ist möglich (sonst führt jeder Tipp in die App). */
    val stempelnMoeglich: Boolean get() = eingerichtet && !vergessen
    val anwesend: Boolean get() = status != StempelStatus.NICHT_ANWESEND
}

object SchnellStatusRechner {
    fun berechne(daten: KontoDaten?, jetzt: Instant, zone: ZoneId): SchnellStatus {
        val standZeit = jetzt.atZone(zone).toLocalTime()
        if (daten == null) return SchnellStatus(eingerichtet = false, stand = standZeit)
        val heute = jetzt.atZone(zone).toLocalDate()
        val konto = Zeitkonto(daten)
        val tag = konto.tag(heute, jetzt)
        val status = Stempeln.status(daten.buchungen)
        val offen = daten.buchungen.filter { it.offen }
        val laufend = when (status) {
            StempelStatus.IN_PAUSE -> offen.filter { it.typ == BuchungsTyp.PAUSE }
            StempelStatus.ARBEITET -> offen.filter { it.typ == BuchungsTyp.ARBEIT }
            StempelStatus.NICHT_ANWESEND -> emptyList()
        }.maxByOrNull { it.beginn }
        val heutigeBuchungen = daten.buchungen.filter { it.datum == heute }
        val restSoll = (tag.soll.soll - tag.gutschrift).coerceAtLeast(Duration.ZERO)
        val gehen = Stempeln.voraussichtlichesGehen(jetzt, zone, heutigeBuchungen, restSoll, daten.einstellungen.pausenRegel)
        return SchnellStatus(
            eingerichtet = true,
            status = status,
            seit = laufend?.beginn?.atZone(zone)?.toLocalTime(),
            istHeute = tag.ist,
            sollHeute = tag.soll.soll,
            gehenUm = gehen?.toLocalTime(),
            saldoVortag = konto.saldo(heute.minusDays(1)).saldo,
            vergessen = Stempeln.vergesseneBuchungen(daten.buchungen, heute).isNotEmpty(),
            stand = standZeit,
        )
    }
}
