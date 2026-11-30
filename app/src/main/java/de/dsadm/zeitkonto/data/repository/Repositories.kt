package de.dsadm.zeitkonto.data.repository

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Ergebnis einer Stempelaktion. */
sealed interface StempelErgebnis {
    data class Ok(val buchung: Zeitbuchung) : StempelErgebnis
    data object BereitsAnwesend : StempelErgebnis
    data object NichtAnwesend : StempelErgebnis
    data object BereitsInPause : StempelErgebnis
    data object KeinePause : StempelErgebnis
}

interface ZeitbuchungRepository {
    val alle: Flow<List<Zeitbuchung>>
    val offene: Flow<List<Zeitbuchung>>

    suspend fun kommen(): StempelErgebnis
    suspend fun pauseStarten(): StempelErgebnis
    suspend fun pauseBeenden(): StempelErgebnis

    /** Beendet offene Pause und offene Arbeitsbuchung. */
    suspend fun gehen(): StempelErgebnis

    /** Neu anlegen oder bearbeiten (nachträgliche Korrektur). */
    suspend fun speichern(buchung: Zeitbuchung)
    suspend fun loeschen(id: String)

    /** Macht ein [loeschen] rückgängig (Soft-Delete aufheben). */
    suspend fun wiederherstellen(id: String)

    /**
     * Beendet eine offene (z. B. vergessene) Arbeitsbuchung zum Zeitpunkt [ende]. Ebenfalls
     * offene Pausen erhalten die Mindestpause der Pausenregel (höchstens bis [ende]);
     * Pausen, die erst nach [ende] beginnen, werden gelöscht.
     */
    suspend fun beenden(id: String, ende: Instant)
}

interface AbwesenheitRepository {
    val alle: Flow<List<Abwesenheit>>

    /**
     * Trägt eine Abwesenheit für einen Zeitraum ein; Wochenenden, freie Wochentage und
     * Feiertage werden ausgelassen. Alle Tage erhalten dieselbe blockId.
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
    ): List<Abwesenheit>

    suspend fun speichern(abwesenheit: Abwesenheit)
    suspend fun loeschen(id: String)
    suspend fun loescheBlock(blockId: String)
}

interface KonfigurationRepository {
    /** `null`, solange der Einrichtungsassistent nicht abgeschlossen ist. */
    val einstellungen: Flow<Einstellungen?>
    val modelle: Flow<List<Arbeitszeitmodell>>
    val jahreskonfigs: Flow<List<Jahreskonfig>>
    val tagesinfos: Flow<List<Tagesinfo>>

    suspend fun speichereEinstellungen(einstellungen: Einstellungen)
    suspend fun speichereModell(modell: Arbeitszeitmodell)
    suspend fun loescheModell(id: String)
    suspend fun speichereJahreskonfig(konfig: Jahreskonfig)
    suspend fun setzeHomeoffice(datum: LocalDate, homeoffice: Boolean)

    /**
     * Ergebnis des Einrichtungsassistenten speichern (eine Transaktion): Einstellungen, ein
     * Arbeitszeitmodell ab Stichtag (ersetzt vorhandene Modelle) und die Jahreskonfiguration
     * des Einstiegsjahrs.
     */
    suspend fun einrichtungAbschliessen(einstellungen: Einstellungen, modell: Arbeitszeitmodell, jahreskonfig: Jahreskonfig)
}

interface KontoRepository {
    /** Schnappschuss aller Daten für die Berechnung; `null` vor der Einrichtung. Fortlaufend, geteilt. */
    val kontoDaten: Flow<KontoDaten?>

    /**
     * Einmalige, frisch aus der Datenbank gelesene Abfrage – für Lesen direkt nach dem Schreiben.
     * [kontoDaten] kann dann noch kurz den Stand vor der Änderung liefern.
     */
    suspend fun aktuell(): KontoDaten? = kontoDaten.first()
}

/** Liefert Zeit und Zeitzone; in Tests ersetzbar. */
interface Zeitgeber {
    fun jetzt(): Instant
    fun zone(): java.time.ZoneId
    fun heute(): LocalDate = jetzt().atZone(zone()).toLocalDate()
}

fun interface IdGenerator {
    fun neu(): String
}
