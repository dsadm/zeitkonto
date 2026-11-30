package de.dsadm.zeitkonto.data.repository

import androidx.room.withTransaction
import de.dsadm.zeitkonto.data.db.TagesinfoEntity
import de.dsadm.zeitkonto.data.db.JahreskonfigEntity
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.db.toDomain
import de.dsadm.zeitkonto.data.db.toEntity
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.SollRechner
import de.dsadm.zeitkonto.domain.rechner.ZeitraumPlaner
import de.dsadm.zeitkonto.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZeitbuchungRepositoryImpl @Inject constructor(
    private val db: ZeitkontoDatabase,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) : ZeitbuchungRepository {
    private val dao = db.zeitbuchungDao()

    override val alle: Flow<List<Zeitbuchung>> = dao.beobachteAlle().map { l -> l.map { it.toDomain() } }
    override val offene: Flow<List<Zeitbuchung>> = dao.beobachteOffene().map { l -> l.map { it.toDomain() } }

    override suspend fun kommen(): StempelErgebnis = db.withTransaction {
        if (dao.offene().any { it.typ == BuchungsTyp.ARBEIT }) return@withTransaction StempelErgebnis.BereitsAnwesend
        neu(BuchungsTyp.ARBEIT)
    }

    override suspend fun pauseStarten(): StempelErgebnis = db.withTransaction {
        val offen = dao.offene()
        when {
            offen.none { it.typ == BuchungsTyp.ARBEIT } -> StempelErgebnis.NichtAnwesend
            offen.any { it.typ == BuchungsTyp.PAUSE } -> StempelErgebnis.BereitsInPause
            else -> neu(BuchungsTyp.PAUSE)
        }
    }

    override suspend fun pauseBeenden(): StempelErgebnis = db.withTransaction {
        val pause = dao.offene().firstOrNull { it.typ == BuchungsTyp.PAUSE }
            ?: return@withTransaction StempelErgebnis.KeinePause
        val jetzt = zeit.jetzt()
        val geschlossen = pause.copy(ende = jetzt, updatedAt = jetzt)
        dao.speichere(geschlossen)
        StempelErgebnis.Ok(geschlossen.toDomain())
    }

    override suspend fun gehen(): StempelErgebnis = db.withTransaction {
        val offen = dao.offene()
        val arbeit = offen.lastOrNull { it.typ == BuchungsTyp.ARBEIT }
            ?: return@withTransaction StempelErgebnis.NichtAnwesend
        val jetzt = zeit.jetzt()
        offen.filter { it.typ == BuchungsTyp.PAUSE }.forEach { dao.speichere(it.copy(ende = jetzt, updatedAt = jetzt)) }
        val geschlossen = arbeit.copy(ende = jetzt, updatedAt = jetzt)
        dao.speichere(geschlossen)
        StempelErgebnis.Ok(geschlossen.toDomain())
    }

    override suspend fun speichern(buchung: Zeitbuchung) {
        val ende = buchung.ende
        require(ende == null || ende.isAfter(buchung.beginn)) { "Ende muss nach Beginn liegen" }
        val jetzt = zeit.jetzt()
        val alt = dao.nachId(buchung.id)
        dao.speichere(buchung.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt))
    }

    override suspend fun korrigieren(buchung: Zeitbuchung): Korrektur = db.withTransaction {
        val andereOffen = dao.offene().any { it.typ == BuchungsTyp.ARBEIT && it.id != buchung.id }
        if (buchung.offen && buchung.typ == BuchungsTyp.ARBEIT && andereOffen) return@withTransaction Korrektur.BEREITS_OFFEN
        val alt = dao.nachId(buchung.id)
        speichern(buchung)
        val ende = buchung.ende
        if (alt != null && alt.ende == null && alt.typ == BuchungsTyp.ARBEIT && ende != null) beenden(buchung.id, ende)
        Korrektur.OK
    }

    override suspend fun loeschen(id: String) = dao.loesche(id, zeit.jetzt())

    override suspend fun wiederherstellen(id: String) = dao.wiederherstellen(id, zeit.jetzt())

    override suspend fun beenden(id: String, ende: Instant) = db.withTransaction {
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

@Singleton
class AbwesenheitRepositoryImpl @Inject constructor(
    private val db: ZeitkontoDatabase,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) : AbwesenheitRepository {
    private val dao = db.abwesenheitDao()

    override val alle: Flow<List<Abwesenheit>> = dao.beobachteAlle().map { l -> l.map { it.toDomain() } }

    override suspend fun eintragen(
        von: LocalDate,
        bis: LocalDate,
        typ: AbwesenheitsTyp,
        umfang: Umfang,
        stunden: Duration?,
        notiz: String?,
        ersetzt: Ersetzung?,
    ): List<Abwesenheit> = db.withTransaction {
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

    override suspend fun speichern(abwesenheit: Abwesenheit) {
        val jetzt = zeit.jetzt()
        val alt = dao.nachId(abwesenheit.id)
        dao.speichere(listOf(abwesenheit.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt)))
    }

    override suspend fun loeschen(id: String) = dao.loesche(id, zeit.jetzt())
    override suspend fun loescheBlock(blockId: String) = dao.loescheBlock(blockId, zeit.jetzt())
}

@Singleton
class KonfigurationRepositoryImpl @Inject constructor(
    private val db: ZeitkontoDatabase,
    private val zeit: Zeitgeber,
    private val ids: IdGenerator,
) : KonfigurationRepository {
    override val einstellungen: Flow<Einstellungen?> = db.einstellungenDao().beobachte().map { it?.toDomain() }
    override val modelle: Flow<List<Arbeitszeitmodell>> =
        db.arbeitszeitmodellDao().beobachteAlle().map { l -> l.map { it.toDomain() } }
    override val jahreskonfigs: Flow<List<Jahreskonfig>> =
        db.jahreskonfigDao().beobachteAlle().map { l -> l.map { it.toDomain() } }
    override val tagesinfos: Flow<List<Tagesinfo>> =
        db.tagesinfoDao().beobachteAlle().map { l -> l.map { it.toDomain() } }

    override suspend fun speichereEinstellungen(einstellungen: Einstellungen) {
        val dao = db.einstellungenDao()
        val jetzt = zeit.jetzt()
        val alt = dao.lade()
        dao.speichere(einstellungen.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt))
    }

    override suspend fun speichereModell(modell: Arbeitszeitmodell) {
        val dao = db.arbeitszeitmodellDao()
        val jetzt = zeit.jetzt()
        val alt = dao.nachId(modell.id)
        dao.speichere(modell.toEntity(createdAt = alt?.createdAt ?: jetzt, updatedAt = jetzt))
    }

    override suspend fun aendereEinstellungen(aenderung: (Einstellungen) -> Einstellungen) = db.withTransaction {
        val e = db.einstellungenDao().lade()?.toDomain() ?: return@withTransaction
        speichereEinstellungen(aenderung(e))
    }

    override suspend fun setzeStichtag(stichtag: LocalDate) = db.withTransaction {
        aendereEinstellungen { it.copy(stichtag = stichtag) }
        val aeltestes = db.arbeitszeitmodellDao().beobachteAlle().first().minByOrNull { it.gueltigAb }?.toDomain()
        if (aeltestes != null && aeltestes.gueltigAb.isAfter(stichtag)) speichereModell(aeltestes.copy(gueltigAb = stichtag))
    }

    override suspend fun modellHinzufuegen(modell: Arbeitszeitmodell): Boolean = db.withTransaction {
        if (db.arbeitszeitmodellDao().beobachteAlle().first().any { it.gueltigAb == modell.gueltigAb }) return@withTransaction false
        speichereModell(modell)
        true
    }

    override suspend fun loescheModell(id: String): Boolean = db.withTransaction {
        val dao = db.arbeitszeitmodellDao()
        val alle = dao.beobachteAlle().first()
        if (alle.size <= 1 || alle.none { it.id == id }) return@withTransaction false
        dao.loesche(id, zeit.jetzt())
        true
    }

    override suspend fun aendereJahreskonfig(jahr: Int, aenderung: (Jahreskonfig) -> Jahreskonfig) = db.withTransaction {
        val basis = db.jahreskonfigDao().nachJahr(jahr)?.takeIf { it.deletedAt == null }?.toDomain() ?: Jahreskonfig(jahr)
        speichereJahreskonfig(aenderung(basis))
    }

    override suspend fun speichereJahreskonfig(konfig: Jahreskonfig) = db.withTransaction {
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

    override suspend fun einrichtungAbschliessen(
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

    override suspend fun setzeHomeoffice(datum: LocalDate, homeoffice: Boolean) = db.withTransaction {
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

@Singleton
class KontoRepositoryImpl @Inject constructor(
    konfiguration: KonfigurationRepository,
    buchungen: ZeitbuchungRepository,
    abwesenheiten: AbwesenheitRepository,
    @AppScope scope: CoroutineScope,
) : KontoRepository {
    /*
     * Einmal geteilt statt kalt: Sonst startet jeder Abnehmer (App, MainViewModel, jeder Screen)
     * eigene Room-Abfragen über alle Tabellen und mappt alle Buchungen neu – auch beim Öffnen
     * eines Tages und bei jeder Änderung mehrfach. Neue Abnehmer bekommen den letzten Stand sofort.
     * replayExpiration 0: ohne Abnehmer wird nichts Veraltetes zwischengespeichert.
     */
    private val frisch: Flow<KontoDaten?> = combine(
        konfiguration.einstellungen,
        konfiguration.modelle,
        buchungen.alle,
        abwesenheiten.alle,
        combine(konfiguration.tagesinfos, konfiguration.jahreskonfigs) { t, j -> t to j },
    ) { einst, modelle, b, a, (tagesinfos, jahreskonfigs) ->
        einst?.let { KontoDaten(it, modelle, b, a, tagesinfos, jahreskonfigs) }
    }

    override val kontoDaten: Flow<KontoDaten?> =
        frisch.shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0), replay = 1)

    override suspend fun aktuell(): KontoDaten? = frisch.first()
}
