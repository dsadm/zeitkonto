package de.dsadm.zeitkonto.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Dao
interface ZeitbuchungDao {
    @Query("SELECT * FROM zeitbuchung WHERE deleted_at IS NULL ORDER BY beginn")
    fun beobachteAlle(): Flow<List<ZeitbuchungEntity>>

    @Query("SELECT * FROM zeitbuchung WHERE deleted_at IS NULL AND beginn >= :von AND beginn < :bis ORDER BY beginn")
    fun beobachteZwischen(von: Instant, bis: Instant): Flow<List<ZeitbuchungEntity>>

    @Query("SELECT * FROM zeitbuchung WHERE deleted_at IS NULL AND ende IS NULL ORDER BY beginn")
    suspend fun offene(): List<ZeitbuchungEntity>

    @Query("SELECT * FROM zeitbuchung WHERE deleted_at IS NULL AND ende IS NULL ORDER BY beginn")
    fun beobachteOffene(): Flow<List<ZeitbuchungEntity>>

    @Query("SELECT * FROM zeitbuchung WHERE id = :id")
    suspend fun nachId(id: String): ZeitbuchungEntity?

    @Upsert
    suspend fun speichere(entity: ZeitbuchungEntity)

    @Query("UPDATE zeitbuchung SET deleted_at = :jetzt, updated_at = :jetzt WHERE id = :id")
    suspend fun loesche(id: String, jetzt: Instant)

    @Query("UPDATE zeitbuchung SET deleted_at = NULL, updated_at = :jetzt WHERE id = :id")
    suspend fun wiederherstellen(id: String, jetzt: Instant)

    @Query("SELECT COUNT(*) FROM zeitbuchung WHERE deleted_at IS NULL")
    suspend fun anzahl(): Int
    // --- Backup/Wiederherstellung: alle Zeilen inkl. gelöschter ---
    @Query("SELECT * FROM zeitbuchung")
    suspend fun alleRoh(): List<ZeitbuchungEntity>

    @Query("DELETE FROM zeitbuchung")
    suspend fun leeren()

    @Insert
    suspend fun einfuegen(entities: List<ZeitbuchungEntity>)

}

@Dao
interface AbwesenheitDao {
    @Query("SELECT * FROM abwesenheit WHERE deleted_at IS NULL ORDER BY datum")
    fun beobachteAlle(): Flow<List<AbwesenheitEntity>>

    @Query("SELECT * FROM abwesenheit WHERE deleted_at IS NULL AND datum BETWEEN :von AND :bis ORDER BY datum")
    fun beobachteZwischen(von: LocalDate, bis: LocalDate): Flow<List<AbwesenheitEntity>>

    @Query("SELECT * FROM abwesenheit WHERE id = :id")
    suspend fun nachId(id: String): AbwesenheitEntity?

    @Upsert
    suspend fun speichere(entities: List<AbwesenheitEntity>)

    @Query("UPDATE abwesenheit SET deleted_at = :jetzt, updated_at = :jetzt WHERE id = :id")
    suspend fun loesche(id: String, jetzt: Instant)

    @Query("UPDATE abwesenheit SET deleted_at = :jetzt, updated_at = :jetzt WHERE block_id = :blockId AND deleted_at IS NULL")
    suspend fun loescheBlock(blockId: String, jetzt: Instant)
    // --- Backup/Wiederherstellung: alle Zeilen inkl. gelöschter ---
    @Query("SELECT * FROM abwesenheit")
    suspend fun alleRoh(): List<AbwesenheitEntity>

    @Query("DELETE FROM abwesenheit")
    suspend fun leeren()

    @Insert
    suspend fun einfuegen(entities: List<AbwesenheitEntity>)

}

@Dao
interface TagesinfoDao {
    @Query("SELECT * FROM tagesinfo WHERE deleted_at IS NULL ORDER BY datum")
    fun beobachteAlle(): Flow<List<TagesinfoEntity>>

    /** Inklusive gelöschter Zeile, damit der eindeutige Datumsindex wiederverwendet wird. */
    @Query("SELECT * FROM tagesinfo WHERE datum = :datum")
    suspend fun nachDatum(datum: LocalDate): TagesinfoEntity?

    @Upsert
    suspend fun speichere(entity: TagesinfoEntity)
    // --- Backup/Wiederherstellung: alle Zeilen inkl. gelöschter ---
    @Query("SELECT * FROM tagesinfo")
    suspend fun alleRoh(): List<TagesinfoEntity>

    @Query("DELETE FROM tagesinfo")
    suspend fun leeren()

    @Insert
    suspend fun einfuegen(entities: List<TagesinfoEntity>)

}

@Dao
interface ArbeitszeitmodellDao {
    @Query("SELECT * FROM arbeitszeitmodell WHERE deleted_at IS NULL ORDER BY gueltig_ab")
    fun beobachteAlle(): Flow<List<ArbeitszeitmodellEntity>>

    @Query("SELECT * FROM arbeitszeitmodell WHERE id = :id")
    suspend fun nachId(id: String): ArbeitszeitmodellEntity?

    @Upsert
    suspend fun speichere(entity: ArbeitszeitmodellEntity)

    @Query("UPDATE arbeitszeitmodell SET deleted_at = :jetzt, updated_at = :jetzt WHERE id = :id")
    suspend fun loesche(id: String, jetzt: Instant)
    // --- Backup/Wiederherstellung: alle Zeilen inkl. gelöschter ---
    @Query("SELECT * FROM arbeitszeitmodell")
    suspend fun alleRoh(): List<ArbeitszeitmodellEntity>

    @Query("DELETE FROM arbeitszeitmodell")
    suspend fun leeren()

    @Insert
    suspend fun einfuegen(entities: List<ArbeitszeitmodellEntity>)

}

@Dao
interface JahreskonfigDao {
    @Query("SELECT * FROM jahreskonfig WHERE deleted_at IS NULL ORDER BY jahr")
    fun beobachteAlle(): Flow<List<JahreskonfigEntity>>

    /** Inklusive gelöschter Zeile (eindeutiger Index auf jahr). */
    @Query("SELECT * FROM jahreskonfig WHERE jahr = :jahr")
    suspend fun nachJahr(jahr: Int): JahreskonfigEntity?

    @Upsert
    suspend fun speichere(entity: JahreskonfigEntity)
    // --- Backup/Wiederherstellung: alle Zeilen inkl. gelöschter ---
    @Query("SELECT * FROM jahreskonfig")
    suspend fun alleRoh(): List<JahreskonfigEntity>

    @Query("DELETE FROM jahreskonfig")
    suspend fun leeren()

    @Insert
    suspend fun einfuegen(entities: List<JahreskonfigEntity>)

}

@Dao
interface EinstellungenDao {
    @Query("SELECT * FROM einstellungen WHERE id = :id AND deleted_at IS NULL")
    fun beobachte(id: String = EinstellungenEntity.ID): Flow<EinstellungenEntity?>

    @Query("SELECT * FROM einstellungen WHERE id = :id")
    suspend fun lade(id: String = EinstellungenEntity.ID): EinstellungenEntity?

    @Upsert
    suspend fun speichere(entity: EinstellungenEntity)
    // --- Backup/Wiederherstellung: alle Zeilen inkl. gelöschter ---
    @Query("SELECT * FROM einstellungen")
    suspend fun alleRoh(): List<EinstellungenEntity>

    @Query("DELETE FROM einstellungen")
    suspend fun leeren()

    @Insert
    suspend fun einfuegen(entities: List<EinstellungenEntity>)

}
