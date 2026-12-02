package de.dsadm.zeitkonto.data.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.os.BundleCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant

/**
 * Minimaler Dokumenten-Anbieter über einem Ordner. Ein echter DocumentsProvider lässt sich unter Robolectric nicht
 * abfragen (Robolectric nutzt die alte query-Form, die DocumentsProvider ablehnt), daher beantwortet dieser
 * ContentProvider die Aufrufe von DocumentsContract direkt. Dokument-Ids sind relative Pfade unter „wurzel“.
 */
class OrdnerDocumentsProvider : ContentProvider() {
    lateinit var basis: File

    override fun onCreate() = true

    private fun datei(id: String): File = if (id == WURZEL) basis else File(basis, id.removePrefix("$WURZEL/"))
    private fun id(f: File): String = if (f == basis) WURZEL else "$WURZEL/" + f.relativeTo(basis).path.replace(File.separatorChar, '/')

    private fun zeile(c: MatrixCursor, f: File) {
        val ordner = f.isDirectory
        val werte = mapOf(
            Document.COLUMN_DOCUMENT_ID to id(f),
            Document.COLUMN_DISPLAY_NAME to f.name,
            Document.COLUMN_MIME_TYPE to if (ordner) Document.MIME_TYPE_DIR else "application/json",
            Document.COLUMN_FLAGS to if (ordner) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE,
            Document.COLUMN_SIZE to f.length(),
            Document.COLUMN_LAST_MODIFIED to f.lastModified(),
        )
        c.addRow(c.columnNames.map { werte[it] })
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val c = MatrixCursor(projection ?: SPALTEN)
        val f = datei(DocumentsContract.getDocumentId(uri))
        if (uri.lastPathSegment == "children") f.listFiles().orEmpty().sortedBy { it.name }.forEach { zeile(c, it) }
        else if (f.exists()) zeile(c, f)
        return c
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val uri = BundleCompat.getParcelable(extras!!, EXTRA_URI, Uri::class.java)!!
        val baum = DocumentsContract.buildTreeDocumentUri(AUTORITAET, DocumentsContract.getTreeDocumentId(uri))
        return when (method) {
            "android:createDocument" -> {
                val neu = File(datei(DocumentsContract.getDocumentId(uri)), extras.getString(Document.COLUMN_DISPLAY_NAME)!!)
                neu.createNewFile()
                Bundle().apply { putParcelable(EXTRA_URI, DocumentsContract.buildDocumentUriUsingTree(baum, id(neu))) }
            }
            "android:deleteDocument" -> {
                datei(DocumentsContract.getDocumentId(uri)).delete()
                Bundle()
            }
            else -> throw UnsupportedOperationException(method)
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(datei(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.parseMode(mode))

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val AUTORITAET = "de.dsadm.zeitkonto.test.dokumente"
        const val WURZEL = "wurzel"

        /** Wert von DocumentsContract.EXTRA_URI (versteckte API). */
        private const val EXTRA_URI = "uri"
        private val SPALTEN = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
    }
}

/** Sicherung in einen per Storage Access Framework gewählten Ordner. */
@RunWith(RobolectricTestRunner::class)
class SafZielTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val baum: Uri = DocumentsContract.buildTreeDocumentUri(OrdnerDocumentsProvider.AUTORITAET, OrdnerDocumentsProvider.WURZEL)
    private val rechte = listOf(baum, DocumentsContract.buildDocumentUriUsingTree(baum, OrdnerDocumentsProvider.WURZEL))
    private val RW = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private lateinit var ordner: File
    private lateinit var ziel: SafZiel

    private val name1 = BackupDateiname.erzeugen(Instant.parse("2026-11-29T10:00:00Z"), "Pixel", "3f9a1c2e")
    private val name2 = BackupDateiname.erzeugen(Instant.parse("2026-11-30T10:00:00Z"), "Pixel", "3f9a1c2e")

    @Before
    fun setUp() {
        ordner = File(context.cacheDir, "saf-${System.nanoTime()}").apply { mkdirs() }
        val info = ProviderInfo().apply {
            authority = OrdnerDocumentsProvider.AUTORITAET
            exported = true
            grantUriPermissions = true
        }
        Robolectric.buildContentProvider(OrdnerDocumentsProvider::class.java).create(info).get().basis = ordner
        // Wie nach ACTION_OPEN_DOCUMENT_TREE: Rechte auf den Baum und das Wurzel-Dokument darin
        rechte.forEach { context.grantUriPermission(context.packageName, it, RW) }
        ziel = SafZiel(context, baum)
    }

    @Test
    fun `Schreiben, Auflisten, Lesen und Loeschen`() = runBlocking {
        ziel.schreiben(name1, "eins".toByteArray())
        ziel.schreiben(name2, "zwei".toByteArray())
        File(ordner, "notiz.txt").writeText("fremd")
        assertThat(ziel.auflisten()).containsExactly(name1, name2)
        assertThat(ziel.lesen(name2).toString(Charsets.UTF_8)).isEqualTo("zwei")
        ziel.loeschen(name1)
        assertThat(ziel.auflisten()).containsExactly(name2)
        assertThat(File(ordner, "notiz.txt").exists()).isTrue()
    }

    @Test
    fun `Gleicher Name ersetzt die Datei vollstaendig`() = runBlocking {
        ziel.schreiben(name1, "eine lange erste Fassung".toByteArray())
        ziel.schreiben(name1, "kurz".toByteArray())
        assertThat(ordner.listFiles()!!.map { it.name }).containsExactly(name1)
        assertThat(ziel.lesen(name1).toString(Charsets.UTF_8)).isEqualTo("kurz")
    }

    @Test
    fun `Fehlende Datei beim Lesen`() {
        val e = assertThrows(SicherungsFehler::class.java) { runBlocking { ziel.lesen(name1) } }
        assertThat(e.grund).isEqualTo(FehlerGrund.DATEI)
    }

    @Test
    fun `Geloeschter Sicherungsordner meldet keinen Zugriff`() {
        // Den fehlenden Schreibrecht-Fall (Freigabe entzogen) bildet Robolectric nicht nach – dort gilt jede URI-Freigabe
        File(ordner, "weg").mkdirs()
        val weg = DocumentsContract.buildTreeDocumentUri(OrdnerDocumentsProvider.AUTORITAET, "${OrdnerDocumentsProvider.WURZEL}/weg")
        File(ordner, "weg").delete()
        val e = assertThrows(SicherungsFehler::class.java) { runBlocking { SafZiel(context, weg).schreiben(name1, "x".toByteArray()) } }
        assertThat(e.grund).isEqualTo(FehlerGrund.KEIN_ZUGRIFF)
        assertThat(File(ordner, "weg").exists()).isFalse()
    }
}
