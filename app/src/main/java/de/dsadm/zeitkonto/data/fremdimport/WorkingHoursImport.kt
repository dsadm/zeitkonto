package de.dsadm.zeitkonto.data.fremdimport

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import de.dsadm.zeitkonto.data.backup.SicherungsAnlass
import de.dsadm.zeitkonto.data.backup.SicherungsDienst
import de.dsadm.zeitkonto.data.backup.lesenBegrenzt
import de.dsadm.zeitkonto.data.db.ZeitbuchungEntity
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/*
 * Übernahme von Arbeitszeiten aus der App „WorkingHours“ (JSON-Export). Anders als die
 * Wiederherstellung ersetzt der Import nichts: Buchungen werden nur ergänzt. Bereits vorhandene
 * (gleicher Beginn, gleiches Ende) und sich überschneidende Buchungen werden übersprungen, daher
 * ist ein erneuter Import derselben Datei unschädlich.
 */

@Serializable
data class WhDatei(
    val quelle: String? = null,
    val exportiert: String? = null,
    val zeitbuchungen: List<WhBuchung> = emptyList(),
)

@Serializable
data class WhBuchung(
    val datum: String,
    val beginn: String,
    val ende: String? = null,
    val typ: String = "ARBEIT",
    val notiz: String? = null,
)

data class ImportBuchung(
    val datum: LocalDate,
    val beginn: Instant,
    val ende: Instant,
    val typ: BuchungsTyp,
    val notiz: String?,
)

data class ImportPlan(
    val quelle: String?,
    /** Werden übernommen. */
    val neu: List<ImportBuchung>,
    /** Exakt so schon vorhanden. */
    val vorhanden: Int,
    /** Tage, an denen eine Buchung mit einer vorhandenen kollidiert. */
    val ueberschneidungen: List<LocalDate>,
    /** Unlesbare Einträge (Datum/Uhrzeit/Typ ungültig, ohne Ende, Dauer null). */
    val ungueltig: Int,
    /** Ende vor Beginn → als Arbeit über Mitternacht übernommen. */
    val ueberMitternacht: Int,
    val stichtag: LocalDate?,
) {
    val von: LocalDate? get() = neu.minOfOrNull { it.datum }
    val bis: LocalDate? get() = neu.maxOfOrNull { it.datum }
    val vorStichtag: Int get() = stichtag?.let { s -> neu.count { it.datum < s } } ?: 0
}

object WorkingHoursFormat {
    private const val BOM = 0xFEFF.toChar()
    private val json = Json { ignoreUnknownKeys = true }

    fun lesen(inhalt: ByteArray): WhDatei =
        json.decodeFromString(WhDatei.serializer(), inhalt.toString(Charsets.UTF_8).trimStart(BOM))

    /**
     * Wandelt die Einträge (lokale Uhrzeiten in [zone]) in Zeitpunkte und gleicht sie mit den
     * [bestehenden] Buchungen ab. Offene Buchungen gelten bis [jetzt].
     */
    fun planen(
        datei: WhDatei,
        bestehende: List<ZeitbuchungEntity>,
        zone: ZoneId,
        jetzt: Instant,
        stichtag: LocalDate?,
    ): ImportPlan {
        var ungueltig = 0
        var mitternacht = 0
        val kandidaten = datei.zeitbuchungen.mapNotNull { b ->
            val umgewandelt = runCatching {
                val tag = LocalDate.parse(b.datum.trim())
                val von = LocalTime.parse(b.beginn.trim())
                val bis = LocalTime.parse(b.ende!!.trim())
                val typ = BuchungsTyp.valueOf(b.typ.trim().uppercase())
                require(von != bis)
                val endeTag = if (bis < von) tag.plusDays(1) else tag
                val e = ImportBuchung(
                    datum = tag,
                    beginn = tag.atTime(von).atZone(zone).toInstant(),
                    ende = endeTag.atTime(bis).atZone(zone).toInstant(),
                    typ = typ,
                    notiz = b.notiz?.trim()?.takeIf { it.isNotEmpty() },
                )
                require(e.ende > e.beginn)
                e to (bis < von)
            }.getOrNull()
            if (umgewandelt == null) ungueltig++ else if (umgewandelt.second) mitternacht++
            umgewandelt?.first
        }.sortedBy { it.beginn }

        val belegt = bestehende.filter { it.deletedAt == null }
            .map { Belegt(it.beginn, it.ende ?: jetzt, it.typ) }
            .toMutableList()
        val neu = mutableListOf<ImportBuchung>()
        var vorhanden = 0
        val kollisionen = sortedSetOf<LocalDate>()
        for (k in kandidaten) {
            val gleicherTyp = belegt.filter { it.typ == k.typ }
            when {
                gleicherTyp.any { it.beginn == k.beginn && it.ende == k.ende } -> vorhanden++
                // Pausen liegen innerhalb von Arbeit, daher nur gleiche Typen vergleichen
                gleicherTyp.any { it.beginn < k.ende && k.beginn < it.ende } -> kollisionen += k.datum
                else -> {
                    neu += k
                    belegt += Belegt(k.beginn, k.ende, k.typ)
                }
            }
        }
        return ImportPlan(datei.quelle, neu, vorhanden, kollisionen.toList(), ungueltig, mitternacht, stichtag)
    }

    private data class Belegt(val beginn: Instant, val ende: Instant, val typ: BuchungsTyp)
}

@Singleton
class WorkingHoursImport @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: ZeitkontoDatabase,
    private val sicherung: SicherungsDienst,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) {
    suspend fun lesen(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { it.lesenBegrenzt() }
            ?: throw IOException("Datei konnte nicht gelesen werden")
    }

    /** Plant den Import gegen den aktuellen Datenbestand, ohne etwas zu ändern. */
    suspend fun vorschau(inhalt: ByteArray): ImportPlan {
        val datei = WorkingHoursFormat.lesen(inhalt)
        return planen(datei)
    }

    private suspend fun planen(datei: WhDatei) = WorkingHoursFormat.planen(
        datei,
        db.zeitbuchungDao().alleRoh(),
        zeit.zone(),
        zeit.jetzt(),
        db.einstellungenDao().lade()?.stichtag,
    )

    /**
     * Sichert den aktuellen Stand (lokal und – falls eingerichtet – am Ziel) und übernimmt dann die
     * neuen Buchungen. Der Abgleich wird in der Transaktion wiederholt, damit inzwischen erfasste
     * Buchungen berücksichtigt sind. @return Anzahl übernommener Buchungen
     */
    suspend fun importieren(inhalt: ByteArray): Int {
        val datei = WorkingHoursFormat.lesen(inhalt)
        sicherung.sicherheitskopie()
        sicherung.sichern(SicherungsAnlass.VOR_WIEDERHERSTELLUNG)
        val jetzt = zeit.jetzt()
        val zone = zeit.zone().id
        return db.withTransaction {
            val plan = planen(datei)
            db.zeitbuchungDao().einfuegen(
                plan.neu.map { ZeitbuchungEntity(ids.neu(), it.beginn, it.ende, zone, it.typ, it.notiz, jetzt, jetzt) },
            )
            plan.neu.size
        }
    }
}
