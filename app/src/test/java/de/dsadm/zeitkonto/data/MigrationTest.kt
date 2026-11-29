package de.dsadm.zeitkonto.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Migrationstests auf Basis der exportierten Schemas (app/schemas).
 * Für jede neue DB-Version: Migration in [ZeitkontoDatabase.MIGRATIONS] ergänzen,
 * dieser Test prüft dann automatisch alle Pfade von jeder alten Version zur aktuellen.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    /**
     * Absoluter Pfad statt bloßem Namen: Rooms Treiber vergleicht unter Windows/Robolectric
     * den Namen mit dem aufgelösten Pfad und lehnt einen relativen Namen sonst ab.
     */
    private val dbName: String = InstrumentationRegistry.getInstrumentation().targetContext
        .getDatabasePath("migration-test.db").absolutePath

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ZeitkontoDatabase::class.java)

    private val aktuelleVersion = ZeitkontoDatabase.VERSION

    @Test
    fun `Schema der aktuellen Version ist exportiert`() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val name = "${ZeitkontoDatabase::class.java.canonicalName}/$aktuelleVersion.json"
        assertThat(assets.open(name).use { it.readBytes().size }).isGreaterThan(0)
    }

    @Test
    fun `Alle Versionen lassen sich auf die aktuelle migrieren`() {
        for (alt in 1 until aktuelleVersion) {
            helper.createDatabase("$dbName-$alt", alt).close()
            helper.runMigrationsAndValidate("$dbName-$alt", aktuelleVersion, true, *ZeitkontoDatabase.MIGRATIONS)
        }
    }

    @Test
    fun `Daten aus Version 1 bleiben nach Migration auf die aktuelle Version erhalten`() {
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL(
                """INSERT INTO zeitbuchung (id, beginn, ende, zeitzone, typ, notiz, created_at, updated_at, deleted_at)
                   VALUES ('a', 1764054000000, 1764082800000, 'Europe/Berlin', 'ARBEIT', NULL, 1, 1, NULL)""",
            )
        }
        helper.runMigrationsAndValidate(dbName, aktuelleVersion, true, *ZeitkontoDatabase.MIGRATIONS).use { db ->
            db.query("SELECT id, zeitzone, typ FROM zeitbuchung").use { c ->
                assertThat(c.count).isEqualTo(1)
                c.moveToFirst()
                assertThat(c.getString(0)).isEqualTo("a")
                assertThat(c.getString(1)).isEqualTo("Europe/Berlin")
                assertThat(c.getString(2)).isEqualTo("ARBEIT")
            }
        }
    }
}
