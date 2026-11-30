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

/** Ergebnis von [ZeitbuchungRepository.korrigieren]. */
enum class Korrektur {
    OK,

    /** Es gibt bereits eine andere offene Arbeitsbuchung. */
    BEREITS_OFFEN,
}

interface ZeitbuchungRepository {
    val alle: Flow<List<Zeitbuchung>>
    val offene: Flow<List<Zeitbuchung>>

    suspend fun kommen(): StempelErgebnis
    suspend fun pauseStarten(): StempelErgebnis
    suspend fun pauseBeenden(): StempelErgebnis

    /** Beendet offene Pause und offene Arbeitsbuchung. */
    suspend fun gehen(): StempelErgebnis

    /** Neu anlegen oder bearbeiten, ohne Prüfung (Rückgängig, Import). */
    suspend fun speichern(buchung: Zeitbuchung)

    /**
     * Von Hand bearbeitete Buchung speichern, in einer Transaktion: Es darf nur eine offene
     * Arbeitsbuchung geben. Bekommt eine bisher offene Arbeitsbuchung ein Ende, werden offene
     * Pausen wie bei [beenden] mit beendet.
     */
    suspend fun korrigieren(buchung: Zeitbuchung): Korrektur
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

    /**
     * Ändert die gespeicherten Einstellungen (lesen, ändern, schreiben in einer Transaktion):
     * Auch gleichzeitige Änderungen gehen nicht verloren. Vor der Einrichtung: keine Wirkung.
     */
    suspend fun aendereEinstellungen(aenderung: (Einstellungen) -> Einstellungen)

    /**
     * Neuer Stichtag. Beginnt das älteste Arbeitszeitmodell später, wird es in derselben
     * Transaktion auf den Stichtag vorgezogen, damit ab dem Stichtag ein Soll existiert.
     */
    suspend fun setzeStichtag(stichtag: LocalDate)

    /** Speichert ohne Prüfung (Einrichtung, Import, Tests); für neue Modelle [modellHinzufuegen]. */
    suspend fun speichereModell(modell: Arbeitszeitmodell)

    /** @return `false`, wenn an diesem Datum schon ein Modell beginnt (dann wird nichts gespeichert) */
    suspend fun modellHinzufuegen(modell: Arbeitszeitmodell): Boolean

    /** @return `false` für das letzte verbleibende Modell – ohne Modell gäbe es kein Soll */
    suspend fun loescheModell(id: String): Boolean

    suspend fun speichereJahreskonfig(konfig: Jahreskonfig)

    /** Wie [aendereEinstellungen] für die Jahreskonfiguration von [jahr] (ohne Eintrag: Standardwerte). */
    suspend fun aendereJahreskonfig(jahr: Int, aenderung: (Jahreskonfig) -> Jahreskonfig)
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
