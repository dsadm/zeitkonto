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
import java.time.YearMonth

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

/** Wo an einem Tag gearbeitet wurde – Grundlage der Steuerübersicht. */
enum class Arbeitsort {
    /** Gestempelte Arbeit ohne Homeoffice-Kennzeichen → Fahrt zur ersten Tätigkeitsstätte. */
    BUERO,
    HOMEOFFICE,
    DIENSTREISE,

    /** Schulung ohne gestempelte Zeit und ohne Homeoffice – der Ort ist der App nicht bekannt. */
    SCHULUNG,
}

data class SteuerTag(
    val datum: LocalDate,
    val ort: Arbeitsort,
    /** Gestempelte Nettoarbeitszeit, bei Dienstreise/Schulung inkl. Gutschrift. */
    val arbeitszeit: Duration,
    val beginn: LocalTime?,
    val ende: LocalTime?,
    val notizen: List<String>,
)

data class SteuerUebersicht(
    val jahr: Int,
    /** Letzter berücksichtigter Tag (höchstens heute); `null`, wenn das Jahr noch nicht begonnen hat. */
    val stand: LocalDate?,
    val tage: List<SteuerTag>,
) {
    fun anzahl(ort: Arbeitsort): Int = tage.count { it.ort == ort }
}

/** Abschluss eines Monats: Saldo-Vortrag, Soll/Ist und Abwesenheiten bis höchstens heute. */
data class Monatsabschluss(
    val monat: YearMonth,
    /** Letzter berücksichtigter Tag; `null`, wenn kein Tag des Monats ab Stichtag bis heute liegt. */
    val stand: LocalDate?,
    val saldoVormonat: Duration,
    val soll: Duration,
    val ist: Duration,
    /** Abwesenheitstage je Typ (nur Tage mit Soll; halbe Tage zählen 0,5). */
    val abwesenheiten: Map<AbwesenheitsTyp, Double>,
    /** Homeoffice-Tage mit gestempelter Arbeit. */
    val homeofficeTage: Int,
    val tage: List<TagesAuswertung>,
) {
    val differenz: Duration get() = ist - soll
    val saldoEnde: Duration get() = saldoVormonat + differenz
}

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

    /**
     * Ordnet jedem Tag des Jahres bis [heute] höchstens einen Arbeitsort zu. Tage ohne Arbeit
     * (Urlaub, Krank, frei) fehlen. Vorrang: Dienstreise > Homeoffice > Büro > Schulung.
     */
    fun steuer(konto: Zeitkonto, buchungen: List<Zeitbuchung>, jahr: Int, heute: LocalDate): SteuerUebersicht {
        val von = LocalDate.of(jahr, 1, 1)
        val bis = minOf(LocalDate.of(jahr, 12, 31), heute)
        if (bis.isBefore(von)) return SteuerUebersicht(jahr, null, emptyList())
        val tage = tage(konto, buchungen, von, bis).mapNotNull { a ->
            val gearbeitet = a.arbeitszeit > Duration.ZERO
            val ort = when {
                a.abwesenheit == AbwesenheitsTyp.DIENSTREISE -> Arbeitsort.DIENSTREISE
                a.homeoffice && (gearbeitet || a.abwesenheit == AbwesenheitsTyp.SCHULUNG) -> Arbeitsort.HOMEOFFICE
                gearbeitet -> Arbeitsort.BUERO
                a.abwesenheit == AbwesenheitsTyp.SCHULUNG -> Arbeitsort.SCHULUNG
                else -> return@mapNotNull null
            }
            val zeit = when (a.abwesenheit) {
                AbwesenheitsTyp.DIENSTREISE, AbwesenheitsTyp.SCHULUNG -> a.ist
                else -> a.arbeitszeit
            }
            SteuerTag(a.datum, ort, zeit, a.beginn, a.ende, a.notizen)
        }
        return SteuerUebersicht(jahr, bis, tage)
    }

    fun monatsabschluss(konto: Zeitkonto, buchungen: List<Zeitbuchung>, monat: YearMonth, heute: LocalDate): Monatsabschluss {
        val erster = monat.atDay(1)
        val von = maxOf(erster, konto.einstellungen.stichtag)
        val bis = minOf(monat.atEndOfMonth(), heute)
        // Zukünftige Monate: Vortrag = heutiger Stand (künftige Tage ohne Buchung wären sonst Minus)
        val vortrag = konto.saldo(minOf(erster.minusDays(1), heute)).saldo
        if (bis.isBefore(von)) {
            return Monatsabschluss(monat, null, vortrag, Duration.ZERO, Duration.ZERO, emptyMap(), 0, emptyList())
        }
        val ergebnisse = konto.tage(von, bis)
        val abwesenheiten = ergebnisse
            .filter { it.abwesenheit != null && it.soll.arbeitstag }
            .groupBy { it.abwesenheit!!.typ }
            .mapValues { (_, l) -> l.sumOf { if (it.soll.halberTag) 0.5 else it.abwesenheit!!.umfang.faktor } }
            .toSortedMap(compareBy { it.vorrang })
        return Monatsabschluss(
            monat = monat,
            stand = bis,
            saldoVormonat = vortrag,
            soll = ergebnisse.fold(Duration.ZERO) { s, t -> s + t.soll.soll },
            ist = ergebnisse.fold(Duration.ZERO) { s, t -> s + t.ist },
            abwesenheiten = abwesenheiten,
            homeofficeTage = ergebnisse.count { it.homeoffice && it.arbeitszeit.netto > Duration.ZERO },
            tage = tage(konto, buchungen, von, bis),
        )
    }
}
