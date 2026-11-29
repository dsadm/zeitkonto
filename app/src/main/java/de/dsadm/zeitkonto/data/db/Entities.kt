package de.dsadm.zeitkonto.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.domain.model.Umfang
import java.time.Instant
import java.time.LocalDate

/*
 * Alle Entitäten: UUID als Primärschlüssel, createdAt/updatedAt als UTC-Instant,
 * Soft-Delete über deletedAt. Dauern werden in Minuten gespeichert.
 */

@Entity(tableName = "zeitbuchung", indices = [Index("beginn"), Index("ende")])
data class ZeitbuchungEntity(
    @PrimaryKey val id: String,
    val beginn: Instant,
    val ende: Instant?,
    val zeitzone: String,
    val typ: BuchungsTyp,
    val notiz: String?,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
)

@Entity(tableName = "abwesenheit", indices = [Index("datum"), Index("block_id")])
data class AbwesenheitEntity(
    @PrimaryKey val id: String,
    val datum: LocalDate,
    val typ: AbwesenheitsTyp,
    val umfang: Umfang,
    @ColumnInfo(name = "stunden_minuten") val stundenMinuten: Long?,
    val notiz: String?,
    @ColumnInfo(name = "block_id") val blockId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
)

@Entity(tableName = "tagesinfo", indices = [Index(value = ["datum"], unique = true)])
data class TagesinfoEntity(
    @PrimaryKey val id: String,
    val datum: LocalDate,
    val homeoffice: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
)

@Entity(tableName = "arbeitszeitmodell", indices = [Index("gueltig_ab")])
data class ArbeitszeitmodellEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "gueltig_ab") val gueltigAb: LocalDate,
    @ColumnInfo(name = "mo_minuten") val moMinuten: Long,
    @ColumnInfo(name = "di_minuten") val diMinuten: Long,
    @ColumnInfo(name = "mi_minuten") val miMinuten: Long,
    @ColumnInfo(name = "do_minuten") val doMinuten: Long,
    @ColumnInfo(name = "fr_minuten") val frMinuten: Long,
    @ColumnInfo(name = "sa_minuten") val saMinuten: Long,
    @ColumnInfo(name = "so_minuten") val soMinuten: Long,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
)

@Entity(tableName = "jahreskonfig", indices = [Index(value = ["jahr"], unique = true)])
data class JahreskonfigEntity(
    @PrimaryKey val id: String,
    val jahr: Int,
    val urlaubsanspruch: Double?,
    @ColumnInfo(name = "uebertrag_vorjahr") val uebertragVorjahr: Double?,
    @ColumnInfo(name = "bereits_genommen") val bereitsGenommen: Double,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
)

/** Fachliche Einstellungen als einzelne Zeile mit fester UUID [EinstellungenEntity.ID]. */
@Entity(tableName = "einstellungen")
data class EinstellungenEntity(
    @PrimaryKey val id: String = ID,
    val bundesland: Bundesland,
    @ColumnInfo(name = "mariae_himmelfahrt_bayern") val mariaeHimmelfahrtBayern: Boolean,
    @ColumnInfo(name = "augsburger_friedensfest") val augsburgerFriedensfest: Boolean,
    @ColumnInfo(name = "fronleichnam_sachsen_thueringen") val fronleichnamSachsenThueringen: Boolean,
    val sondertagregel: Sondertagregel,
    val pausenautomatik: Boolean,
    @ColumnInfo(name = "pause1_ab_minuten") val pause1AbMinuten: Long,
    @ColumnInfo(name = "pause1_minuten") val pause1Minuten: Long,
    @ColumnInfo(name = "pause2_ab_minuten") val pause2AbMinuten: Long,
    @ColumnInfo(name = "pause2_minuten") val pause2Minuten: Long,
    @ColumnInfo(name = "max_tagesarbeitszeit_minuten") val maxTagesarbeitszeitMinuten: Long,
    @ColumnInfo(name = "saldo_obergrenze_minuten") val saldoObergrenzeMinuten: Long?,
    @ColumnInfo(name = "startsaldo_minuten") val startsaldoMinuten: Long,
    val stichtag: LocalDate,
    @ColumnInfo(name = "urlaubsanspruch_jahr") val urlaubsanspruchJahr: Double,
    val eintrittsdatum: LocalDate?,
    @ColumnInfo(name = "verfall_monat") val verfallMonat: Int,
    @ColumnInfo(name = "verfall_tag") val verfallTag: Int,
    @ColumnInfo(name = "verfall_hinweis_vorlauf_tage") val verfallHinweisVorlaufTage: Int,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
) {
    companion object {
        const val ID = "6f1c3c3e-7a52-4c1e-9d0b-3c2f5e7a9b10"
    }
}
