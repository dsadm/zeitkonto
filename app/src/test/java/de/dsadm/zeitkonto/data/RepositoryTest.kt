package de.dsadm.zeitkonto.data

import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.Korrektur
import de.dsadm.zeitkonto.data.repository.KontoRepositoryImpl
import de.dsadm.zeitkonto.data.repository.StempelErgebnis
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Jahreskonfig
import de.dsadm.zeitkonto.domain.model.PausenRegel
import de.dsadm.zeitkonto.domain.model.PausenStufe
import de.dsadm.zeitkonto.domain.model.RegionaleFeiertage
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.MonthDay

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private lateinit var db: ZeitkontoDatabase
    private val zeit = TestZeitgeber()
    private val ids = TestIds()
    private lateinit var buchungen: ZeitbuchungRepository
    private lateinit var abwesenheiten: AbwesenheitRepository
    private lateinit var konfig: KonfigurationRepository
    private lateinit var konto: KontoRepositoryImpl
    private val kontoScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val einstellungen = Einstellungen(stichtag = LocalDate.of(2026, 1, 1))
    private val modell = Arbeitszeitmodell.gleichverteilt(
        "m1", LocalDate.of(2026, 1, 1), Duration.ofHours(40),
        setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
    )

    @Before
    fun setUp() {
        db = inMemoryDb()
        buchungen = ZeitbuchungRepository(db, zeit, ids)
        abwesenheiten = AbwesenheitRepository(db, zeit, ids)
        konfig = KonfigurationRepository(db, zeit, ids)
        konto = KontoRepositoryImpl(konfig, buchungen, abwesenheiten, kontoScope)
    }

    @After
    fun tearDown() {
        runBlocking { kontoScope.coroutineContext.job.cancelAndJoin() }
        db.close()
    }

    @Test
    fun `Kommen, Pause, Gehen ergibt korrekte Buchungen`() = runTest {
        assertThat(buchungen.kommen()).isInstanceOf(StempelErgebnis.Ok::class.java)
        assertThat(buchungen.kommen()).isEqualTo(StempelErgebnis.BereitsAnwesend)
        zeit.vor(Duration.ofHours(4))
        assertThat(buchungen.pauseStarten()).isInstanceOf(StempelErgebnis.Ok::class.java)
        assertThat(buchungen.pauseStarten()).isEqualTo(StempelErgebnis.BereitsInPause)
        zeit.vor(Duration.ofMinutes(45))
        buchungen.pauseBeenden()
        zeit.vor(Duration.ofHours(4))
        assertThat(buchungen.gehen()).isInstanceOf(StempelErgebnis.Ok::class.java)
        assertThat(buchungen.gehen()).isEqualTo(StempelErgebnis.NichtAnwesend)

        val alle = buchungen.alle.first()
        assertThat(alle.map { it.typ }).containsExactly(BuchungsTyp.ARBEIT, BuchungsTyp.PAUSE)
        assertThat(alle.none { it.offen }).isTrue()
        assertThat(alle.first().zeitzone).isEqualTo(BERLIN)
    }

    @Test
    fun `Gehen schliesst offene Pause`() = runTest {
        buchungen.kommen()
        zeit.vor(Duration.ofHours(3))
        buchungen.pauseStarten()
        zeit.vor(Duration.ofMinutes(20))
        buchungen.gehen()
        assertThat(buchungen.offene.first()).isEmpty()
    }

    @Test
    fun `Pause ohne Kommen wird abgelehnt`() = runTest {
        assertThat(buchungen.pauseStarten()).isEqualTo(StempelErgebnis.NichtAnwesend)
        assertThat(buchungen.pauseBeenden()).isEqualTo(StempelErgebnis.KeinePause)
    }

    @Test
    fun `Soft-Delete blendet Buchung aus, Datensatz bleibt erhalten`() = runTest {
        val ok = buchungen.kommen() as StempelErgebnis.Ok
        buchungen.loeschen(ok.buchung.id)
        assertThat(buchungen.alle.first()).isEmpty()
        val roh = db.zeitbuchungDao().nachId(ok.buchung.id)
        assertThat(roh).isNotNull()
        assertThat(roh!!.deletedAt).isNotNull()
    }

    @Test
    fun `Bearbeiten behaelt createdAt und setzt updatedAt`() = runTest {
        val ok = buchungen.kommen() as StempelErgebnis.Ok
        val erstellt = db.zeitbuchungDao().nachId(ok.buchung.id)!!.createdAt
        zeit.vor(Duration.ofHours(1))
        buchungen.speichern(ok.buchung.copy(notiz = "korrigiert", ende = zeit.jetzt()))
        val neu = db.zeitbuchungDao().nachId(ok.buchung.id)!!
        assertThat(neu.createdAt).isEqualTo(erstellt)
        assertThat(neu.updatedAt).isEqualTo(zeit.jetzt())
        assertThat(neu.notiz).isEqualTo("korrigiert")
    }

    @Test
    fun `Einstellungen werden vollstaendig gespeichert und gelesen`() = runTest {
        assertThat(konfig.einstellungen.first()).isNull()
        val e = Einstellungen(
            bundesland = Bundesland.SACHSEN,
            regionaleFeiertage = RegionaleFeiertage(false, true, true),
            sondertagregel = Sondertagregel.FREI,
            pausenRegel = PausenRegel(
                aktiv = false,
                stufen = listOf(PausenStufe(Duration.ofHours(6), Duration.ofMinutes(30)), PausenStufe(Duration.ofHours(9), Duration.ofMinutes(45))),
            ),
            maxTagesarbeitszeit = Duration.ofHours(11),
            saldoObergrenze = Duration.ofHours(60),
            startsaldo = Duration.ofMinutes(-95),
            stichtag = LocalDate.of(2026, 7, 15),
            urlaubsanspruchJahr = 28.5,
            eintrittsdatum = LocalDate.of(2026, 7, 15),
            verfallResturlaub = MonthDay.of(6, 30),
            verfallHinweisVorlaufTage = 30,
        )
        konfig.speichereEinstellungen(e)
        assertThat(konfig.einstellungen.first()).isEqualTo(e)
    }

    @Test
    fun `Abwesenheit fuer Zeitraum laesst Wochenende und Feiertage aus`() = runTest {
        konfig.speichereEinstellungen(einstellungen)
        konfig.speichereModell(modell)
        // 30.05.–07.06.2026, Fronleichnam 04.06. in BW
        val neu = abwesenheiten.eintragen(LocalDate.of(2026, 5, 30), LocalDate.of(2026, 6, 7), AbwesenheitsTyp.URLAUB)
        assertThat(neu.map { it.datum.dayOfMonth }).containsExactly(1, 2, 3, 5).inOrder()
        assertThat(neu.map { it.blockId }.toSet()).hasSize(1)

        abwesenheiten.loescheBlock(neu.first().blockId!!)
        assertThat(abwesenheiten.alle.first()).isEmpty()
    }

    @Test
    fun `Abwesenheit ersetzen in einem Schritt`() = runTest {
        konfig.speichereEinstellungen(einstellungen)
        konfig.speichereModell(modell)
        val alt = abwesenheiten.eintragen(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 3), AbwesenheitsTyp.URLAUB)
        val block = Ersetzung(alt.first().blockId!!, istBlock = true)

        // Überlappend verlängern: danach nur die neue Fassung, kein Tag doppelt
        val neu = abwesenheiten.eintragen(LocalDate.of(2026, 6, 2), LocalDate.of(2026, 6, 8), AbwesenheitsTyp.URLAUB, ersetzt = block)
        val stand = abwesenheiten.alle.first()
        assertThat(stand.map { it.datum.dayOfMonth }).containsExactly(2, 3, 5, 8)
        assertThat(stand.map { it.blockId }.toSet()).containsExactly(neu.first().blockId)

        // Ohne Arbeitstag wird nichts ersetzt: die bisherige Fassung bleibt
        val ersetzt = Ersetzung(neu.first().blockId!!, istBlock = true)
        assertThat(abwesenheiten.eintragen(LocalDate.of(2026, 6, 6), LocalDate.of(2026, 6, 7), AbwesenheitsTyp.URLAUB, ersetzt = ersetzt)).isEmpty()
        assertThat(abwesenheiten.alle.first()).hasSize(4)

        // Einzeltag ersetzen
        val einzel = Ersetzung(stand.first { it.datum.dayOfMonth == 8 }.id, istBlock = false)
        abwesenheiten.eintragen(LocalDate.of(2026, 6, 9), LocalDate.of(2026, 6, 9), AbwesenheitsTyp.KRANK, ersetzt = einzel)
        assertThat(abwesenheiten.alle.first().map { it.datum.dayOfMonth }).containsExactly(2, 3, 5, 9)
    }

    @Test
    fun `Arbeitszeitmodelle - kein Datum doppelt, das letzte bleibt`() = runTest {
        konfig.einrichtungAbschliessen(einstellungen, modell, Jahreskonfig(2026))
        assertThat(konfig.modellHinzufuegen(modell.copy(id = "m2"))).isFalse() // gleiches gültig ab
        assertThat(konfig.modellHinzufuegen(modell.copy(id = "m2", gueltigAb = LocalDate.of(2026, 7, 1)))).isTrue()
        assertThat(konfig.modelle.first()).hasSize(2)

        assertThat(konfig.loescheModell("m1")).isTrue()
        assertThat(konfig.loescheModell("m2")).isFalse() // letztes Modell
        assertThat(konfig.modelle.first().map { it.id }).containsExactly("m2")
    }

    @Test
    fun `Stichtag vor dem aeltesten Modell zieht das Modell mit`() = runTest {
        konfig.einrichtungAbschliessen(einstellungen, modell, Jahreskonfig(2026))
        konfig.setzeStichtag(LocalDate.of(2025, 11, 1))
        assertThat(konfig.einstellungen.first()!!.stichtag).isEqualTo(LocalDate.of(2025, 11, 1))
        assertThat(konfig.modelle.first().single().gueltigAb).isEqualTo(LocalDate.of(2025, 11, 1))

        // Späterer Stichtag lässt das Modell, wo es ist
        konfig.setzeStichtag(LocalDate.of(2026, 3, 1))
        assertThat(konfig.modelle.first().single().gueltigAb).isEqualTo(LocalDate.of(2025, 11, 1))
    }

    @Test
    fun `Gleichzeitige Aenderungen der Einstellungen gehen nicht verloren`() = runTest {
        konfig.einrichtungAbschliessen(einstellungen, modell, Jahreskonfig(2026))
        coroutineScope {
            launch(Dispatchers.Default) { konfig.aendereEinstellungen { it.copy(startsaldo = Duration.ofHours(3)) } }
            launch(Dispatchers.Default) { konfig.aendereEinstellungen { it.copy(urlaubsanspruchJahr = 25.0) } }
            launch(Dispatchers.Default) { konfig.aendereJahreskonfig(2026) { it.copy(bereitsGenommen = 2.0) } }
            launch(Dispatchers.Default) { konfig.aendereJahreskonfig(2026) { it.copy(uebertragVorjahr = 1.5) } }
        }
        val e = konfig.einstellungen.first()!!
        assertThat(e.startsaldo).isEqualTo(Duration.ofHours(3))
        assertThat(e.urlaubsanspruchJahr).isEqualTo(25.0)
        assertThat(konfig.jahreskonfigs.first()).containsExactly(Jahreskonfig(2026, null, 1.5, 2.0))
    }

    @Test
    fun `Buchung korrigieren - nur eine offene Arbeit, Beenden schliesst offene Pause`() = runTest {
        konfig.speichereEinstellungen(einstellungen)
        buchungen.kommen()
        zeit.vor(Duration.ofHours(4))
        buchungen.pauseStarten()
        val offen = buchungen.offene.first().single { it.typ == BuchungsTyp.ARBEIT }

        val zweite = offen.copy(id = "neu", beginn = offen.beginn.minusSeconds(3600))
        assertThat(buchungen.korrigieren(zweite)).isEqualTo(Korrektur.BEREITS_OFFEN)
        assertThat(buchungen.alle.first().map { it.id }).doesNotContain("neu")

        // Ende nachtragen: Arbeit und die offene Pause werden in einem Schritt beendet
        assertThat(buchungen.korrigieren(offen.copy(ende = zeit.aktuell.plusSeconds(3600)))).isEqualTo(Korrektur.OK)
        assertThat(buchungen.offene.first()).isEmpty()
    }

    @Test
    fun `Homeoffice und Jahreskonfig ueberschreiben bestehende Zeile`() = runTest {
        val tag = LocalDate.of(2026, 11, 25)
        konfig.setzeHomeoffice(tag, true)
        konfig.setzeHomeoffice(tag, false)
        konfig.setzeHomeoffice(tag, true)
        assertThat(konfig.tagesinfos.first()).hasSize(1)
        assertThat(konfig.tagesinfos.first().single().homeoffice).isTrue()

        konfig.speichereJahreskonfig(Jahreskonfig(2026, bereitsGenommen = 3.0))
        konfig.speichereJahreskonfig(Jahreskonfig(2026, uebertragVorjahr = 2.5, bereitsGenommen = 4.0))
        assertThat(konfig.jahreskonfigs.first()).containsExactly(Jahreskonfig(2026, null, 2.5, 4.0))
    }

    @Test
    fun `Vergessene Buchung beenden - offene Pause erhaelt Mindestpause, spaetere wird geloescht`() = runTest {
        konfig.speichereEinstellungen(einstellungen)
        buchungen.kommen() // 08:00
        zeit.vor(Duration.ofHours(4))
        buchungen.pauseStarten() // 12:00, nie beendet
        val arbeit = buchungen.alle.first().first { it.typ == BuchungsTyp.ARBEIT }
        buchungen.beenden(arbeit.id, arbeit.beginn.plus(Duration.ofHours(8)))
        val alle = buchungen.alle.first()
        assertThat(alle.none { it.offen }).isTrue()
        val pause = alle.single { it.typ == BuchungsTyp.PAUSE }
        assertThat(Duration.between(pause.beginn, pause.ende)).isEqualTo(Duration.ofMinutes(30))

        // Pause nach dem neuen Ende wird verworfen
        zeit.vor(Duration.ofHours(1))
        buchungen.kommen()
        zeit.vor(Duration.ofHours(1))
        buchungen.pauseStarten()
        val zweite = buchungen.offene.first().first { it.typ == BuchungsTyp.ARBEIT }
        buchungen.beenden(zweite.id, zweite.beginn.plus(Duration.ofMinutes(30)))
        assertThat(buchungen.alle.first().count { it.typ == BuchungsTyp.PAUSE }).isEqualTo(1)
    }

    @Test
    fun `Geloeschte Buchung laesst sich wiederherstellen, auch ohne Dauer`() = runTest {
        buchungen.kommen()
        buchungen.gehen() // gleiche Uhrzeit: Dauer 0 – speichern() würde das ablehnen
        val id = buchungen.alle.first().single().id
        buchungen.loeschen(id)
        assertThat(buchungen.alle.first()).isEmpty()
        buchungen.wiederherstellen(id)
        assertThat(buchungen.alle.first().map { it.id }).containsExactly(id)
    }

    @Test
    fun `Einrichtung abschliessen ersetzt vorhandene Modelle`() = runTest {
        konfig.speichereModell(modell)
        val neu = modell.copy(id = "m2", gueltigAb = LocalDate.of(2026, 7, 1))
        konfig.einrichtungAbschliessen(einstellungen.copy(stichtag = LocalDate.of(2026, 7, 1)), neu, Jahreskonfig(2026, bereitsGenommen = 5.0))
        assertThat(konfig.modelle.first().map { it.id }).containsExactly("m2")
        assertThat(konfig.einstellungen.first()?.stichtag).isEqualTo(LocalDate.of(2026, 7, 1))
        assertThat(konfig.jahreskonfigs.first().single().bereitsGenommen).isEqualTo(5.0)
    }

    @Test
    fun `Alle Abnehmer teilen ein Zeitkonto je Datenstand`(): Unit = runBlocking {
        konfig.speichereEinstellungen(einstellungen)
        konfig.speichereModell(modell)
        val erster = CompletableDeferred<Any>()
        val abnehmer = launch(Dispatchers.Default) { konto.konto.filterNotNull().collect { erster.complete(it) } }
        val a = withTimeout(10_000) { erster.await() }
        val b = withTimeout(10_000) { konto.konto.filterNotNull().first() }
        assertThat(b).isSameInstanceAs(a)
        abnehmer.cancel()
    }

    @Test
    fun `Zeitkonto liefert berechenbaren Saldo`() = runTest {
        assertThat(konto.kontoDaten.first()).isNull()
        konfig.speichereEinstellungen(einstellungen.copy(stichtag = LocalDate.of(2026, 11, 25), startsaldo = Duration.ofHours(5)))
        konfig.speichereModell(modell)
        buchungen.kommen()
        zeit.vor(Duration.ofHours(10)) // 10 h brutto -> 9:15 netto
        buchungen.gehen()
        abwesenheiten.eintragen(LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 26), AbwesenheitsTyp.GLEITTAG, Umfang.GANZ)

        // Lesen direkt nach dem Schreiben: frisch aus der Datenbank, nicht über den geteilten Strom
        val k = konto.aktuellesKonto()!!
        assertThat(k.saldo(LocalDate.of(2026, 11, 25)).saldo).isEqualTo(Duration.ofHours(5).plusMinutes(75))
        assertThat(k.saldo(LocalDate.of(2026, 11, 26)).saldo).isEqualTo(Duration.ofHours(-3).plusMinutes(75))
    }
}
