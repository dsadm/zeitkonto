package de.dsadm.zeitkonto.data.repository

import androidx.room.withTransaction
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.db.toDomain
import de.dsadm.zeitkonto.data.db.toEntity
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import de.dsadm.zeitkonto.domain.rechner.SollRechner
import de.dsadm.zeitkonto.domain.rechner.ZeitraumPlaner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AbwesenheitRepository @Inject constructor(
    private val db: ZeitkontoDatabase,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) {
    private val dao = db.abwesenheitDao()

    val alle: Flow<List<Abwesenheit>> = dao.beobachteAlle().map { l -> l.map { it.toDomain() } }

    /**
     * Trägt eine Abwesenheit für einen Zeitraum ein; Wochenenden, freie Wochentage und
     * Feiertage werden ausgelassen. Alle Tage erhalten dieselbe blockId.
     *
     * Bleibt beim Ändern der Zeitraum gleich, werden nur die vorhandenen Tage geändert: Einzeln
     * gelöschte Tage (z. B. doch gearbeitet) kommen nicht zurück.
     *
     * Mit [ersetzt] wird die bisherige Fassung in derselben Transaktion entfernt: Es gibt nie
     * einen Zwischenstand mit beiden Fassungen oder keiner.
     * @return die angelegten Abwesenheiten (leer, wenn der Zeitraum keinen Arbeitstag enthält –
     *   dann bleibt auch die ersetzte Fassung erhalten)
     */
    suspend fun eintragen(
        von: LocalDate,
        bis: LocalDate,
        typ: AbwesenheitsTyp,
        umfang: Umfang = Umfang.GANZ,
        stunden: Duration? = null,
        notiz: String? = null,
        ersetzt: Ersetzung? = null,
    ): List<Abwesenheit> = db.withTransaction {
        if (ersetzt != null) {
            val bisher = dao.beobachteAlle().first().filter { ersetzt.trifft(it.toDomain()) }
            if (bisher.isNotEmpty() && bisher.minOf { it.datum } == von && bisher.maxOf { it.datum } == bis) {
                val jetzt = zeit.jetzt()
                val geaendert = bisher.map { it to it.toDomain().copy(typ = typ, umfang = umfang, stunden = stunden, notiz = notiz) }
                dao.speichere(geaendert.map { (alt, neu) -> neu.toEntity(alt.createdAt, jetzt) })
                return@withTransaction geaendert.map { it.second }
            }
        }
        val einstellungen = db.einstellungenDao().lade()?.toDomain()
            ?: error("Einstellungen fehlen – Einrichtung nicht abgeschlossen")
        val modelle = db.arbeitszeitmodellDao().beobachteAlle().first().map { it.toDomain() }
        val tage = ZeitraumPlaner.arbeitstage(von, bis, SollRechner(einstellungen, modelle))
        if (tage.isEmpty()) return@withTransaction emptyList()
        val blockId = ids.neu()
        val jetzt = zeit.jetzt()
        ersetzt?.let { if (it.istBlock) dao.loescheBlock(it.schluessel, jetzt) else dao.loesche(it.schluessel, jetzt) }
        val neu = tage.map { Abwesenheit(ids.neu(), it, typ, umfang, stunden, notiz, blockId) }
        dao.speichere(neu.map { it.toEntity(jetzt, jetzt) })
        neu
    }

    suspend fun speichern(abwesenheit: Abwesenheit) {
        val jetzt = zeit.jetzt()
        val alt = dao.nachId(abwesenheit.id)
        dao.speichere(listOf(abwesenheit.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt)))
    }

    suspend fun loeschen(id: String) = dao.loesche(id, zeit.jetzt())
    suspend fun loescheBlock(blockId: String) = dao.loescheBlock(blockId, zeit.jetzt())
}
