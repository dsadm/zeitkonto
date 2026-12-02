package de.dsadm.zeitkonto.domain.export

import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.domain.rechner.Zeitraum
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/** Ein Tag mit Homeoffice-Kennzeichen (für den Nachweis gegenüber dem Finanzamt). */
data class HomeofficeTag(
    val datum: LocalDate,
    /** Nettoarbeitszeit des Tages (gestempelt). */
    val arbeitszeit: Duration,
    /** Gewertete Abwesenheit, falls an dem Tag zusätzlich eingetragen. */
    val abwesenheit: AbwesenheitsTyp?,
    /** Abwesenheit der anderen Tageshälfte. */
    val zweiteAbwesenheit: AbwesenheitsTyp? = null,
) {
    /** Gewertete Abwesenheiten, jede Art einmal. */
    val abwesenheiten: List<AbwesenheitsTyp> get() = listOfNotNull(abwesenheit, zweiteAbwesenheit).distinct()
}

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
    /** Abwesenheit der zweiten Tageshälfte, wenn die mit Vorrang nur halb ist (z. B. halb krank, halb Urlaub). */
    val zweiteAbwesenheit: AbwesenheitsTyp? = null,
    /** Gutschrift aus Dienstreise/Schulung (alle Hälften), die als Arbeitszeit zählt. */
    val arbeitszeitGutschrift: Duration = Duration.ZERO,
) {
    /** Alle gewerteten Abwesenheiten des Tages, mit Vorrang zuerst. */
    val abwesenheiten: List<AbwesenheitsTyp> get() = listOfNotNull(abwesenheit, zweiteAbwesenheit)
}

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

/**
 * Reine Auswertungen als Grundlage für CSV/PDF-Exporte. Gewertet wird wie im Zeitkonto
 * ([Zeitkonto.zeitraum]): höchstens bis heute, heute live bis jetzt.
 */
object Auswertung {

    /**
     * Homeoffice-Tage des Jahres bis heute (auch vor dem Stichtag): genau die Tage, die [steuer] als
     * [Arbeitsort.HOMEOFFICE] wertet ([arbeitsort]), mit derselben Zeit. Ein Kranktag mit Homeoffice-Kennzeichen
     * zählt nicht, ein Dienstreisetag zählt als Dienstreise.
     */
    fun homeofficeTage(konto: Zeitkonto, jahr: Int, jetzt: Instant, zone: ZoneId): List<HomeofficeTag> =
        tage(konto, jahr(konto, jahr, jetzt, zone))
            .filter { arbeitsort(it) == Arbeitsort.HOMEOFFICE }
            .map { HomeofficeTag(it.datum, steuerZeit(it), it.abwesenheit, it.zweiteAbwesenheit) }

    /**
     * Arbeitsort eines Tages für Steuer, Homeoffice-Nachweis und Monatsabschluss; `null` an Tagen ohne Arbeit
     * (Urlaub, Krank, frei). Vorrang: Dienstreise > Homeoffice > Büro > Schulung.
     */
    fun arbeitsort(a: TagesAuswertung): Arbeitsort? {
        val gearbeitet = a.arbeitszeit > Duration.ZERO
        // Beide Tageshälften zählen: eine halbe Dienstreise neben halbem Urlaub ist ein Dienstreisetag
        val typen = a.abwesenheiten
        return when {
            AbwesenheitsTyp.DIENSTREISE in typen -> Arbeitsort.DIENSTREISE
            a.homeoffice && (gearbeitet || AbwesenheitsTyp.SCHULUNG in typen) -> Arbeitsort.HOMEOFFICE
            gearbeitet -> Arbeitsort.BUERO
            AbwesenheitsTyp.SCHULUNG in typen -> Arbeitsort.SCHULUNG
            else -> null
        }
    }

    /** Zeit eines Tages in Steuer und Homeoffice-Nachweis: gestempelte Arbeit plus Gutschrift aus Dienstreise/Schulung. */
    private fun steuerZeit(a: TagesAuswertung): Duration = a.arbeitszeit + a.arbeitszeitGutschrift

    fun tage(konto: Zeitkonto, zeitraum: Zeitraum): List<TagesAuswertung> = zeitraum.tage.map { t ->
        val b = konto.buchungen(t.datum)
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
            notizen = (b.mapNotNull { it.notiz } + t.anteile.mapNotNull { it.abwesenheit.notiz }).filter { it.isNotBlank() },
            zweiteAbwesenheit = t.anteile.getOrNull(1)?.abwesenheit?.typ,
            arbeitszeitGutschrift = t.anteile
                .filter { it.abwesenheit.typ.wirkung == AbwesenheitsTyp.Wirkung.ARBEITSZEIT }
                .fold(Duration.ZERO) { s, a -> s + a.gutschrift },
        )
    }

    /** Ordnet jedem Tag des Jahres bis heute höchstens einen Arbeitsort zu (auch vor dem Stichtag), siehe [arbeitsort]. */
    fun steuer(konto: Zeitkonto, jahr: Int, jetzt: Instant, zone: ZoneId): SteuerUebersicht {
        val zeitraum = jahr(konto, jahr, jetzt, zone)
        val stand = zeitraum.bis ?: return SteuerUebersicht(jahr, null, emptyList())
        val tage = tage(konto, zeitraum).mapNotNull { a ->
            val ort = arbeitsort(a) ?: return@mapNotNull null
            SteuerTag(a.datum, ort, steuerZeit(a), a.beginn, a.ende, a.notizen)
        }
        return SteuerUebersicht(jahr, stand, tage)
    }

    fun monatsabschluss(konto: Zeitkonto, monat: YearMonth, jetzt: Instant, zone: ZoneId): Monatsabschluss {
        val erster = monat.atDay(1)
        val heute = jetzt.atZone(zone).toLocalDate()
        // Zukünftige Monate: Vortrag = heutiger Stand (künftige Tage ohne Buchung wären sonst Minus)
        val vortrag = if (erster.isAfter(heute)) konto.saldoJetzt(jetzt, zone).saldo else konto.saldo(erster.minusDays(1)).saldo
        val zeitraum = konto.zeitraum(erster, monat.atEndOfMonth(), jetzt, zone)
        val tage = tage(konto, zeitraum)
        // Je Art summiert; ein halb kranker, halb freier Tag zählt je 0,5
        val abwesenheiten = zeitraum.tage
            .filter { it.soll.arbeitstag }
            .flatMap { it.tageJeTyp.entries }
            .groupBy({ it.key }, { it.value })
            .mapValues { (_, l) -> l.sum() }
            .toSortedMap(compareBy { it.vorrang })
        return Monatsabschluss(
            monat = monat,
            stand = zeitraum.bis,
            saldoVormonat = vortrag,
            soll = zeitraum.soll,
            ist = zeitraum.ist,
            abwesenheiten = abwesenheiten,
            homeofficeTage = tage.count { arbeitsort(it) == Arbeitsort.HOMEOFFICE },
            tage = tage,
        )
    }

    private fun jahr(konto: Zeitkonto, jahr: Int, jetzt: Instant, zone: ZoneId) =
        konto.zeitraum(LocalDate.of(jahr, 1, 1), LocalDate.of(jahr, 12, 31), jetzt, zone, abStichtag = false)
}
