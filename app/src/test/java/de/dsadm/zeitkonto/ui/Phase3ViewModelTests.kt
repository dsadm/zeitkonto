package de.dsadm.zeitkonto.ui

import de.dsadm.zeitkonto.data.backup.SicherungPreferences
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungFehler
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungSchritt
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungViewModel
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenViewModel
import de.dsadm.zeitkonto.ui.kalender.KalenderViewModel
import de.dsadm.zeitkonto.ui.tag.EditorFehler
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.ui.tag.TagViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class EinrichtungViewModelTest : ViewModelTestBasis(einrichten = false) {

    private fun vm(handle: SavedStateHandle = SavedStateHandle()) = EinrichtungViewModel(handle, konfig, zeit, ids).verwaltet()

    @Test
    fun `Schritt und Eingaben ueberleben das Beenden des Prozesses`() {
        val handle = SavedStateHandle()
        val vm = vm(handle)
        vm.uiState.warteAuf { !it.laden }
        vm.weiter()
        vm.arbeitstagUmschalten(DayOfWeek.FRIDAY)
        vm.weiter()
        vm.aendern { it.copy(bundesland = Bundesland.BAYERN) }
        vm.weiter()
        vm.aendern { it.copy(urlaubsanspruchText = "28") }
        val vorher = vm.uiState.warteAuf { it.schritt == EinrichtungSchritt.URLAUB && it.formular.urlaubsanspruchText == "28" }
        handle.getStateFlow<String?>("einrichtung_entwurf", null).warteAuf { it?.contains("\"28\"") == true }

        // Neues ViewModel mit demselben gesicherten Zustand – wie nach einem Prozessende
        val neu = vm(handle).uiState.warteAuf { !it.laden }
        assertThat(neu.schritt).isEqualTo(EinrichtungSchritt.URLAUB)
        assertThat(neu.formular).isEqualTo(vorher.formular)
        assertThat(neu.formular.modell.arbeitstage).doesNotContain(DayOfWeek.FRIDAY)
        assertThat(neu.vorschau).isEqualTo(vorher.vorschau)
    }

    @Test
    fun `Abschliessen vor fertigem Laden speichert nichts`() {
        val vm = vm()
        // Direkt nach dem Erzeugen lädt das ViewModel noch
        assertThat(vm.uiState.value.laden).isTrue()
        vm.abschliessen()
        val s = vm.uiState.warteAuf { !it.laden }
        assertThat(s.fertig).isFalse()
        assertThat(s.speichert).isFalse()
        assertThat(runBlocking { konfig.einstellungen.first() }).isNull()
    }

    @Test
    fun `Zurueck geht einen Schritt zurueck, im ersten Schritt nicht weiter`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.zurueck()
        assertThat(vm.uiState.value.schritt).isEqualTo(EinrichtungSchritt.WILLKOMMEN)
        vm.weiter()
        vm.weiter()
        vm.uiState.warteAuf { it.schritt == EinrichtungSchritt.BUNDESLAND }
        vm.zurueck()
        assertThat(vm.uiState.value.schritt).isEqualTo(EinrichtungSchritt.ARBEITSZEIT)
    }

    @Test
    fun `Aus der Zusammenfassung aendern und mit Weiter direkt zurueck`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.zuSchritt(EinrichtungSchritt.URLAUB)
        val offen = vm.uiState.warteAuf { it.schritt == EinrichtungSchritt.URLAUB }
        assertThat(offen.ausZusammenfassung).isTrue()
        vm.aendern { it.copy(urlaubsanspruchText = "28") }
        vm.weiter()
        val zurueck = vm.uiState.warteAuf { it.schritt == EinrichtungSchritt.ZUSAMMENFASSUNG }
        assertThat(zurueck.ausZusammenfassung).isFalse()
        assertThat(zurueck.formular.urlaubsanspruchText).isEqualTo("28")
    }

    @Test
    fun `Stichtag im Folgejahr markiert den Urlaubsschritt, auch nach dem Sprung dorthin`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.aendern { it.copy(eintrittImJahr = true, eintrittsdatum = LocalDate.of(2026, 11, 1)) }
        vm.zuSchritt(EinrichtungSchritt.ZEITKONTO)
        vm.aendern { it.copy(stichtag = LocalDate.of(2027, 1, 4)) }
        vm.weiter()
        val summe = vm.uiState.warteAuf { it.schritt == EinrichtungSchritt.ZUSAMMENFASSUNG }
        assertThat(summe.fehler).containsExactly(EinrichtungFehler.EINTRITTSDATUM)
        assertThat(summe.fehler.map { it.schritt }).containsExactly(EinrichtungSchritt.URLAUB)

        vm.abschliessen()
        vm.zuSchritt(EinrichtungSchritt.URLAUB)
        val urlaub = vm.uiState.warteAuf { it.schritt == EinrichtungSchritt.URLAUB }
        assertThat(urlaub.fehler).containsExactly(EinrichtungFehler.EINTRITTSDATUM)
    }

    @Test
    fun `Assistent komplett durchlaufen und speichern`() {
        val vm = vm()
        val start = vm.uiState.warteAuf { !it.laden }
        assertThat(start.schritt).isEqualTo(EinrichtungSchritt.WILLKOMMEN)
        assertThat(start.formular.stichtag).isEqualTo(LocalDate.of(2026, 11, 25))
        vm.weiter()

        // Arbeitszeit: ungültige Wochenstunden blockieren
        vm.aendern { it.copy(modell = it.modell.copy(wochenstundenText = "abc")) }
        vm.weiter()
        assertThat(vm.uiState.value.schritt).isEqualTo(EinrichtungSchritt.ARBEITSZEIT)
        assertThat(vm.uiState.value.fehler).contains(EinrichtungFehler.WOCHENSTUNDEN)
        vm.aendern { it.copy(modell = it.modell.copy(wochenstundenText = "38,5")) }
        assertThat(vm.uiState.value.fehler).isEmpty()
        assertThat(vm.uiState.value.vorschau?.stundenJeTag?.get(DayOfWeek.MONDAY)).isEqualTo(Duration.ofMinutes(462))
        vm.weiter()

        assertThat(vm.uiState.value.schritt).isEqualTo(EinrichtungSchritt.BUNDESLAND)
        vm.aendern { it.copy(bundesland = Bundesland.SACHSEN) }
        vm.weiter()

        // Urlaub: Eintritt ohne Datum blockiert, anteiliger Anspruch in der Vorschau
        vm.aendern { it.copy(urlaubsanspruchText = "28", eintrittImJahr = true, uebertragText = "2,5") }
        vm.weiter()
        assertThat(vm.uiState.value.fehler).containsExactly(EinrichtungFehler.EINTRITTSDATUM)
        vm.aendern { it.copy(eintrittsdatum = LocalDate.of(2026, 7, 15)) }
        assertThat(vm.uiState.value.vorschau?.anspruchEinstiegsjahr).isEqualTo(12.0) // 28 × 5/12 = 11,67 → 12
        vm.weiter()

        assertThat(vm.uiState.value.schritt).isEqualTo(EinrichtungSchritt.ZEITKONTO)
        vm.aendern { it.copy(startsaldoText = "-3:30") }
        vm.weiter()
        assertThat(vm.uiState.value.letzterSchritt).isTrue()

        vm.abschliessen()
        vm.uiState.warteAuf { it.fertig }

        runBlocking {
            val e = konfig.einstellungen.first()!!
            assertThat(e.bundesland).isEqualTo(Bundesland.SACHSEN)
            assertThat(e.startsaldo).isEqualTo(Duration.ofMinutes(-210))
            assertThat(e.urlaubsanspruchJahr).isEqualTo(28.0)
            assertThat(e.eintrittsdatum).isEqualTo(LocalDate.of(2026, 7, 15))
            assertThat(e.stichtag).isEqualTo(LocalDate.of(2026, 11, 25))
            val m = konfig.modelle.first().single()
            assertThat(m.wochenstunden).isEqualTo(Duration.ofMinutes(2310))
            assertThat(m.gueltigAb).isEqualTo(LocalDate.of(2026, 11, 25))
            assertThat(konfig.jahreskonfigs.first().single().uebertragVorjahr).isEqualTo(2.5)
        }
    }

    @Test
    fun `Negativer Uebertrag aus dem Vorjahr wird angenommen`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        repeat(3) { vm.weiter() }
        assertThat(vm.uiState.value.schritt).isEqualTo(EinrichtungSchritt.URLAUB)
        vm.aendern { it.copy(uebertragText = "-2") }
        vm.weiter()
        assertThat(vm.uiState.value.fehler).doesNotContain(EinrichtungFehler.UEBERTRAG)
        assertThat(vm.uiState.value.schritt).isEqualTo(EinrichtungSchritt.ZEITKONTO)
    }

    @Test
    fun `Individuelle Tagesstunden`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.individuellUmschalten(true)
        assertThat(vm.uiState.value.formular.modell.tagesstundenText[DayOfWeek.MONDAY]).isEqualTo("8:00")
        vm.aendern { f ->
            f.copy(modell = f.modell.copy(tagesstundenText = f.modell.tagesstundenText + mapOf(
                DayOfWeek.MONDAY to "9:00", DayOfWeek.TUESDAY to "9", DayOfWeek.WEDNESDAY to "9:00",
                DayOfWeek.THURSDAY to "9:00", DayOfWeek.FRIDAY to "4:00",
            )))
        }
        assertThat(vm.uiState.value.vorschau?.wochenstunden).isEqualTo(Duration.ofHours(40))
        vm.arbeitstagUmschalten(DayOfWeek.FRIDAY)
        assertThat(vm.uiState.value.vorschau?.wochenstunden).isEqualTo(Duration.ofHours(36))
    }
}

@RunWith(RobolectricTestRunner::class)
class EinrichtungVorbelegungTest : ViewModelTestBasis() {
    @Test
    fun `Vorhandene Konfiguration wird vorbelegt`() {
        blockierend { konfig.speichereEinstellungen(konfig.einstellungen.first()!!.copy(bundesland = Bundesland.HESSEN)) }
        val s = EinrichtungViewModel(SavedStateHandle(), konfig, zeit, ids).verwaltet().uiState.warteAuf { !it.laden }
        assertThat(s.formular.bundesland).isEqualTo(Bundesland.HESSEN)
        assertThat(s.formular.modell.wochenstundenText).isEqualTo("40:00")
        assertThat(s.formular.modell.individuell).isFalse()
    }
}

@RunWith(RobolectricTestRunner::class)
class MainViewModelTest : ViewModelTestBasis() {
    private fun vm(handle: SavedStateHandle = SavedStateHandle()) = MainViewModel(handle, konfig, konto, buchungen, zeit).verwaltet()

    @Test
    fun `Zustand bereit nach Einrichtung`() {
        assertThat(vm().zustand.warteAuf { it != AppZustand.LADEN }).isEqualTo(AppZustand.BEREIT)
    }

    @Test
    fun `Unlesbare Datenbank meldet Lesefehler statt abzustuerzen`() {
        val vm = vm()
        vm.zustand.warteAuf { it == AppZustand.BEREIT }
        // Wie nach einem Downgrade: ein Buchungstyp, den diese Version nicht kennt
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO zeitbuchung (id, beginn, ende, zeitzone, typ, notiz, created_at, updated_at, deleted_at) " +
                "VALUES ('x', 0, 1000, 'Europe/Berlin', 'UNBEKANNT', NULL, 0, 0, NULL)",
        )
        db.invalidationTracker.refreshVersionsAsync()
        assertThat(vm.zustand.warteAuf { it == AppZustand.LESEFEHLER }).isEqualTo(AppZustand.LESEFEHLER)
        assertThat(konto.lesefehler.value).isTrue()
    }

    @Test
    fun `Laufende Nachtschicht fragt nicht nach dem Ausstempeln`() {
        blockierend { buchungen.speichern(Zeitbuchung("nacht", um(25, 22), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(26, 6)
        val vm = vm()
        vm.zustand.warteAuf { it == AppZustand.BEREIT }
        // Der Dialog entsteht aus dem Datenstand; kurz warten, ob er doch kommt
        assertThat(runBlocking { withTimeoutOrNull(1_000) { vm.vergessen.first { it != null } } }).isNull()
    }

    @Test
    fun `Vergessene Buchung vom Vortag mit Vorschlag beenden`() {
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(24, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = vm()
        val d = vm.vergessen.warteAuf { it != null }!!
        assertThat(d.datum).isEqualTo(LocalDate.of(2026, 11, 24))
        assertThat(d.beginn).isEqualTo(LocalTime.of(8, 0))
        assertThat(d.vorschlag).isEqualTo(LocalTime.of(16, 30))
        vm.vergessenBeenden(d.vorschlag)
        vm.vergessen.warteAuf { it == null }
        val b = runBlocking { buchungen.alle.first().single() }
        assertThat(b.ende).isEqualTo(um(24, 16, 30))
    }

    @Test
    fun `Ende in derselben Minute wie ein gestempelter Beginn mit Sekunden ist ein Fehler`() {
        // Gestempelt wird sekundengenau, die Uhrzeitauswahl liefert volle Minuten
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(24, 8).plusSeconds(37), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = vm()
        vm.vergessen.warteAuf { it != null }
        vm.vergessenBeenden(LocalTime.of(8, 0))
        assertThat(vm.vergessen.warteAuf { it?.fehler == true }?.fehler).isTrue()
        assertThat(runBlocking { buchungen.alle.first().single() }.ende).isNull()
        // Eine Minute später ist ein gültiges Ende am selben Tag
        vm.vergessenBeenden(LocalTime.of(8, 1))
        vm.vergessen.warteAuf { it == null }
        assertThat(runBlocking { buchungen.alle.first().single() }.ende).isEqualTo(um(24, 8, 1))
    }

    @Test
    fun `Heutige offene Buchung nur nach Aufforderung, Ende nicht in der Zukunft`() {
        blockierend { buchungen.speichern(Zeitbuchung("heute", um(25, 7), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(25, 9)
        val vm = vm()
        vm.zustand.warteAuf { it == AppZustand.BEREIT }
        assertThat(vm.vergessen.value).isNull()
        vm.korrekturAnfordern()
        val d = vm.vergessen.warteAuf { it != null }!!
        assertThat(d.vorschlag).isEqualTo(LocalTime.of(9, 0)) // Vorschlag auf „jetzt“ begrenzt
        vm.vergessenBeenden(LocalTime.of(10, 0))
        assertThat(vm.vergessen.warteAuf { it?.fehler == true }?.fehler).isTrue()
        vm.vergessenSpaeter()
        assertThat(vm.vergessen.warteAuf { it == null }).isNull()
    }

    @Test
    fun `Nach Spaeter und Prozessende kommt die Abfrage nicht wieder`() {
        blockierend { buchungen.speichern(Zeitbuchung("heute", um(25, 7), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(25, 9)
        val handle = SavedStateHandle()
        val vorher = vm(handle)
        vorher.korrekturAnfordern()
        vorher.vergessen.warteAuf { it != null }
        vorher.vergessenSpaeter()
        vorher.vergessen.warteAuf { it == null }

        // Neues ViewModel mit demselben gespeicherten Zustand (wie nach dem Prozessende)
        val nachher = vm(handle)
        nachher.zustand.warteAuf { it == AppZustand.BEREIT }
        assertThat(nachher.vergessen.warteAuf { true }).isNull()
    }
}

@RunWith(RobolectricTestRunner::class)
class KalenderViewModelTest : ViewModelTestBasis() {
    @Test
    fun `Gewaehlter Monat uebersteht das Prozessende`() {
        val handle = SavedStateHandle()
        val vorher = KalenderViewModel(handle, konto, zeit).verwaltet()
        vorher.uiState.warteAuf { !it.laden }
        vorher.vorMonat()
        vorher.uiState.warteAuf { it.monat == java.time.YearMonth.of(2026, 10) }
        val nachher = KalenderViewModel(handle, konto, zeit).verwaltet()
        assertThat(nachher.uiState.warteAuf { !it.laden }.monat).isEqualTo(java.time.YearMonth.of(2026, 10))
        nachher.heute()
        nachher.uiState.warteAuf { it.monat == java.time.YearMonth.of(2026, 11) && it.aktuellerMonat }
    }

    @Test
    fun `Monatsraster mit Feiertagen und Abwesenheiten`() {
        blockierend { abwesenheiten.eintragen(LocalDate.of(2026, 11, 27), LocalDate.of(2026, 11, 27), AbwesenheitsTyp.URLAUB) }
        val vm = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet()
        val s = vm.uiState.warteAuf { !it.laden }
        assertThat(s.wochen).hasSize(6)
        assertThat(s.wochen.first().first().datum).isEqualTo(LocalDate.of(2026, 10, 26))
        assertThat(s.wochen.last().last().datum).isEqualTo(LocalDate.of(2026, 12, 6))
        val tage = s.wochen.flatten().associateBy { it.datum }
        assertThat(tage.getValue(LocalDate.of(2026, 11, 1)).feiertag).isEqualTo(FeiertagArt.ALLERHEILIGEN)
        assertThat(tage.getValue(LocalDate.of(2026, 11, 27)).abwesenheit).isEqualTo(AbwesenheitsTyp.URLAUB)
        assertThat(tage.getValue(LocalDate.of(2026, 11, 25)).heute).isTrue()
        assertThat(tage.getValue(LocalDate.of(2026, 10, 30)).imMonat).isFalse()
        assertThat(s.feiertage.map { it.second }).containsExactly(FeiertagArt.ALLERHEILIGEN)

        vm.naechsterMonat()
        val dez = vm.uiState.warteAuf { it.monat.monthValue == 12 }
        assertThat(dez.wochen.flatten().first { it.datum == LocalDate.of(2026, 12, 24) }.feiertag).isNull()
        assertThat(dez.wochen.first().first().datum).isEqualTo(LocalDate.of(2026, 11, 30))
        assertThat(dez.feiertage.map { it.first.dayOfMonth }).containsExactly(25, 26).inOrder()
    }

    @Test
    fun `Kommen und Gehen einer Nachtschicht mit zwei Bloecken`() {
        blockierend {
            buchungen.speichern(Zeitbuchung("erster", um(24, 18), um(25, 1), BERLIN, BuchungsTyp.ARBEIT))
            buchungen.speichern(Zeitbuchung("zweiter", um(25, 1, 30), um(25, 3), BERLIN, BuchungsTyp.ARBEIT))
        }
        val vm = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet()
        val tag = vm.uiState.warteAuf { !it.laden }.wochen.flatten().first { it.datum == LocalDate.of(2026, 11, 24) }
        assertThat(tag.kommen).isEqualTo(LocalTime.of(18, 0))
        assertThat(tag.gehen).isEqualTo(LocalTime.of(3, 0))
    }
}

@RunWith(RobolectricTestRunner::class)
class KalenderHalbeAbwesenheitenTest : ViewModelTestBasis() {
    @Test
    fun `Halb krank und halb Urlaub - Kalender kennt beide Haelften`() {
        val tag = LocalDate.of(2026, 11, 26)
        blockierend {
            abwesenheiten.eintragen(tag, tag, AbwesenheitsTyp.URLAUB, Umfang.HALB)
            abwesenheiten.eintragen(tag, tag, AbwesenheitsTyp.KRANK, Umfang.HALB)
        }
        val s = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet().uiState.warteAuf { !it.laden }
        val k = s.wochen.flatten().single { it.datum == tag }
        assertThat(k.abwesenheit).isEqualTo(AbwesenheitsTyp.KRANK)
        assertThat(k.abwesenheitHalb).isTrue()
        assertThat(k.zweiteAbwesenheit).isEqualTo(AbwesenheitsTyp.URLAUB)
    }
}

@RunWith(RobolectricTestRunner::class)
class KalenderHeuteLiveTest : ViewModelTestBasis() {
    @Test
    fun `Heutiger Tag zaehlt die laufende Buchung live`() {
        blockierend { buchungen.speichern(Zeitbuchung("b", um(25, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(25, 11, 30)
        val s = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet().uiState.warteAuf { !it.laden }
        val heute = s.wochen.flatten().first { it.heute }
        assertThat(heute.saldo).isEqualTo(Duration.ofMinutes(-270)) // 3:30 – 8:00
        assertThat(heute.offeneBuchung).isTrue()
        // Der Tag läuft noch: sein Minus ist offen, auch für die Monatssumme
        assertThat(heute.laeuft).isTrue()
        assertThat(s.laufenderTag).isEqualTo(Duration.ofMinutes(-270))
        assertThat(s.wochen.flatten().filter { it.laeuft }).containsExactly(heute)
    }

    @Test
    fun `Nach dem Gehen ist der heutige Tag gewertet`() {
        blockierend { buchungen.speichern(Zeitbuchung("b", um(25, 8), um(25, 12), BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(25, 13)
        val s = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet().uiState.warteAuf { !it.laden }
        val heute = s.wochen.flatten().first { it.heute }
        assertThat(heute.saldo).isEqualTo(Duration.ofHours(-4))
        assertThat(heute.laeuft).isFalse()
        assertThat(s.laufenderTag).isNull()
    }
}

@RunWith(RobolectricTestRunner::class)
class TagViewModelTest : ViewModelTestBasis() {
    private fun vm(datum: String, handle: SavedStateHandle = SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to datum))) =
        TagViewModel(handle, konto, buchungen, abwesenheiten, konfig, zeit, ids).verwaltet()

    @Test
    fun `Buchung nachtraeglich anlegen, bearbeiten und loeschen`() {
        modellAb(LocalDate.of(2026, 11, 1))
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { !it.laden }
        vm.buchungNeu(BuchungsTyp.ARBEIT)
        val e = vm.uiState.warteAuf { it.editor != null }.editor!!
        assertThat(e.beginn).isEqualTo(LocalTime.of(8, 0))
        assertThat(e.ende).isEqualTo(LocalTime.of(16, 30))
        assertThat(e.offenErlaubt).isFalse()
        vm.editorSpeichern()
        val s = vm.uiState.warteAuf { it.buchungen.size == 1 && it.editor == null }
        assertThat(s.ist).isEqualTo(Duration.ofHours(8))
        assertThat(s.saldo).isEqualTo(Duration.ZERO)

        // Offen lassen ist in der Vergangenheit nicht erlaubt
        vm.buchungBearbeiten(s.buchungen.single().id)
        vm.uiState.warteAuf { it.editor != null }
        vm.editorAendern { it.copy(ende = null) }
        vm.editorSpeichern()
        assertThat(vm.uiState.warteAuf { it.editor?.fehler != null }.editor?.fehler).isEqualTo(EditorFehler.ENDE_FEHLT)
        vm.editorSchliessen()

        vm.buchungLoeschenAnfragen(s.buchungen.single().id)
        vm.uiState.warteAuf { it.loeschen != null }
        vm.loeschenBestaetigen()
        assertThat(vm.uiState.warteAuf { it.buchungen.isEmpty() }.buchungen).isEmpty()
    }

    @Test
    fun `Editor - Ende in der Minute des sekundengenauen Beginns ist ein Fehler, kein Folgetag`() {
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend { buchungen.speichern(Zeitbuchung("b", um(24, 8).plusSeconds(37), um(24, 16), BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { it.buchungen.size == 1 }
        vm.buchungBearbeiten("b")
        vm.uiState.warteAuf { it.editor != null }
        vm.editorAendern { it.copy(ende = LocalTime.of(8, 0)) }
        assertThat(vm.uiState.value.editor?.endeFolgetag).isFalse()
        vm.editorSpeichern()
        assertThat(vm.uiState.warteAuf { it.editor?.fehler != null }.editor?.fehler).isEqualTo(EditorFehler.ENDE_GLEICH_BEGINN)
        // Unverändert gespeichert bleibt der sekundengenaue Beginn erhalten
        vm.editorAendern { it.copy(ende = LocalTime.of(16, 30)) }
        vm.editorSpeichern()
        vm.uiState.warteAuf { it.editor == null }
        val b = runBlocking { buchungen.alle.first().single() }
        assertThat(b.beginn).isEqualTo(um(24, 8).plusSeconds(37))
        assertThat(b.ende).isEqualTo(um(24, 16, 30))
    }

    @Test
    fun `Schicht ueber Mitternacht endet am Folgetag`() {
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { !it.laden }
        vm.buchungNeu(BuchungsTyp.ARBEIT)
        vm.uiState.warteAuf { it.editor != null }
        vm.editorAendern { it.copy(beginn = LocalTime.of(22, 0), ende = LocalTime.of(6, 0)) }
        assertThat(vm.uiState.warteAuf { it.editor?.beginn == LocalTime.of(22, 0) }.editor?.endeFolgetag).isTrue()
        vm.editorSpeichern()
        val b = vm.uiState.warteAuf { it.buchungen.isNotEmpty() }.buchungen.single()
        assertThat(b.endeFolgetag).isTrue()
        assertThat(b.dauer).isEqualTo(Duration.ofHours(8))
        assertThat(runBlocking { buchungen.alle.first().single().ende }).isEqualTo(um(25, 6))
    }

    @Test
    fun `Pause nach Mitternacht in der Nachtschicht erfassen`() {
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend { buchungen.speichern(Zeitbuchung("schicht", um(24, 22), um(25, 6), BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { it.buchungen.size == 1 }
        vm.buchungNeu(BuchungsTyp.PAUSE)
        val e = vm.uiState.warteAuf { it.editor != null }.editor!!
        assertThat(e.beginnFolgetagWaehlbar).isTrue()
        vm.editorAendern { it.copy(beginn = LocalTime.of(1, 0), ende = LocalTime.of(2, 0), beginnFolgetag = true) }
        vm.editorSpeichern()

        val s = vm.uiState.warteAuf { it.buchungen.size == 2 && it.editor == null }
        val pause = s.buchungen.single { it.typ == BuchungsTyp.PAUSE }
        assertThat(pause.beginnFolgetag).isTrue()
        assertThat(pause.endeFolgetag).isTrue()
        assertThat(s.ist).isEqualTo(Duration.ofHours(7))
        assertThat(runBlocking { buchungen.alle.first().single { it.id != "schicht" }.beginn }).isEqualTo(um(25, 1))

        // Beim Bearbeiten ist der Schalter gesetzt; der Folgetag zeigt die Pause nicht
        vm.buchungBearbeiten(pause.id)
        assertThat(vm.uiState.warteAuf { it.editor != null }.editor?.beginnFolgetag).isTrue()
        vm.editorSchliessen()
        assertThat(vm("2026-11-25").uiState.warteAuf { !it.laden }.buchungen).isEmpty()
    }

    @Test
    fun `Zweiter Block nach Mitternacht bleibt beim Bearbeiten an seinem Datum`() {
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend {
            buchungen.speichern(Zeitbuchung("erster", um(24, 18), um(25, 1), BERLIN, BuchungsTyp.ARBEIT))
            buchungen.speichern(Zeitbuchung("zweiter", um(25, 1, 30), um(25, 3), BERLIN, BuchungsTyp.ARBEIT))
        }
        val vm = vm("2026-11-24")
        val s = vm.uiState.warteAuf { it.buchungen.size == 2 }
        assertThat(s.buchungen.last().beginnFolgetag).isTrue()
        vm.buchungBearbeiten("zweiter")
        val e = vm.uiState.warteAuf { it.editor != null }.editor!!
        assertThat(e.beginnFolgetag).isTrue()
        assertThat(e.beginnFolgetagWaehlbar).isTrue()
        vm.editorSpeichern()
        vm.uiState.warteAuf { it.editor == null }
        val zweiter = runBlocking { buchungen.alle.first().single { it.id == "zweiter" } }
        assertThat(zweiter.beginn).isEqualTo(um(25, 1, 30))
        assertThat(zweiter.ende).isEqualTo(um(25, 3))
    }

    @Test
    fun `Zweiten Arbeitsblock nach Mitternacht am Schichttag erfassen`() {
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend { buchungen.speichern(Zeitbuchung("schicht", um(24, 18), um(25, 1), BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { it.buchungen.size == 1 }
        vm.buchungNeu(BuchungsTyp.ARBEIT)
        val e = vm.uiState.warteAuf { it.editor != null }.editor!!
        assertThat(e.beginnFolgetagWaehlbar).isTrue()
        vm.editorAendern { it.copy(beginn = LocalTime.of(1, 30), ende = LocalTime.of(3, 0), beginnFolgetag = true) }
        vm.editorSpeichern()

        // Der Block bleibt beim Schichttag: Lücke 30 min, insgesamt 8:30 netto
        val s = vm.uiState.warteAuf { it.buchungen.size == 2 && it.editor == null }
        assertThat(s.ist).isEqualTo(Duration.ofMinutes(8 * 60 + 30))
    }

    @Test
    fun `Ohne Nachtschicht gibt es keinen Folgetag-Beginn`() {
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { !it.laden }
        vm.buchungNeu(BuchungsTyp.PAUSE)
        assertThat(vm.uiState.warteAuf { it.editor != null }.editor?.beginnFolgetagWaehlbar).isFalse()
    }

    @Test
    fun `Vergessene Buchung bekommt einen Vorschlag fuer das Ende`() {
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend {
            buchungen.speichern(Zeitbuchung("offen", um(24, 8), null, BERLIN, BuchungsTyp.ARBEIT))
            buchungen.speichern(Zeitbuchung("pause", um(24, 12), null, BERLIN, BuchungsTyp.PAUSE))
        }
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { it.buchungen.size == 2 }
        vm.buchungBearbeiten("offen")
        assertThat(vm.uiState.warteAuf { it.editor != null }.editor?.ende).isEqualTo(LocalTime.of(16, 30))
        vm.editorSpeichern()
        vm.uiState.warteAuf { it.editor == null }
        val alle = runBlocking { buchungen.alle.first() }
        assertThat(alle.none { it.offen }).isTrue()
        // offene Pause erhält die Mindestpause (30 min) -> 8:30 brutto, 8:00 netto
        assertThat(alle.single { it.id == "pause" }.ende).isEqualTo(um(24, 12, 30))
        assertThat(vm.uiState.warteAuf { it.ist == Duration.ofHours(8) }.saldo).isEqualTo(Duration.ZERO)
    }

    @Test
    fun `Ende in der bei der Zeitumstellung uebersprungenen Stunde ist ein Fehler`() {
        val vm = vm("2027-03-28")
        vm.uiState.warteAuf { !it.laden }
        vm.buchungNeu(BuchungsTyp.ARBEIT)
        // 02:30 gibt es in dieser Nacht nicht und wird zu 03:30 – damit liegt 03:15 davor
        vm.editorAendern { it.copy(beginn = LocalTime.of(2, 30), ende = LocalTime.of(3, 15)) }
        vm.editorSpeichern()
        val editor = vm.uiState.warteAuf { it.editor?.fehler != null }.editor!!
        assertThat(editor.fehler).isEqualTo(EditorFehler.ENDE_VOR_BEGINN)
        assertThat(editor.speichert).isFalse()
        assertThat(runBlocking { buchungen.alle.first() }).isEmpty()
    }

    @Test
    fun `Scheitert das Speichern, ist Speichern wieder moeglich`() {
        val defekt = object : IdGenerator {
            override fun neu(): String = error("Speichern scheitert")
        }
        val handle = SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-25"))
        val vm = TagViewModel(handle, konto, buchungen, abwesenheiten, konfig, zeit, defekt).verwaltet()
        vm.uiState.warteAuf { !it.laden }
        vm.buchungNeu(BuchungsTyp.ARBEIT)
        vm.uiState.warteAuf { it.editor != null }
        vm.editorSpeichern()
        vm.uiState.warteAuf { it.editor?.speichert == false }
    }

    @Test
    fun `Doppeltipp auf Speichern legt eine neue Buchung nur einmal an`() {
        modellAb(LocalDate.of(2026, 11, 1))
        val vm = vm("2026-11-24")
        vm.uiState.warteAuf { !it.laden }
        vm.buchungNeu(BuchungsTyp.ARBEIT)
        vm.uiState.warteAuf { it.editor != null }
        vm.editorSpeichern()
        vm.editorSpeichern()
        vm.uiState.warteAuf { it.editor == null && it.buchungen.isNotEmpty() }
        assertThat(runBlocking { buchungen.alle.first() }).hasSize(1)
    }

    @Test
    fun `Doppeltipp auf Speichern legt eine neue Abwesenheit nur einmal an`() {
        val vm = vm("2026-11-26")
        vm.uiState.warteAuf { !it.laden }
        vm.abwesenheitNeu()
        vm.uiState.warteAuf { it.formular?.speicherbar == true }
        vm.formularSpeichern()
        vm.formularSpeichern()
        vm.uiState.warteAuf { it.formular == null && it.abwesenheiten.isNotEmpty() }
        assertThat(runBlocking { abwesenheiten.alle.first() }).hasSize(1)
    }

    @Test
    fun `Offener Editor und Abwesenheits-Formular ueberstehen das Prozessende`() {
        modellAb(LocalDate.of(2026, 11, 1))
        val handle = SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-24"))
        val vorher = vm("2026-11-24", handle)
        vorher.uiState.warteAuf { !it.laden }
        vorher.buchungNeu(BuchungsTyp.PAUSE)
        assertThat(vorher.uiState.warteAuf { it.editor != null }.editor!!.geaendert).isFalse()
        vorher.editorAendern { it.copy(beginn = LocalTime.of(12, 15), notiz = "Arzt") }
        vorher.abwesenheitNeu()
        vorher.formularAendern { it.copy(typ = AbwesenheitsTyp.KRANK, notiz = "Grippe") }

        // Neues ViewModel mit dem gesicherten Zustand – wie nach dem Beenden des Prozesses
        val nachher = vm("2026-11-24", handle)
        val s = nachher.uiState.warteAuf { !it.laden && it.editor != null && it.formular != null }
        val e = s.editor!!
        assertThat(e.id).isNull()
        assertThat(e.typ).isEqualTo(BuchungsTyp.PAUSE)
        assertThat(e.beginn).isEqualTo(LocalTime.of(12, 15))
        assertThat(e.ende).isEqualTo(LocalTime.of(12, 30))
        assertThat(e.notiz).isEqualTo("Arzt")
        assertThat(e.geaendert).isTrue()
        val f = s.formular!!
        assertThat(f.typ).isEqualTo(AbwesenheitsTyp.KRANK)
        assertThat(f.von).isEqualTo(LocalDate.of(2026, 11, 24))
        assertThat(f.notiz).isEqualTo("Grippe")
        assertThat(f.geaendert).isTrue()
        assertThat(f.vorschau).isNotNull()

        // Aus dem wiederhergestellten Formular speichern; danach ist nichts mehr gesichert
        nachher.editorSpeichern()
        nachher.formularSpeichern()
        nachher.uiState.warteAuf { it.editor == null && it.formular == null && it.buchungen.size == 1 && it.abwesenheiten.size == 1 }
        assertThat(handle.keys()).containsExactly(TagViewModel.ARG_DATUM)
    }

    @Test
    fun `Vorbelegter Editor-Entwurf wird geoeffnet, ein unlesbarer ignoriert`() {
        modellAb(LocalDate.of(2026, 11, 1))
        val json = """{"id":null,"typ":"ARBEIT","beginn":"07:30","ende":"16:00","notiz":"Messe","zone":"Europe/Berlin","offenErlaubt":false}"""
        val vm = vm("2026-11-24", SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-24", "buchung_editor" to json)))
        val e = vm.uiState.warteAuf { !it.laden }.editor!!
        assertThat(e.beginn).isEqualTo(LocalTime.of(7, 30))
        assertThat(e.ende).isEqualTo(LocalTime.of(16, 0))
        assertThat(e.notiz).isEqualTo("Messe")
        assertThat(e.speichert).isFalse()

        val kaputt = vm("2026-11-24", SavedStateHandle(mapOf(TagViewModel.ARG_DATUM to "2026-11-24", "buchung_editor" to "{kaputt")))
        assertThat(kaputt.uiState.warteAuf { !it.laden }.editor).isNull()
    }

    @Test
    fun `Abwesenheit fuer den Tag eintragen und Homeoffice setzen`() {
        val vm = vm("2026-11-26")
        vm.uiState.warteAuf { !it.laden }
        vm.abwesenheitNeu()
        val f = vm.uiState.warteAuf { it.formular != null }.formular!!
        assertThat(f.von).isEqualTo(LocalDate.of(2026, 11, 26))
        vm.formularAendern { it.copy(typ = AbwesenheitsTyp.KRANK) }
        vm.formularSpeichern()
        val s = vm.uiState.warteAuf { it.abwesenheiten.isNotEmpty() }
        assertThat(s.abwesenheiten.single().abwesenheit.typ).isEqualTo(AbwesenheitsTyp.KRANK)
        assertThat(s.saldo).isEqualTo(Duration.ZERO)
        vm.setzeHomeoffice(true)
        assertThat(vm.uiState.warteAuf { it.homeoffice }.homeoffice).isTrue()
    }
}

@RunWith(RobolectricTestRunner::class)
class EinstellungenViewModelTest : ViewModelTestBasis() {
    private fun vm(handle: SavedStateHandle = SavedStateHandle()) =
        EinstellungenViewModel(handle, konto, konfig, prefs, SicherungPreferences(dataStore), zeit, ids).verwaltet()

    @Test
    fun `Werte werden validiert und gespeichert`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        assertThat(vm.setzeStartsaldo("x")).isFalse()
        assertThat(vm.setzeStartsaldo("-3:30")).isTrue()
        assertThat(vm.uiState.warteAuf { it.einstellungen?.startsaldo == Duration.ofMinutes(-210) }).isNotNull()
        assertThat(vm.setzeObergrenze("50")).isTrue()
        vm.uiState.warteAuf { it.einstellungen?.saldoObergrenze == Duration.ofHours(50) }
        assertThat(vm.setzeObergrenze("")).isTrue()
        vm.uiState.warteAuf { it.einstellungen?.saldoObergrenze == null }
        assertThat(vm.setzeMaxArbeitszeit("0")).isFalse()
        assertThat(vm.setzeVorlauf("400")).isFalse()
        assertThat(vm.setzePausenstufen("9:00", "30", "6:00", "45")).isFalse()
        assertThat(vm.setzePausenstufen("6:00", "30", "9:00", "45")).isTrue()
        vm.setzeBundesland(Bundesland.BAYERN)
        vm.setzeSondertagregel(de.dsadm.zeitkonto.domain.model.Sondertagregel.FREI)
        val e = vm.uiState.warteAuf {
            it.einstellungen?.bundesland == Bundesland.BAYERN && it.einstellungen.sondertagregel.name == "FREI"
        }.einstellungen!!
        assertThat(e.startsaldo).isEqualTo(Duration.ofMinutes(-210)) // keine verlorenen Updates
    }

    @Test
    fun `Arbeitszeitmodell mit gueltig ab anlegen und loeschen`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.neuesModell()
        val f = vm.uiState.warteAuf { it.modellFormular != null }.modellFormular!!
        assertThat(f.gueltigAb).isEqualTo(LocalDate.of(2026, 11, 26))
        vm.modellFormularAendern { it.copy(eingabe = it.eingabe.copy(wochenstundenText = "30")) }
        vm.modellSpeichern()
        val s = vm.uiState.warteAuf { it.modelle.size == 2 && it.modellFormular == null }
        assertThat(s.modelle.first().modell.wochenstunden).isEqualTo(Duration.ofHours(30))
        assertThat(s.modelle.first { it.aktuell }.modell.wochenstunden).isEqualTo(Duration.ofHours(40))

        // gleiches Datum nicht doppelt
        vm.neuesModell()
        vm.uiState.warteAuf { it.modellFormular != null }
        vm.modellSpeichern()
        assertThat(vm.uiState.warteAuf { it.modellFormular?.datumBelegt == true }.modellFormular?.datumBelegt).isTrue()
        vm.modellFormularSchliessen()

        vm.modellLoeschen(s.modelle.first().modell.id)
        val nachher = vm.uiState.warteAuf { it.modelle.size == 1 }
        vm.modellLoeschen(nachher.modelle.single().modell.id) // letztes bleibt
        assertThat(vm.uiState.value.modelle).hasSize(1)
    }

    @Test
    fun `Formular Neues Arbeitszeitmodell uebersteht das Prozessende`() {
        val handle = SavedStateHandle()
        val vorher = vm(handle)
        vorher.uiState.warteAuf { !it.laden }
        vorher.neuesModell()
        vorher.modellFormularAendern {
            it.copy(
                gueltigAb = LocalDate.of(2027, 1, 1),
                eingabe = it.eingabe.copy(wochenstundenText = "32", arbeitstage = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY)),
            )
        }

        val nachher = vm(handle)
        val f = nachher.uiState.warteAuf { !it.laden && it.modellFormular != null }.modellFormular!!
        assertThat(f.gueltigAb).isEqualTo(LocalDate.of(2027, 1, 1))
        assertThat(f.eingabe.wochenstundenText).isEqualTo("32")
        assertThat(f.geaendert).isTrue()
        assertThat(f.eingabe.arbeitstage).containsExactly(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY)
        nachher.modellFormularSchliessen()
        assertThat(handle.keys()).isEmpty()
    }

    @Test
    fun `Frueherer Stichtag zieht das erste Modell vor`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.setzeStichtag(LocalDate.of(2026, 11, 2))
        val s = vm.uiState.warteAuf {
            it.modelle.singleOrNull()?.modell?.gueltigAb == LocalDate.of(2026, 11, 2) && it.einstellungen?.stichtag == LocalDate.of(2026, 11, 2)
        }
        assertThat(s.modelle).hasSize(1)
    }

    @Test
    fun `Ausstempel-Erinnerung aus- und wieder einschalten`() {
        val vm = vm()
        assertThat(vm.uiState.warteAuf { !it.laden }.app.erinnerungAktiv).isTrue()
        vm.setzeErinnerungAktiv(false)
        vm.uiState.warteAuf { !it.app.erinnerungAktiv }
        vm.setzeErinnerungAktiv(true)
        vm.uiState.warteAuf { it.app.erinnerungAktiv }
    }
}
