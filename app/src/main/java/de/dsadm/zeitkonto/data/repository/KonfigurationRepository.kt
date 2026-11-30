package de.dsadm.zeitkonto.data.repository

import androidx.room.withTransaction
import de.dsadm.zeitkonto.data.db.JahreskonfigEntity
import de.dsadm.zeitkonto.data.db.TagesinfoEntity
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.db.toDomain
import de.dsadm.zeitkonto.data.db.toEntity
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KonfigurationRepository @Inject constructor(
    private val db: ZeitkontoDatabase,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) {
    /** `null`, solange der Einrichtungsassistent nicht abgeschlossen ist. */
    val einstellungen: Flow<Einstellungen?> = db.einstellungenDao().beobachte().map { it?.toDomain() }
    val modelle: Flow<List<Arbeitszeitmodell>> =
        db.arbeitszeitmodellDao().beobachteAlle().map { l -> l.map { it.toDomain() } }
    val jahreskonfigs: Flow<List<Jahreskonfig>> =
        db.jahreskonfigDao().beobachteAlle().map { l -> l.map { it.toDomain() } }
    val tagesinfos: Flow<List<Tagesinfo>> =
        db.tagesinfoDao().beobachteAlle().map { l -> l.map { it.toDomain() } }

    suspend fun speichereEinstellungen(einstellungen: Einstellungen) {
        val dao = db.einstellungenDao()
        val jetzt = zeit.jetzt()
        val alt = dao.lade()
        dao.speichere(einstellungen.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt))
    }

    /** Speichert ohne Prüfung (Einrichtung, Import, Tests); für neue Modelle [modellHinzufuegen]. */
    suspend fun speichereModell(modell: Arbeitszeitmodell) {
        val dao = db.arbeitszeitmodellDao()
        val jetzt = zeit.jetzt()
        val alt = dao.nachId(modell.id)
        dao.speichere(modell.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt))
    }

    /**
     * Ändert die gespeicherten Einstellungen (lesen, ändern, schreiben in einer Transaktion):
     * Auch gleichzeitige Änderungen gehen nicht verloren. Vor der Einrichtung: keine Wirkung.
     */
    suspend fun aendereEinstellungen(aenderung: (Einstellungen) -> Einstellungen) = db.withTransaction {
        val e = db.einstellungenDao().lade()?.toDomain() ?: return@withTransaction
        speichereEinstellungen(aenderung(e))
    }

    /**
     * Neuer Stichtag. Beginnt das älteste Arbeitszeitmodell später, wird es in derselben
     * Transaktion auf den Stichtag vorgezogen, damit ab dem Stichtag ein Soll existiert.
     */
    suspend fun setzeStichtag(stichtag: LocalDate) = db.withTransaction {
        aendereEinstellungen { it.copy(stichtag = stichtag) }
        val aeltestes = db.arbeitszeitmodellDao().beobachteAlle().first().minByOrNull { it.gueltigAb }?.toDomain()
        if (aeltestes != null && aeltestes.gueltigAb.isAfter(stichtag)) speichereModell(aeltestes.copy(gueltigAb = stichtag))
    }

    /** @return `false`, wenn an diesem Datum schon ein Modell beginnt (dann wird nichts gespeichert) */
    suspend fun modellHinzufuegen(modell: Arbeitszeitmodell): Boolean = db.withTransaction {
        if (db.arbeitszeitmodellDao().beobachteAlle().first().any { it.gueltigAb == modell.gueltigAb }) return@withTransaction false
        speichereModell(modell)
        true
    }

    /** @return `false` für das letzte verbleibende Modell – ohne Modell gäbe es kein Soll */
    suspend fun loescheModell(id: String): Boolean = db.withTransaction {
        val dao = db.arbeitszeitmodellDao()
        val alle = dao.beobachteAlle().first()
        if (alle.size <= 1 || alle.none { it.id == id }) return@withTransaction false
        dao.loesche(id, zeit.jetzt())
        true
    }

    /** Wie [aendereEinstellungen] für die Jahreskonfiguration von [jahr] (ohne Eintrag: Standardwerte). */
    suspend fun aendereJahreskonfig(jahr: Int, aenderung: (Jahreskonfig) -> Jahreskonfig) = db.withTransaction {
        val basis = db.jahreskonfigDao().nachJahr(jahr)?.takeIf { it.deletedAt == null }?.toDomain() ?: Jahreskonfig(jahr)
        speichereJahreskonfig(aenderung(basis))
    }

    suspend fun speichereJahreskonfig(konfig: Jahreskonfig) = db.withTransaction {
        val dao = db.jahreskonfigDao()
        val jetzt = zeit.jetzt()
        val alt = dao.nachJahr(konfig.jahr)
        dao.speichere(
            JahreskonfigEntity(
                id = alt?.id ?: ids.neu(),
                jahr = konfig.jahr,
                urlaubsanspruch = konfig.urlaubsanspruch,
                uebertragVorjahr = konfig.uebertragVorjahr,
                bereitsGenommen = konfig.bereitsGenommen,
                createdAt = alt?.createdAt ?: jetzt,
                updatedAt = jetzt,
                deletedAt = null,
            ),
        )
    }

    /**
     * Ergebnis des Einrichtungsassistenten speichern (eine Transaktion): Einstellungen, ein
     * Arbeitszeitmodell ab Stichtag (ersetzt vorhandene Modelle) und die Jahreskonfiguration
     * des Einstiegsjahrs.
     */
    suspend fun einrichtungAbschliessen(
        einstellungen: Einstellungen,
        modell: Arbeitszeitmodell,
        jahreskonfig: Jahreskonfig,
    ) = db.withTransaction {
        speichereEinstellungen(einstellungen)
        val modellDao = db.arbeitszeitmodellDao()
        val jetzt = zeit.jetzt()
        modellDao.beobachteAlle().first().filter { it.id != modell.id }.forEach { modellDao.loesche(it.id, jetzt) }
        speichereModell(modell)
        speichereJahreskonfig(jahreskonfig)
    }

    suspend fun setzeHomeoffice(datum: LocalDate, homeoffice: Boolean) = db.withTransaction {
        val dao = db.tagesinfoDao()
        val jetzt = zeit.jetzt()
        val alt = dao.nachDatum(datum)
        dao.speichere(
            TagesinfoEntity(
                id = alt?.id ?: ids.neu(),
                datum = datum,
                homeoffice = homeoffice,
                createdAt = alt?.createdAt ?: jetzt,
                updatedAt = jetzt,
                deletedAt = null,
            ),
        )
    }
}
