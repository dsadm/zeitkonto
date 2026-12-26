package de.dsadm.zeitkonto.data.backup

import de.dsadm.zeitkonto.data.db.AbwesenheitEntity
import de.dsadm.zeitkonto.data.db.ArbeitszeitmodellEntity
import de.dsadm.zeitkonto.data.db.EinstellungenEntity
import de.dsadm.zeitkonto.data.db.JahreskonfigEntity
import de.dsadm.zeitkonto.data.db.TagesinfoEntity
import de.dsadm.zeitkonto.data.db.ZeitbuchungEntity
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.domain.model.Umfang
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId

/*
 * Backup-Datei (JSON). Bewusst eigene DTOs statt der Room-Entities, damit sich das Dateiformat
 * unabhängig von der Datenbank entwickeln kann. Zeitpunkte als ISO-8601-UTC, Datumswerte als
 * ISO-Datum, Enums als Name. Enthält auch gelöschte Datensätze (Soft-Delete), damit eine
 * Wiederherstellung den exakten Stand ergibt.
 */

@Serializable
data class BackupDatei(
    val schemaVersion: Int,
    val appVersion: String,
    /** Zeitpunkt der Erstellung (UTC, ISO-8601). */
    val erstelltAm: String,
    /** Zufällige, app-eigene Geräte-ID (keine Hardware-Kennung). */
    val geraetId: String,
    val geraetName: String,
    val daten: BackupDaten,
)

@Serializable
data class BackupDaten(
    val zeitbuchungen: List<ZeitbuchungDto> = emptyList(),
    val abwesenheiten: List<AbwesenheitDto> = emptyList(),
    val tagesinfos: List<TagesinfoDto> = emptyList(),
    val arbeitszeitmodelle: List<ArbeitszeitmodellDto> = emptyList(),
    val jahreskonfigs: List<JahreskonfigDto> = emptyList(),
    val einstellungen: EinstellungenDto? = null,
    val appEinstellungen: AppEinstellungenDto = AppEinstellungenDto(),
)

@Serializable
data class Zeitstempel(val createdAt: String, val updatedAt: String, val deletedAt: String? = null)

@Serializable
data class ZeitbuchungDto(
    val id: String,
    val beginn: String,
    val ende: String? = null,
    val zeitzone: String,
    val typ: String,
    val notiz: String? = null,
    val zeit: Zeitstempel,
)

@Serializable
data class AbwesenheitDto(
    val id: String,
    val datum: String,
    val typ: String,
    val umfang: String,
    val stundenMinuten: Long? = null,
    val notiz: String? = null,
    val blockId: String? = null,
    val zeit: Zeitstempel,
)

@Serializable
data class TagesinfoDto(val id: String, val datum: String, val homeoffice: Boolean, val zeit: Zeitstempel)

@Serializable
data class ArbeitszeitmodellDto(
    val id: String,
    val gueltigAb: String,
    /** Minuten je Wochentag, Mo bis So. */
    val minutenJeWochentag: List<Long>,
    val zeit: Zeitstempel,
)

@Serializable
data class JahreskonfigDto(
    val id: String,
    val jahr: Int,
    val urlaubsanspruch: Double? = null,
    val uebertragVorjahr: Double? = null,
    val bereitsGenommen: Double = 0.0,
    val zeit: Zeitstempel,
)

@Serializable
data class EinstellungenDto(
    val bundesland: String,
    val mariaeHimmelfahrtBayern: Boolean,
    val augsburgerFriedensfest: Boolean,
    val fronleichnamSachsenThueringen: Boolean,
    val sondertagregel: String,
    val pausenautomatik: Boolean,
    val pause1AbMinuten: Long,
    val pause1Minuten: Long,
    val pause2AbMinuten: Long,
    val pause2Minuten: Long,
    val maxTagesarbeitszeitMinuten: Long,
    val saldoObergrenzeMinuten: Long? = null,
    val startsaldoMinuten: Long,
    val stichtag: String,
    val urlaubsanspruchJahr: Double,
    val eintrittsdatum: String? = null,
    val verfallMonat: Int,
    val verfallTag: Int,
    val verfallHinweisVorlaufTage: Int,
    val zeit: Zeitstempel,
)

/** Übertragbare App-Einstellungen; gerätespezifische Werte (Sicherungsziel, Zugangsdaten) fehlen bewusst. */
@Serializable
data class AppEinstellungenDto(
    /** Nicht mehr verwendet (die Erinnerung richtet sich nach dem Kommen); bleibt für ältere Versionen lesbar. */
    val erinnerungMinuteDesTages: Int = 20 * 60,
    val erinnerungAktiv: Boolean = true,
    val eintragErinnerungAktiv: Boolean = true,
)

object BackupJson {
    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
}

// --- Abbildung Entity <-> DTO ---

private fun Instant.text() = toString()
private fun String.instant(): Instant = Instant.parse(this)

/** Eine unbekannte Zeitzone ließe sich speichern, aber danach nicht mehr lesen. */
private fun geprueft(zeitzone: String): String {
    require(runCatching { ZoneId.of(zeitzone) }.isSuccess) { "Unknown time zone: $zeitzone" }
    return zeitzone
}

private fun zeit(c: Instant, u: Instant, d: Instant?) = Zeitstempel(c.text(), u.text(), d?.text())

fun ZeitbuchungEntity.dto() = ZeitbuchungDto(id, beginn.text(), ende?.text(), zeitzone, typ.name, notiz, zeit(createdAt, updatedAt, deletedAt))
fun ZeitbuchungDto.entity() = ZeitbuchungEntity(
    id, beginn.instant(), ende?.instant(), geprueft(zeitzone), BuchungsTyp.valueOf(typ), notiz,
    zeit.createdAt.instant(), zeit.updatedAt.instant(), zeit.deletedAt?.instant(),
)

fun AbwesenheitEntity.dto() = AbwesenheitDto(
    id, datum.toString(), typ.name, umfang.name, stundenMinuten, notiz, blockId, zeit(createdAt, updatedAt, deletedAt),
)
fun AbwesenheitDto.entity() = AbwesenheitEntity(
    id, LocalDate.parse(datum), AbwesenheitsTyp.valueOf(typ), Umfang.valueOf(umfang), stundenMinuten, notiz, blockId,
    zeit.createdAt.instant(), zeit.updatedAt.instant(), zeit.deletedAt?.instant(),
)

fun TagesinfoEntity.dto() = TagesinfoDto(id, datum.toString(), homeoffice, zeit(createdAt, updatedAt, deletedAt))
fun TagesinfoDto.entity() = TagesinfoEntity(
    id, LocalDate.parse(datum), homeoffice, zeit.createdAt.instant(), zeit.updatedAt.instant(), zeit.deletedAt?.instant(),
)

fun ArbeitszeitmodellEntity.dto() = ArbeitszeitmodellDto(
    id, gueltigAb.toString(), listOf(moMinuten, diMinuten, miMinuten, doMinuten, frMinuten, saMinuten, soMinuten),
    zeit(createdAt, updatedAt, deletedAt),
)
fun ArbeitszeitmodellDto.entity(): ArbeitszeitmodellEntity {
    require(minutenJeWochentag.size == 7) { "Work schedule $id: expected 7 weekdays" }
    val m = minutenJeWochentag
    return ArbeitszeitmodellEntity(
        id, LocalDate.parse(gueltigAb), m[0], m[1], m[2], m[3], m[4], m[5], m[6],
        zeit.createdAt.instant(), zeit.updatedAt.instant(), zeit.deletedAt?.instant(),
    )
}

fun JahreskonfigEntity.dto() = JahreskonfigDto(id, jahr, urlaubsanspruch, uebertragVorjahr, bereitsGenommen, zeit(createdAt, updatedAt, deletedAt))
fun JahreskonfigDto.entity() = JahreskonfigEntity(
    id, jahr, urlaubsanspruch, uebertragVorjahr, bereitsGenommen,
    zeit.createdAt.instant(), zeit.updatedAt.instant(), zeit.deletedAt?.instant(),
)

fun EinstellungenEntity.dto() = EinstellungenDto(
    bundesland.name, mariaeHimmelfahrtBayern, augsburgerFriedensfest, fronleichnamSachsenThueringen,
    sondertagregel.name, pausenautomatik, pause1AbMinuten, pause1Minuten, pause2AbMinuten, pause2Minuten,
    maxTagesarbeitszeitMinuten, saldoObergrenzeMinuten, startsaldoMinuten, stichtag.toString(), urlaubsanspruchJahr,
    eintrittsdatum?.toString(), verfallMonat, verfallTag, verfallHinweisVorlaufTage, zeit(createdAt, updatedAt, deletedAt),
)
fun EinstellungenDto.entity(): EinstellungenEntity {
    require(runCatching { MonthDay.of(verfallMonat, verfallTag) }.isSuccess) { "Invalid expiry date: $verfallMonat/$verfallTag" }
    return EinstellungenEntity(
        bundesland = Bundesland.valueOf(bundesland),
        mariaeHimmelfahrtBayern = mariaeHimmelfahrtBayern,
        augsburgerFriedensfest = augsburgerFriedensfest,
        fronleichnamSachsenThueringen = fronleichnamSachsenThueringen,
        sondertagregel = Sondertagregel.valueOf(sondertagregel),
        pausenautomatik = pausenautomatik,
        pause1AbMinuten = pause1AbMinuten,
        pause1Minuten = pause1Minuten,
        pause2AbMinuten = pause2AbMinuten,
        pause2Minuten = pause2Minuten,
        maxTagesarbeitszeitMinuten = maxTagesarbeitszeitMinuten,
        saldoObergrenzeMinuten = saldoObergrenzeMinuten,
        startsaldoMinuten = startsaldoMinuten,
        stichtag = LocalDate.parse(stichtag),
        urlaubsanspruchJahr = urlaubsanspruchJahr,
        eintrittsdatum = eintrittsdatum?.let(LocalDate::parse),
        verfallMonat = verfallMonat,
        verfallTag = verfallTag,
        verfallHinweisVorlaufTage = verfallHinweisVorlaufTage,
        createdAt = zeit.createdAt.instant(),
        updatedAt = zeit.updatedAt.instant(),
        deletedAt = zeit.deletedAt?.instant(),
    )
}
