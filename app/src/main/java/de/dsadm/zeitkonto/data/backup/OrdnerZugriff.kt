package de.dsadm.zeitkonto.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Dauerhafte Berechtigung für einen per Storage Access Framework gewählten Ordner. */
@Singleton
class OrdnerZugriff @Inject constructor(@param:ApplicationContext private val context: Context) {
    /** Sichert die Berechtigung über Neustarts hinweg; liefert den Anzeigenamen des Ordners. */
    fun berechtigungSichern(uri: Uri): String? {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        return DocumentFile.fromTreeUri(context, uri)?.name
    }

    fun freigeben(uri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }
}
