package de.dsadm.zeitkonto.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration

/**
 * Room-Datenbank. Schema-Änderungen nur über versionierte [Migration]en in [MIGRATIONS]
 * plus Migrationstest – niemals destruktiver Fallback.
 */
@Database(
    entities = [
        ZeitbuchungEntity::class,
        AbwesenheitEntity::class,
        TagesinfoEntity::class,
        ArbeitszeitmodellEntity::class,
        JahreskonfigEntity::class,
        EinstellungenEntity::class,
    ],
    version = ZeitkontoDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class ZeitkontoDatabase : RoomDatabase() {
    abstract fun zeitbuchungDao(): ZeitbuchungDao
    abstract fun abwesenheitDao(): AbwesenheitDao
    abstract fun tagesinfoDao(): TagesinfoDao
    abstract fun arbeitszeitmodellDao(): ArbeitszeitmodellDao
    abstract fun jahreskonfigDao(): JahreskonfigDao
    abstract fun einstellungenDao(): EinstellungenDao

    companion object {
        const val NAME = "zeitkonto.db"
        const val VERSION = 1

        /** Alle Migrationen in Reihenfolge; neue hier ergänzen (z. B. MIGRATION_1_2). */
        val MIGRATIONS: Array<Migration> = arrayOf()
    }
}
