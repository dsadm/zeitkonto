package de.dsadm.zeitkonto.data.fremdimport

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.data.backup.AppInfo
import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import de.dsadm.zeitkonto.data.backup.SicherungsDienst
import de.dsadm.zeitkonto.data.backup.TestGeheimnisse
import de.dsadm.zeitkonto.data.backup.TestZielFabrik
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class WorkingHoursImportTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var fabrik: TestZielFabrik
    private lateinit var import: WorkingHoursImport

    @Before
    fun setUp() {
        val geheimnisse = TestGeheimnisse()
        val basis = File(context.cacheDir, "import-${UUID.randomUUID()}")
        fabrik = TestZielFabrik(context, geheimnisse, File(basis, "ziel"), File(basis, "lokal"))
        val dienst = SicherungsDienst(db, prefs, SicherungPreferences(dataStore), geheimnisse, fabrik, zeit, AppInfo("1.0", "Testgerät"))
        import = WorkingHoursImport(context, db, dienst, zeit, ids)
    }

    private fun datei(vararg eintraege: String) = """
        {
          "quelle": "WorkingHours (.wh)",
          "exportiert": "2026-11-29T18:41:52",
          "zeitbuchungen": [${eintraege.joinToString(",")}]
        }
    """.trimIndent().toByteArray()

    private fun e(datum: String, beginn: String, ende: String?, typ: String = "ARBEIT", notiz: String = "") =
        """{"datum":"$datum","beginn":"$beginn",${ende?.let { "\"ende\":\"$it\"," } ?: ""}"typ":"$typ","notiz":"$notiz"}"""

    private fun plan(inhalt: ByteArray) = runBlocking { import.vorschau(inhalt) }
    private fun aktive() = runBlocking { db.zeitbuchungDao().alleRoh() }.filter { it.deletedAt == null }

    @Test
    fun `Ortszeit wird mit Sommer- und Winterzeit umgerechnet`() {
        val p = plan(datei(e("2026-01-12", "07:30", "17:10"), e("2026-07-01", "07:45", "18:10")))
        assertThat(p.neu.map { it.beginn }).containsExactly(
            Instant.parse("2026-01-12T06:30:00Z"),
            Instant.parse("2026-07-01T05:45:00Z"),
        ).inOrder()
        assertThat(p.neu[0].ende).isEqualTo(Instant.parse("2026-01-12T16:10:00Z"))
        assertThat(p.von).isEqualTo(LocalDate.of(2026, 1, 12))
        assertThat(p.bis).isEqualTo(LocalDate.of(2026, 7, 1))
        assertThat(p.quelle).isEqualTo("WorkingHours (.wh)")
    }

    @Test
    fun `Tag der Zeitumstellung ergibt die echte Dauer`() {
        // 29.03.2026: 02:00 → 03:00, also 1:00 bis 05:00 Ortszeit = 3 Stunden
        val p = plan(datei(e("2026-03-29", "01:00", "05:00")))
        val b = p.neu.single()
        assertThat(java.time.Duration.between(b.beginn, b.ende).toHours()).isEqualTo(3)
    }

    @Test
    fun `Zwei Bloecke am selben Tag und 23_59 werden so uebernommen`() {
        val p = plan(datei(e("2026-02-04", "08:05", "16:45"), e("2026-02-04", "18:00", "21:30"), e("2026-10-09", "21:00", "23:59")))
        assertThat(p.neu).hasSize(3)
        assertThat(p.ueberMitternacht).isEqualTo(0)
        assertThat(p.neu.last().ende).isEqualTo(LocalDate.of(2026, 10, 9).atTime(23, 59).atZone(BERLIN).toInstant())
    }

    @Test
    fun `Ende vor Beginn gilt als ueber Mitternacht`() {
        val p = plan(datei(e("2026-10-10", "22:00", "02:00")))
        val b = p.neu.single()
        assertThat(p.ueberMitternacht).isEqualTo(1)
        assertThat(b.datum).isEqualTo(LocalDate.of(2026, 10, 10))
        assertThat(b.ende).isEqualTo(LocalDate.of(2026, 10, 11).atTime(2, 0).atZone(BERLIN).toInstant())
    }

    @Test
    fun `Ungueltige Eintraege werden gezaehlt und uebersprungen`() {
        val p = plan(
            datei(
                e("2026-01-12", "07:30", "17:10"),
                e("2026-13-01", "07:30", "17:10"),
                e("2026-01-13", "7 Uhr", "17:10"),
                e("2026-01-14", "07:30", null),
                e("2026-01-15", "08:00", "08:00"),
                e("2026-01-16", "08:00", "12:00", typ = "URLAUB"),
            ),
        )
        assertThat(p.neu).hasSize(1)
        assertThat(p.ungueltig).isEqualTo(5)
    }

    @Test
    fun `Datei mit Byte-Order-Mark wird gelesen`() {
        val mitBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + datei(e("2026-01-12", "07:30", "17:10"))
        assertThat(plan(mitBom).neu).hasSize(1)
    }

    @Test
    fun `Kein WorkingHours-Export wirft`() {
        assertThrows(Exception::class.java) { plan("kein json".toByteArray()) }
        assertThrows(Exception::class.java) { plan("""{"zeitbuchungen":[{"beginn":"08:00"}]}""".toByteArray()) }
    }

    @Test
    fun `Pausen und Notizen werden uebernommen`() {
        val p = plan(datei(e("2026-01-12", "08:00", "17:00", notiz = " Kunde X "), e("2026-01-12", "12:00", "12:30", typ = "PAUSE")))
        assertThat(p.neu.map { it.typ }).containsExactly(BuchungsTyp.ARBEIT, BuchungsTyp.PAUSE).inOrder()
        assertThat(p.neu.first().notiz).isEqualTo("Kunde X")
        assertThat(p.neu.last().notiz).isNull()
    }

    @Test
    fun `Import ergaenzt, erstellt Sicherheitskopie und ist wiederholbar`() {
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(24, 8), um(24, 16), BERLIN, BuchungsTyp.ARBEIT)) }
        val inhalt = datei(
            e("2026-11-23", "08:40", "19:10"),
            e("2026-11-24", "07:30", "19:00"), // überschneidet die vorhandene Buchung
            e("2026-11-20", "08:00", "17:30"),
        )

        val p = plan(inhalt)
        assertThat(p.neu).hasSize(2)
        assertThat(p.ueberschneidungen).containsExactly(LocalDate.of(2026, 11, 24))
        // Stichtag im Test ist der 25.11.2026
        assertThat(p.vorStichtag).isEqualTo(2)

        assertThat(runBlocking { import.importieren(inhalt) }).isEqualTo(2)
        val a = aktive()
        assertThat(a.map { it.id }).contains("alt")
        assertThat(a).hasSize(3)
        assertThat(a.filter { it.id != "alt" }.map { it.zeitzone }.distinct()).containsExactly("Europe/Berlin")
        assertThat(fabrik.lokalOrdner.listFiles().orEmpty()).isNotEmpty()

        // Zweiter Durchlauf: alles vorhanden, nichts Neues
        val p2 = plan(inhalt)
        assertThat(p2.neu).isEmpty()
        assertThat(p2.vorhanden).isEqualTo(2)
        assertThat(runBlocking { import.importieren(inhalt) }).isEqualTo(0)
        assertThat(aktive()).hasSize(3)
    }

    @Test
    fun `Ueberschneidung innerhalb der Datei uebernimmt nur die erste Buchung`() {
        val p = plan(datei(e("2026-01-12", "08:00", "12:00"), e("2026-01-12", "11:00", "15:00")))
        assertThat(p.neu).hasSize(1)
        assertThat(p.ueberschneidungen).containsExactly(LocalDate.of(2026, 1, 12))
    }

    @Test
    fun `Offene Buchung gilt bis jetzt`() {
        blockierend { buchungen.speichern(Zeitbuchung("offen", um(25, 7), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val p = plan(datei(e("2026-11-25", "07:30", "07:45"), e("2026-11-25", "06:00", "06:30")))
        assertThat(p.neu.map { it.beginn }).containsExactly(um(25, 6))
        assertThat(p.ueberschneidungen).hasSize(1)
    }
}
