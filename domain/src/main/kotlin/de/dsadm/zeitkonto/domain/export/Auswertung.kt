package de.dsadm.zeitkonto.domain.export

import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** Ein Tag mit Homeoffice-Kennzeichen (für den Nachweis gegenüber dem Finanzamt). */
data class HomeofficeTag(
    val datum: LocalDate,
    /** Nettoarbeitszeit des Tages (gestempelt). */
    val arbeitszeit: Duration,
    /** Gewertete Abwesenheit, falls an dem Tag zusätzlich eingetragen. */
    val abwesenheit: AbwesenheitsTyp?,
)

/** Auswertung eines Tages für den Arbeitszeit-Export. */
data class TagesAuswertung(
    val datum: LocalDate,
    val soll: Duration,
    val ist: Duration,
    val saldo: Duration,
    /** Erster Beginn und letztes Ende der Arbeitsbuchungen (Ortszeit der Buchung). */
    val beginn: LocalTime?,
    val ende: LocalTime?,
    /** Gesamtpause inkl. Unterbrechungen und automatischem Abzug. */
    val pause: Duration,
    val arbeitszeit: Duration,
    val abwesenheit: AbwesenheitsTyp?,
    val abwesenheitUmfang: Umfang?,
    val feiertag: FeiertagArt?,
    val homeoffice: Boolean,
    val notizen: List<String>,
)

/** Reine Auswertungen als Grundlage für CSV/PDF-Exporte. */
object Auswertung {

    fun homeofficeTage(konto: Zeitkonto, jahr: Int): List<HomeofficeTag> =
        konto.tage(LocalDate.of(jahr, 1, 1), LocalDate.of(jahr, 12, 31))
            .filter { it.homeoffice }
            .map { HomeofficeTag(it.datum, it.arbeitszeit.netto, it.abwesenheit?.typ) }

    fun tage(konto: Zeitkonto, buchungen: List<Zeitbuchung>, von: LocalDate, bis: LocalDate): List<TagesAuswertung> {
        val jeTag = buchungen.groupBy { it.datum }
        return konto.tage(von, bis).map { t ->
            val b = jeTag[t.datum].orEmpty()
            val arbeit = b.filter { it.typ == BuchungsTyp.ARBEIT }
            val az = t.arbeitszeit
            TagesAuswertung(
                datum = t.datum,
                soll = t.soll.soll,
                ist = t.ist,
                saldo = t.saldo,
                beginn = arbeit.minByOrNull { it.beginn }?.beginnZoned?.toLocalTime(),
                ende = arbeit.mapNotNull { it.endeZoned }.maxByOrNull { it.toInstant() }?.toLocalTime(),
                pause = az.pauseGesamt + az.unterbrechungen,
                arbeitszeit = az.netto,
                abwesenheit = t.abwesenheit?.typ,
                abwesenheitUmfang = t.abwesenheit?.umfang,
                feiertag = t.soll.feiertag?.art,
                homeoffice = t.homeoffice,
                notizen = (b.mapNotNull { it.notiz } + listOfNotNull(t.abwesenheit?.notiz)).filter { it.isNotBlank() },
            )
        }
    }
}
