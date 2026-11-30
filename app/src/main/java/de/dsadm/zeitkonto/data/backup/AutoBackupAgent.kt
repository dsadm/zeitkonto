package de.dsadm.zeitkonto.data.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.content.edit
import kotlinx.coroutines.flow.first

/**
 * Android Auto Backup, per Einstellung abschaltbar. Was gesichert wird, legen die XML-Regeln fest
 * (Datenbank, DataStore). Ist der Schalter aus, wird nichts übertragen.
 * Der Schalter liegt in SharedPreferences, weil der Agent ohne Hilt/DataStore synchron lesen muss.
 */
class AutoBackupAgent : BackupAgent() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        if (AutoBackupSchalter.aktiv(this)) super.onFullBackup(data)
    }

    // Nur Full Backup wird verwendet (fullBackupOnly=true)
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}

/** Setzt den Schalter in DataStore (Anzeige) und SharedPreferences (Agent). */
@javax.inject.Singleton
class AutoBackupEinstellung @javax.inject.Inject constructor(
    @param:dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
    private val prefs: de.dsadm.zeitkonto.data.prefs.AppPreferences,
) {
    suspend fun setzen(aktiv: Boolean) {
        prefs.setzeAndroidAutoBackup(aktiv)
        AutoBackupSchalter.setzen(context, aktiv)
    }

    /**
     * Gleicht den Agenten-Schalter an den angezeigten Wert an. Nach einem Gerätewechsel ist der
     * DataStore-Wert wiederhergestellt, die SharedPreferences des Agenten aber nicht.
     */
    suspend fun abgleichen() {
        val aktiv = prefs.einstellungen.first().androidAutoBackup
        if (AutoBackupSchalter.aktiv(context) != aktiv) AutoBackupSchalter.setzen(context, aktiv)
    }
}

object AutoBackupSchalter {
    private const val DATEI = "auto_backup"
    private const val SCHLUESSEL = "aktiv"

    fun aktiv(context: Context): Boolean = context.getSharedPreferences(DATEI, Context.MODE_PRIVATE).getBoolean(SCHLUESSEL, true)

    fun setzen(context: Context, aktiv: Boolean) {
        context.getSharedPreferences(DATEI, Context.MODE_PRIVATE).edit { putBoolean(SCHLUESSEL, aktiv) }
    }
}
