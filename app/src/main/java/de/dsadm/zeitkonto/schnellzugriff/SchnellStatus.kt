package de.dsadm.zeitkonto.schnellzugriff

import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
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
        val konto = Zeitkonto(daten)
        val heute = konto.heute(jetzt, zone)
        return SchnellStatus(
            eingerichtet = true,
            status = heute.status,
            seit = heute.seit?.atZone(zone)?.toLocalTime(),
            istHeute = heute.tag.ist,
            sollHeute = heute.tag.soll.soll,
            gehenUm = heute.gehenUm?.toLocalTime(),
            saldoVortag = konto.saldo(heute.datum.minusDays(1)).saldo,
            vergessen = heute.vergessen,
            stand = standZeit,
        )
    }
}
