package de.dsadm.zeitkonto.data.repository

import androidx.room.withTransaction
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.db.toDomain
import de.dsadm.zeitkonto.data.db.toEntity
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Ergebnis einer Stempelaktion. */
sealed interface StempelErgebnis {
    /** [mitBeendet]: dabei ebenfalls beendete Buchungen, z. B. die laufende Pause beim Gehen. */
    data class Ok(val buchung: Zeitbuchung, val mitBeendet: List<Zeitbuchung> = emptyList()) : StempelErgebnis
    data object BereitsAnwesend : StempelErgebnis
    data object NichtAnwesend : StempelErgebnis
    data object BereitsInPause : StempelErgebnis
    data object KeinePause : StempelErgebnis
}

/** Ergebnis von [ZeitbuchungRepository.korrigieren]. */
enum class Korrektur {
    OK,

    /** Es gibt bereits eine andere offene Arbeitsbuchung. */
    BEREITS_OFFEN,
}

@Singleton
class ZeitbuchungRepository @Inject constructor(
    private val db: ZeitkontoDatabase,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) {
    private val dao = db.zeitbuchungDao()

    val alle: Flow<List<Zeitbuchung>> = dao.beobachteAlle().map { l -> l.map { it.toDomain() } }
    val offene: Flow<List<Zeitbuchung>> = dao.beobachteOffene().map { l -> l.map { it.toDomain() } }

    suspend fun kommen(): StempelErgebnis = db.withTransaction {
        if (dao.offene().any { it.typ == BuchungsTyp.ARBEIT }) return@withTransaction StempelErgebnis.BereitsAnwesend
        neu(BuchungsTyp.ARBEIT)
    }

    /**
     * Beendet die vergessene Arbeitsbuchung [vergessen] zum Zeitpunkt [ende] (wie [beenden]) und
     * stempelt Kommen – in einer Transaktion, damit nie nur eins von beiden geschieht.
     */
    suspend fun nachKorrekturKommen(vergessen: String, ende: Instant): StempelErgebnis = db.withTransaction {
        beenden(vergessen, ende)
        kommen()
    }

    suspend fun pauseStarten(): StempelErgebnis = db.withTransaction {
        val offen = dao.offene()
        when {
            offen.none { it.typ == BuchungsTyp.ARBEIT } -> StempelErgebnis.NichtAnwesend
            offen.any { it.typ == BuchungsTyp.PAUSE } -> StempelErgebnis.BereitsInPause
            else -> neu(BuchungsTyp.PAUSE)
        }
    }

    suspend fun pauseBeenden(): StempelErgebnis = db.withTransaction {
        val pause = dao.offene().firstOrNull { it.typ == BuchungsTyp.PAUSE }
            ?: return@withTransaction StempelErgebnis.KeinePause
        val jetzt = zeit.jetzt()
        val geschlossen = pause.copy(ende = jetzt, updatedAt = jetzt)
        dao.speichere(geschlossen)
        StempelErgebnis.Ok(geschlossen.toDomain())
    }

    /** Beendet offene Pause und offene Arbeitsbuchung. */
    suspend fun gehen(): StempelErgebnis = db.withTransaction {
        val offen = dao.offene()
        val arbeit = offen.lastOrNull { it.typ == BuchungsTyp.ARBEIT }
            ?: return@withTransaction StempelErgebnis.NichtAnwesend
        val jetzt = zeit.jetzt()
        val pausen = offen.filter { it.typ == BuchungsTyp.PAUSE }.map { it.copy(ende = jetzt, updatedAt = jetzt) }
        pausen.forEach { dao.speichere(it) }
        val geschlossen = arbeit.copy(ende = jetzt, updatedAt = jetzt)
        dao.speichere(geschlossen)
        StempelErgebnis.Ok(geschlossen.toDomain(), pausen.map { it.toDomain() })
    }

    /**
     * Nimmt einen Stempel zurück, in einer Transaktion – aber nur, wenn sich seitdem nichts geändert hat:
     * - [buchung] offen (Kommen, Pause-Start): wird gelöscht, wenn sie noch offen ist und keine spätere
     *   Buchung (z. B. eine Pause per Widget) darauf aufbaut.
     * - [buchung] beendet (Gehen, Pause-Ende): wird samt [mitBeendet] wieder geöffnet, wenn alle noch genau
     *   so enden wie beim Stempeln, es keine andere offene Arbeit bzw. Pause gibt und eine Pause nur zu
     *   laufender Arbeit zurückkehrt.
     * @return `false`, wenn nichts geändert wurde, weil der Zustand inzwischen ein anderer ist
     */
    suspend fun rueckgaengig(buchung: Zeitbuchung, mitBeendet: List<Zeitbuchung> = emptyList()): Boolean = db.withTransaction {
        val offen = dao.offene()
        if (buchung.ende == null) {
            val aktuell = dao.nachId(buchung.id)
            val unveraendert = aktuell != null && aktuell.deletedAt == null && aktuell.ende == null
            if (!unveraendert || offen.any { it.id != buchung.id && !it.beginn.isBefore(aktuell!!.beginn) }) return@withTransaction false
            dao.loesche(buchung.id, zeit.jetzt())
            return@withTransaction true
        }
        val gestempelt = listOf(buchung) + mitBeendet
        // Room speichert Millisekunden, die Uhr liefert auf dem Gerät Mikrosekunden → nur auf Millisekunden vergleichen
        val aktuell = gestempelt.mapNotNull { b ->
            dao.nachId(b.id)?.takeIf { it.deletedAt == null && it.ende?.toEpochMilli() == b.ende?.toEpochMilli() }
        }
        val arbeitWiederOffen = aktuell.any { it.typ == BuchungsTyp.ARBEIT }
        val pauseWiederOffen = aktuell.any { it.typ == BuchungsTyp.PAUSE }
        val konflikt = (arbeitWiederOffen && offen.any { it.typ == BuchungsTyp.ARBEIT }) ||
            (pauseWiederOffen && offen.any { it.typ == BuchungsTyp.PAUSE }) ||
            (pauseWiederOffen && !arbeitWiederOffen && offen.none { it.typ == BuchungsTyp.ARBEIT })
        if (aktuell.size != gestempelt.size || konflikt) return@withTransaction false
        // Den heutigen Stand wieder öffnen, nicht den vom Stempeln: Änderungen dazwischen bleiben erhalten
        aktuell.forEach { speichern(it.toDomain().copy(ende = null)) }
        true
    }

    /** Neu anlegen oder bearbeiten, ohne Prüfung (Rückgängig, Import). */
    suspend fun speichern(buchung: Zeitbuchung) {
        val ende = buchung.ende
        require(ende == null || ende.isAfter(buchung.beginn)) { "Ende muss nach Beginn liegen" }
        val jetzt = zeit.jetzt()
        val alt = dao.nachId(buchung.id)
        dao.speichere(buchung.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt))
    }

    /**
     * Von Hand bearbeitete Buchung speichern, in einer Transaktion: Es darf nur eine offene
     * Arbeitsbuchung geben. Bekommt eine bisher offene Arbeitsbuchung ein Ende, werden offene
     * Pausen wie bei [beenden] mit beendet.
     */
    suspend fun korrigieren(buchung: Zeitbuchung): Korrektur = db.withTransaction {
        val andereOffen = dao.offene().any { it.typ == BuchungsTyp.ARBEIT && it.id != buchung.id }
        if (buchung.offen && buchung.typ == BuchungsTyp.ARBEIT && andereOffen) return@withTransaction Korrektur.BEREITS_OFFEN
        val alt = dao.nachId(buchung.id)
        speichern(buchung)
        val ende = buchung.ende
        if (alt != null && alt.ende == null && alt.typ == BuchungsTyp.ARBEIT && ende != null) beenden(buchung.id, ende)
        Korrektur.OK
    }

    suspend fun loeschen(id: String) = dao.loesche(id, zeit.jetzt())

    /** Macht ein [loeschen] rückgängig (Soft-Delete aufheben). */
    suspend fun wiederherstellen(id: String) = dao.wiederherstellen(id, zeit.jetzt())

    /**
     * Beendet eine offene (z. B. vergessene) Arbeitsbuchung zum Zeitpunkt [ende]. Ebenfalls
     * offene Pausen erhalten die Mindestpause der Pausenregel (höchstens bis [ende]);
     * Pausen, die erst nach [ende] beginnen, werden gelöscht.
     */
    suspend fun beenden(id: String, ende: Instant) = db.withTransaction {
        val arbeit = dao.nachId(id) ?: return@withTransaction
        require(ende.isAfter(arbeit.beginn)) { "Ende muss nach Beginn liegen" }
        val jetzt = zeit.jetzt()
        dao.speichere(arbeit.copy(ende = ende, updatedAt = jetzt))
        // Vergessene offene Pause: Mindestpause laut Einstellungen, höchstens bis zum Arbeitsende
        val mindestpause = db.einstellungenDao().lade()?.toDomain()?.pausenRegel?.stufen?.minOfOrNull { it.mindestpause }
            ?: Duration.ZERO
        dao.offene().filter { it.typ == BuchungsTyp.PAUSE }.forEach { pause ->
            val pausenEnde = minOf(pause.beginn.plus(mindestpause), ende)
            if (pausenEnde.isAfter(pause.beginn)) {
                dao.speichere(pause.copy(ende = pausenEnde, updatedAt = jetzt))
            } else {
                dao.loesche(pause.id, jetzt)
            }
        }
    }

    private suspend fun neu(typ: BuchungsTyp): StempelErgebnis {
        val jetzt = zeit.jetzt()
        val buchung = Zeitbuchung(ids.neu(), jetzt, null, zeit.zone(), typ)
        dao.speichere(buchung.toEntity(jetzt, jetzt))
        return StempelErgebnis.Ok(buchung)
    }
}
