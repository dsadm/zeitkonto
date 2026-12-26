package de.dsadm.zeitkonto.ui

import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.export.Arbeitsort
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.export.ExportDienst
import de.dsadm.zeitkonto.ui.abwesenheit.FormularFehler
import de.dsadm.zeitkonto.ui.export.ExportArt
import de.dsadm.zeitkonto.ui.export.ExportStatus
import de.dsadm.zeitkonto.ui.export.ExportViewModel
import androidx.lifecycle.SavedStateHandle
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.ui.heute.Gestempelt
import de.dsadm.zeitkonto.ui.heute.HeuteMeldung
import de.dsadm.zeitkonto.ui.heute.HeuteViewModel
import de.dsadm.zeitkonto.ui.heute.StempelArt
import de.dsadm.zeitkonto.ui.urlaub.UrlaubViewModel
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoViewModel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class HeuteViewModelTest : ViewModelTestBasis() {

    private fun vm() = HeuteViewModel(konto, buchungen, konfig, zeit).verwaltet()

    @Test
    fun `Startzustand am Arbeitstag`() {
        val s = vm().uiState.warteAuf { !it.laden }
        assertThat(s.datum).isEqualTo(LocalDate.of(2026, 11, 25))
        assertThat(s.soll).isEqualTo(Duration.ofHours(8))
        assertThat(s.ist).isEqualTo(Duration.ZERO)
        assertThat(s.status).isEqualTo(StempelStatus.NICHT_ANWESEND)
        assertThat(s.kommenMoeglich).isTrue()
        assertThat(s.gehenMoeglich).isFalse()
    }

    @Test
    fun `Live-Zeit, Fortschritt und voraussichtliches Gehen`() {
        blockierend { buchungen.speichern(Zeitbuchung("b1", um(25, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(25, 12)
        val s = vm().uiState.warteAuf { !it.laden }
        assertThat(s.status).isEqualTo(StempelStatus.ARBEITET)
        assertThat(s.ist).isEqualTo(Duration.ofHours(4))
        assertThat(s.fortschritt).isWithin(0.001f).of(0.5f)
        assertThat(s.gehenUm).isEqualTo(LocalTime.of(16, 30))
        assertThat(s.buchungen.single().laeuft).isTrue()
    }

    @Test
    fun `Kommen, Pause, Gehen ueber das ViewModel`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.kommen()
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET && !it.stempelt }
        zeit.aktuell = um(25, 12)
        vm.pause()
        vm.uiState.warteAuf { it.status == StempelStatus.IN_PAUSE && !it.stempelt }
        zeit.aktuell = um(25, 12, 30)
        vm.pause()
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET && !it.stempelt }
        zeit.aktuell = um(25, 17)
        vm.gehen()
        val s = vm.uiState.warteAuf { it.status == StempelStatus.NICHT_ANWESEND && it.buchungen.size == 2 }
        assertThat(s.ist).isEqualTo(Duration.ofMinutes(510)) // 9 h – 30 min Pause
        assertThat(s.tagessaldo).isEqualTo(Duration.ofMinutes(30))
    }

    @Test
    fun `Fehlermeldung beim Gehen ohne Kommen`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.gehen()
        val meldung = runBlocking { withTimeout(10_000) { vm.meldungen.first() } }
        assertThat(meldung).isEqualTo(HeuteMeldung.NICHT_ANWESEND)
    }

    @Test
    fun `Stempel bestaetigen und rueckgaengig machen`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        val kommen = vm.stempel { kommen() }
        assertThat(kommen.art).isEqualTo(StempelArt.KOMMEN)
        assertThat(kommen.uhrzeit).isEqualTo(LocalTime.of(8, 0))
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }

        // Versehentliches Gehen kurz danach zurücknehmen: Buchung läuft weiter
        zeit.aktuell = um(25, 8, 5)
        val gehen = vm.stempel { gehen() }
        assertThat(gehen.art).isEqualTo(StempelArt.GEHEN)
        vm.uiState.warteAuf { it.status == StempelStatus.NICHT_ANWESEND }
        vm.rueckgaengig(gehen)
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET && it.buchungen.single().laeuft }

        // Versehentliches Kommen zurücknehmen: Buchung verschwindet
        vm.rueckgaengig(kommen)
        vm.uiState.warteAuf { it.status == StempelStatus.NICHT_ANWESEND && it.buchungen.isEmpty() }
    }

    @Test
    fun `Stempel bleibt bis zur Quittung stehen - Drehen verliert das Rueckgaengig nicht`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        val kommen = vm.stempel { kommen() }
        // Der Screen wird neu aufgebaut (Drehen): Der Stempel ist weiter da
        assertThat(vm.letzterStempel.value).isEqualTo(kommen)
        // Eine veraltete Quittung löscht einen neueren Stempel nicht (Gehen nach dem Doppeltipp-Nachlauf)
        zeit.aktuell = zeit.aktuell.plusSeconds(60)
        val gehen = vm.stempel { gehen() }
        vm.stempelQuittiert(kommen)
        assertThat(vm.letzterStempel.value).isEqualTo(gehen)
        vm.stempelQuittiert(gehen)
        assertThat(vm.letzterStempel.value).isNull()
    }

    @Test
    fun `Gehen waehrend der Pause rueckgaengig machen setzt die Pause fort`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        vm.stempel { kommen() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
        zeit.aktuell = um(25, 12)
        vm.stempel { pause() }
        vm.uiState.warteAuf { it.status == StempelStatus.IN_PAUSE }

        zeit.aktuell = um(25, 12, 10)
        val gehen = vm.stempel { gehen() }
        vm.uiState.warteAuf { it.status == StempelStatus.NICHT_ANWESEND }
        vm.rueckgaengig(gehen)
        val s = vm.uiState.warteAuf { it.status == StempelStatus.IN_PAUSE }
        assertThat(s.buchungen.map { it.laeuft }).containsExactly(true, true)
        assertThat(s.seit).isEqualTo(LocalTime.of(12, 0))
    }

    /** Führt [aktion] aus und wartet auf den neuen Stempel (der vorige bleibt bis zur Quittung stehen). */
    private fun HeuteViewModel.stempel(aktion: HeuteViewModel.() -> Unit): Gestempelt {
        val vorher = letzterStempel.value
        aktion()
        return letzterStempel.warteAuf { it != null && it !== vorher }!!
    }

    private fun HeuteViewModel.naechsteMeldung() = runBlocking { withTimeout(10_000) { meldungen.first() } }

    private fun offene() = runBlocking { buchungen.offene.first() }

    @Test
    fun `Rueckgaengig nach zwischenzeitlichem Kommen per Widget aendert nichts`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        vm.stempel { kommen() }
        zeit.aktuell = um(25, 12)
        vm.stempel { pause() }
        zeit.aktuell = um(25, 12, 10)
        val gehen = vm.stempel { gehen() }
        vm.uiState.warteAuf { it.status == StempelStatus.NICHT_ANWESEND }
        // Widget: neue Arbeitsbuchung
        zeit.aktuell = um(25, 12, 15)
        blockierend { buchungen.kommen() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }

        vm.rueckgaengig(gehen)
        assertThat(vm.naechsteMeldung()).isEqualTo(HeuteMeldung.RUECKGAENGIG_NICHT_MOEGLICH)
        assertThat(offene().map { it.typ }).containsExactly(BuchungsTyp.ARBEIT)
        assertThat(offene().single().beginn).isEqualTo(um(25, 12, 15))
    }

    @Test
    fun `Rueckgaengig mit einer Uhr feiner als Millisekunden wie auf dem Geraet`() {
        // Room speichert Millisekunden, Instant.now() liefert auf dem Gerät Mikrosekunden
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8).plusNanos(111_222_333)
        vm.stempel { kommen() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
        zeit.aktuell = um(25, 12).plusNanos(444_555_666)
        vm.stempel { pause() }
        vm.uiState.warteAuf { it.status == StempelStatus.IN_PAUSE }
        zeit.aktuell = um(25, 12, 30).plusNanos(777_888_999)
        val pauseEnde = vm.stempel { pause() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
        vm.rueckgaengig(pauseEnde)
        vm.uiState.warteAuf { it.status == StempelStatus.IN_PAUSE }

        zeit.aktuell = um(25, 12, 31).plusNanos(123_456_789)
        val gehen = vm.stempel { gehen() }
        vm.uiState.warteAuf { it.status == StempelStatus.NICHT_ANWESEND }
        vm.rueckgaengig(gehen)
        vm.uiState.warteAuf { it.status == StempelStatus.IN_PAUSE }
        assertThat(offene().map { it.typ }).containsExactly(BuchungsTyp.ARBEIT, BuchungsTyp.PAUSE)
    }

    @Test
    fun `Heute zeigt bei halb krank und halb Urlaub beide Haelften`() {
        val heute = LocalDate.of(2026, 11, 25)
        blockierend {
            abwesenheiten.eintragen(heute, heute, AbwesenheitsTyp.URLAUB, Umfang.HALB)
            abwesenheiten.eintragen(heute, heute, AbwesenheitsTyp.KRANK, Umfang.HALB)
        }
        val s = vm().uiState.warteAuf { !it.laden && it.abwesenheit != null }
        assertThat(s.abwesenheit).isEqualTo(AbwesenheitsTyp.KRANK)
        assertThat(s.abwesenheitUmfang).isEqualTo(Umfang.HALB)
        assertThat(s.zweiteAbwesenheit).isEqualTo(AbwesenheitsTyp.URLAUB)
        assertThat(s.tagessaldo).isEqualTo(Duration.ZERO)
    }

    @Test
    fun `Rueckgaengig ist nach zehn Minuten nicht mehr moeglich`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        vm.stempel { kommen() }
        zeit.aktuell = um(25, 16)
        val gehen = vm.stempel { gehen() }
        zeit.aktuell = um(25, 16, 11)
        vm.rueckgaengig(gehen)
        assertThat(vm.naechsteMeldung()).isEqualTo(HeuteMeldung.RUECKGAENGIG_NICHT_MOEGLICH)
        assertThat(offene()).isEmpty()
    }

    @Test
    fun `Kommen rueckgaengig mit inzwischen gestarteter Pause loescht nichts`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        val kommen = vm.stempel { kommen() }
        zeit.aktuell = um(25, 8, 5)
        blockierend { buchungen.pauseStarten() }
        vm.rueckgaengig(kommen)
        assertThat(vm.naechsteMeldung()).isEqualTo(HeuteMeldung.RUECKGAENGIG_NICHT_MOEGLICH)
        assertThat(offene().map { it.typ }).containsExactly(BuchungsTyp.ARBEIT, BuchungsTyp.PAUSE)
    }

    @Test
    fun `Homeoffice umschalten`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.setzeHomeoffice(true)
        assertThat(vm.uiState.warteAuf { it.homeoffice }.homeoffice).isTrue()
    }

    @Test
    fun `Vergessene Buchung wird gemeldet, Gehen beendet sie nicht`() {
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(24, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = vm()
        val s = vm.uiState.warteAuf { !it.laden }
        assertThat(s.vergesseneTage).containsExactly(LocalDate.of(2026, 11, 24))
        // Heute ist niemand anwesend, und Gehen darf die Buchung von gestern nicht jetzt beenden
        assertThat(s.status).isEqualTo(StempelStatus.NICHT_ANWESEND)
        assertThat(s.tagLaeuftNoch).isTrue()
        assertThat(s.gehenMoeglich).isFalse()
        assertThat(s.kommenMoeglich).isTrue()
        vm.gehen()
        assertThat(vm.naechsteMeldung()).isEqualTo(HeuteMeldung.NICHT_ANWESEND)
        vm.pause()
        assertThat(vm.naechsteMeldung()).isEqualTo(HeuteMeldung.NICHT_ANWESEND)
        assertThat(runBlocking { buchungen.offene.first() }.single().id).isEqualTo("alt")
    }

    @Test
    fun `Kommen bei vergessener Buchung fragt erst nach deren Ende`() {
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(24, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.kommen()
        val frage = runBlocking { withTimeout(10_000) { vm.kommenFrage.first { it != null } } }!!
        assertThat(frage.buchungId).isEqualTo("alt")
        // Der 24. liegt vor dem Stichtag (ohne Soll): Vorschlag 8 h nach Beginn
        assertThat(frage.vorschlag).isEqualTo(LocalTime.of(16, 0))
        // Noch nichts gestempelt
        assertThat(runBlocking { buchungen.offene.first() }.map { it.id }).containsExactly("alt")

        vm.kommenNachKorrektur(LocalTime.of(9, 0))
        val offen = runBlocking { withTimeout(10_000) { buchungen.offene.first { l -> l.none { it.id == "alt" } } } }
        assertThat(offen.single().beginn).isEqualTo(zeit.jetzt())
        assertThat(runBlocking { buchungen.alle.first() }.single { it.id == "alt" }.ende).isEqualTo(um(24, 9))
        assertThat(vm.kommenFrage.value).isNull()
    }

    @Test
    fun `Kommen-Rueckfrage lehnt ein Ende in der Zukunft ab und laesst sich abbrechen`() {
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(25, 7), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(25, 19, 30) // 12:30 h nach dem Kommen: vergessen
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.kommen()
        runBlocking { withTimeout(10_000) { vm.kommenFrage.first { it != null } } }
        vm.kommenNachKorrektur(LocalTime.of(20, 0))
        assertThat(vm.kommenFrage.value!!.fehler).isTrue()
        vm.kommenAbbrechen()
        assertThat(vm.kommenFrage.value).isNull()
        assertThat(runBlocking { buchungen.offene.first() }.map { it.id }).containsExactly("alt")
    }

    @Test
    fun `Homeoffice in der Nachtschicht gilt fuer den angezeigten Tag`() {
        blockierend { buchungen.speichern(Zeitbuchung("nacht", um(25, 22), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(26, 2)
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.setzeHomeoffice(true)
        val s = vm.uiState.warteAuf { it.homeoffice }
        assertThat(s.datum).isEqualTo(LocalDate.of(2026, 11, 25))
    }

    @Test
    fun `Doppeltipp auf Pause startet genau eine Pause`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        vm.stempel { kommen() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
        zeit.aktuell = um(25, 12)
        val pause = vm.stempel {
            pause()
            pause()
        }
        assertThat(pause.art).isEqualTo(StempelArt.PAUSE_START)
        assertThat(vm.meldungOderNichts()).isNull()
        assertThat(vm.letzterStempel.value).isEqualTo(pause)
        assertThat(offene().map { it.typ }).containsExactly(BuchungsTyp.ARBEIT, BuchungsTyp.PAUSE)
    }

    @Test
    fun `zweiter Tipp nach geschriebenem Stempel beendet die Pause nicht`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        vm.stempel { kommen() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
        zeit.aktuell = um(25, 12)
        vm.stempel { pause() }
        vm.uiState.warteAuf { it.status == StempelStatus.IN_PAUSE }
        // Der zweite Tipp kommt erst, nachdem der Knopf schon „Pause beenden“ zeigt – im selben Augenblick
        zeit.aktuell = um(25, 12).plusMillis(300)
        vm.pause()
        assertThat(vm.meldungOderNichts()).isNull()
        assertThat(offene().map { it.typ }).containsExactly(BuchungsTyp.ARBEIT, BuchungsTyp.PAUSE)
        // Nach dem Nachlauf wirkt ein Tipp wieder
        zeit.aktuell = um(25, 12).plusSeconds(30)
        vm.stempel { pause() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
    }

    @Test
    fun `Doppeltipp auf Kommen und Gehen meldet keinen Fehler`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8)
        vm.stempel {
            kommen()
            kommen()
        }
        assertThat(vm.meldungOderNichts()).isNull()
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
        zeit.aktuell = um(25, 16)
        vm.stempel {
            gehen()
            gehen()
        }
        assertThat(vm.meldungOderNichts()).isNull()
    }

    private fun HeuteViewModel.meldungOderNichts() = runBlocking { withTimeoutOrNull(500) { meldungen.first() } }

    @Test
    fun `Rueckgaengig behaelt zwischenzeitliche Aenderungen an der Buchung`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        zeit.aktuell = um(25, 8).plusNanos(111_222_333)
        vm.stempel { kommen() }
        vm.uiState.warteAuf { it.status == StempelStatus.ARBEITET }
        zeit.aktuell = um(25, 16).plusNanos(444_555_666)
        val gehen = vm.stempel { gehen() }
        // Zwischen Stempeln und Rückgängig: Beginn und Notiz bearbeiten
        blockierend {
            val b = buchungen.alle.first().single()
            buchungen.korrigieren(b.copy(beginn = um(25, 7, 30), notiz = "Kunde"))
        }
        vm.rueckgaengig(gehen)
        val offen = runBlocking { withTimeout(10_000) { buchungen.offene.first { it.isNotEmpty() } } }.single()
        assertThat(offen.beginn).isEqualTo(um(25, 7, 30))
        assertThat(offen.notiz).isEqualTo("Kunde")
    }

    @Test
    fun `Nachtschicht laeuft nach Mitternacht weiter`() {
        blockierend { buchungen.speichern(Zeitbuchung("nacht", um(25, 22), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(26, 2)
        val vm = vm()
        val s = vm.uiState.warteAuf { !it.laden }
        assertThat(s.datum).isEqualTo(LocalDate.of(2026, 11, 25))
        assertThat(s.status).isEqualTo(StempelStatus.ARBEITET)
        assertThat(s.vergesseneTage).isEmpty()
        assertThat(s.ist).isEqualTo(Duration.ofHours(4))
        assertThat(s.gehenMoeglich).isTrue()
        vm.gehen()
        val geschlossen = runBlocking { withTimeout(10_000) { buchungen.alle.first { l -> l.none { it.offen } } } }
        assertThat(geschlossen.single().ende).isEqualTo(um(26, 2))
    }
}

@RunWith(RobolectricTestRunner::class)
class ZeitkontoViewModelTest : ViewModelTestBasis() {

    private fun vm() = ZeitkontoViewModel(SavedStateHandle(), konto, abwesenheiten, zeit).verwaltet()

    @Test
    fun `Saldo und Wochenuebersicht seit Stichtag`() {
        blockierend {
            konfig.speichereEinstellungen(konfig.einstellungen.first()!!.copy(stichtag = LocalDate.of(2026, 11, 23), startsaldo = Duration.ofHours(10)))
            val modell = konfig.modelle.first().single()
            konfig.speichereModell(modell.copy(gueltigAb = LocalDate.of(2026, 11, 1)))
            buchungen.speichern(Zeitbuchung("b1", um(23, 8), um(23, 18), BERLIN, BuchungsTyp.ARBEIT)) // 9:15 netto
        }
        zeit.aktuell = um(25, 20)
        val s = vm().uiState.warteAuf { !it.laden }
        // Start 10:00; 23.: +1:15; 24.: -8:00; 25.: -8:00 (ohne Buchung)
        assertThat(s.saldoVortag).isEqualTo(Duration.ofMinutes(195))
        assertThat(s.saldo).isEqualTo(Duration.ofMinutes(-285))
        assertThat(s.gleittage).isWithin(0.001).of(-285.0 / 480.0)
        assertThat(s.wochen).hasSize(1)
        assertThat(s.wochen.single().kw).isEqualTo(48)
        assertThat(s.wochen.single().tage.map { it.datum.dayOfMonth }).containsExactly(23, 24, 25).inOrder()
    }

    @Test
    fun `Vergessene Buchung zaehlt im Saldo nicht bis jetzt`() {
        blockierend {
            konfig.speichereEinstellungen(konfig.einstellungen.first()!!.copy(stichtag = LocalDate.of(2026, 11, 23)))
            val modell = konfig.modelle.first().single()
            konfig.speichereModell(modell.copy(gueltigAb = LocalDate.of(2026, 11, 1)))
            buchungen.speichern(Zeitbuchung("alt", um(23, 8), null, BERLIN, BuchungsTyp.ARBEIT)) // nie ausgestempelt
        }
        zeit.aktuell = um(25, 20)
        val s = vm().uiState.warteAuf { !it.laden }
        // 23.–25.: je −8:00; die offene Buchung vom 23. zählt 0, nicht 60 Stunden
        assertThat(s.saldo).isEqualTo(Duration.ofHours(-24))
        assertThat(s.wochen.single().ist).isEqualTo(Duration.ZERO)
    }

    @Test
    fun `Wochenuebersicht reicht bis zum Stichtag zurueck, auch ueber 12 Wochen`() {
        blockierend {
            // Mi 07.01.2026 = KW 2
            konfig.speichereEinstellungen(konfig.einstellungen.first()!!.copy(stichtag = LocalDate.of(2026, 1, 7)))
            val modell = konfig.modelle.first().single()
            konfig.speichereModell(modell.copy(gueltigAb = LocalDate.of(2026, 1, 1)))
        }
        zeit.aktuell = um(25, 20) // Mi 25.11.2026 = KW 48
        val s = vm().uiState.warteAuf { !it.laden }
        assertThat(s.wochen.map { it.kw }).isEqualTo((48 downTo 2).toList())
        assertThat(s.wochen.last().von).isEqualTo(LocalDate.of(2026, 1, 7))
    }

    @Test
    fun `Saldo nach geplanten Gleittagen`() {
        blockierend {
            konfig.speichereEinstellungen(konfig.einstellungen.first()!!.copy(stichtag = LocalDate.of(2026, 11, 23), startsaldo = Duration.ofHours(10)))
            val modell = konfig.modelle.first().single()
            konfig.speichereModell(modell.copy(gueltigAb = LocalDate.of(2026, 11, 1)))
            buchungen.speichern(Zeitbuchung("b1", um(23, 8), um(23, 18), BERLIN, BuchungsTyp.ARBEIT)) // 9:15 netto
            abwesenheiten.speichern(Abwesenheit("g1", LocalDate.of(2026, 11, 27), AbwesenheitsTyp.GLEITTAG))
        }
        zeit.aktuell = um(23, 20)
        val s = vm().uiState.warteAuf { !it.laden }
        assertThat(s.saldo).isEqualTo(Duration.ofMinutes(675)) // 10:00 + 1:15
        assertThat(s.geplanteGleittage).isWithin(0.001).of(1.0)
        assertThat(s.saldoNachPlanung).isEqualTo(Duration.ofMinutes(675 - 480))
    }

    @Test
    fun `Gleittag planen und speichern`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.gleittagPlanen()
        val f = vm.uiState.warteAuf { it.formular != null }.formular!!
        assertThat(f.typ).isEqualTo(AbwesenheitsTyp.GLEITTAG)
        assertThat(f.von).isEqualTo(LocalDate.of(2026, 11, 26))
        assertThat(f.vorschau?.soll).isEqualTo(Duration.ofHours(8))
        vm.formularSpeichern()
        vm.uiState.warteAuf { it.formular == null }
        val gespeichert = runBlocking { abwesenheiten.alle.first() }
        assertThat(gespeichert.map { it.typ to it.datum }).containsExactly(AbwesenheitsTyp.GLEITTAG to LocalDate.of(2026, 11, 26))
    }
}

@RunWith(RobolectricTestRunner::class)
class ExportViewModelTest : ViewModelTestBasis() {

    private fun dienst() = ExportDienst(androidx.test.core.app.ApplicationProvider.getApplicationContext(), konto, zeit)

    private fun vm(handle: SavedStateHandle = SavedStateHandle()) = ExportViewModel(handle, dienst(), konto, zeit).verwaltet()

    @Test
    fun `Gewaehlter Bericht uebersteht den Neuaufbau bis zur Dateiauswahl`() {
        modellAb(LocalDate.of(2026, 10, 1))
        val handle = SavedStateHandle()
        vm(handle).waehlen(ExportArt.STEUER_CSV)

        // Neues ViewModel mit dem gesicherten Zustand – wie nach Drehen oder Prozessende
        val neu = vm(handle)
        assertThat(neu.gewaehlt).isEqualTo(ExportArt.STEUER_CSV)
        val datei = java.io.File.createTempFile("steuer", ".csv")
        neu.dateiGewaehlt(android.net.Uri.fromFile(datei))
        assertThat(neu.uiState.warteAuf { it.status == ExportStatus.FERTIG || it.status == ExportStatus.FEHLER }.status)
            .isEqualTo(ExportStatus.FERTIG)
        // Wirklich der gewählte Bericht, nicht der Standard (Homeoffice-CSV)
        val erwartet = runBlocking { dienst().let { it.steuerCsv(it.steuerUebersicht(2026)) } }
        assertThat(datei.readBytes()).isEqualTo(erwartet)
        assertThat(neu.gewaehlt).isNull()
    }

    @Test
    fun `Gewaehltes Jahr und gewaehlter Monat ueberstehen das Prozessende`() {
        val handle = SavedStateHandle()
        val vorher = vm(handle)
        vorher.jahr(-1)
        vorher.monat(-2)
        val nachher = vm(handle).uiState.value
        assertThat(nachher.jahr).isEqualTo(2025)
        assertThat(nachher.monat).isEqualTo(java.time.YearMonth.of(2026, 9))
    }

    @Test
    fun `Waehrend der Dateiauswahl bleibt der Zeitraum auch ohne Blaettern erhalten`() {
        val handle = SavedStateHandle()
        vm(handle).waehlen(ExportArt.HOMEOFFICE_CSV)
        zeit.aktuell = zeit.aktuell.plus(Duration.ofDays(60))
        val nachher = vm(handle).uiState.value
        assertThat(nachher.jahr).isEqualTo(2026)
        assertThat(nachher.monat).isEqualTo(java.time.YearMonth.of(2026, 11))
    }

    @Test
    fun `Abgebrochene Dateiauswahl exportiert nichts und vergisst die Wahl`() {
        val handle = SavedStateHandle()
        val vm = vm(handle)
        vm.waehlen(ExportArt.HOMEOFFICE_CSV)
        vm.dateiGewaehlt(null)
        assertThat(vm.gewaehlt).isNull()
        assertThat(vm.uiState.value.status).isNull()
    }

    @Test
    fun `Vorschau von Steuer und Monatsabschluss folgt der Auswahl`() {
        modellAb(LocalDate.of(2026, 10, 1))
        blockierend {
            buchungen.speichern(Zeitbuchung("b1", um(23, 8), um(23, 16, 30), BERLIN, BuchungsTyp.ARBEIT)) // 8:00 netto
            abwesenheiten.eintragen(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 24), AbwesenheitsTyp.URLAUB)
        }
        zeit.aktuell = um(25, 20)
        val vm = vm()
        val s = vm.uiState.warteAuf { it.abschluss != null }
        assertThat(s.steuer!!.anzahl(Arbeitsort.BUERO)).isEqualTo(1)
        val m = s.abschluss!!
        assertThat(m.stand).isEqualTo(LocalDate.of(2026, 11, 25))
        assertThat(m.abwesenheiten).containsExactly(AbwesenheitsTyp.URLAUB, 1.0)
        // Oktober: 22 Arbeitstage ohne Buchung
        assertThat(m.saldoVormonat).isEqualTo(Duration.ofHours(-22L * 8))

        vm.monat(-1)
        val okt = vm.uiState.warteAuf { it.abschluss?.monat?.monthValue == 10 }.abschluss!!
        assertThat(okt.stand).isEqualTo(LocalDate.of(2026, 10, 31))
        assertThat(okt.saldoEnde).isEqualTo(m.saldoVormonat)
    }
}

@RunWith(RobolectricTestRunner::class)
class UrlaubViewModelTest : ViewModelTestBasis() {

    private fun vm(handle: SavedStateHandle = SavedStateHandle()) = UrlaubViewModel(handle, konto, abwesenheiten, konfig, zeit).verwaltet()

    @Test
    fun `Jahreswerte ueberschreiben und zuruecksetzen`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        assertThat(vm.setzeJahresuebertrag("4,5")).isTrue()
        assertThat(vm.uiState.warteAuf { it.jahreskonfig?.uebertragVorjahr == 4.5 }.konto?.uebertrag).isEqualTo(4.5)
        assertThat(vm.setzeJahresuebertrag("-2")).isTrue()
        assertThat(vm.uiState.warteAuf { it.jahreskonfig?.uebertragVorjahr == -2.0 }.konto?.uebertrag).isEqualTo(-2.0)
        assertThat(vm.setzeJahresuebertrag("")).isTrue()
        vm.uiState.warteAuf { it.jahreskonfig?.uebertragVorjahr == null }
        assertThat(vm.setzeJahresanspruch("abc")).isFalse()
        assertThat(vm.setzeJahresanspruch("28")).isTrue()
        assertThat(vm.uiState.warteAuf { it.jahreskonfig?.urlaubsanspruch == 28.0 }.konto?.anspruch).isEqualTo(28.0)
        // Werte gelten je Jahr: im Folgejahr wieder berechnet
        vm.folgejahr()
        assertThat(vm.uiState.warteAuf { it.jahr == 2027 }.jahreskonfig?.urlaubsanspruch).isNull()
    }

    @Test
    fun `Urlaub eintragen, anzeigen und loeschen`() {
        val vm = vm()
        val start = vm.uiState.warteAuf { !it.laden }
        assertThat(start.jahr).isEqualTo(2026)
        assertThat(start.konto?.rest).isEqualTo(30.0)
        assertThat(start.vorjahrMoeglich).isFalse()

        vm.abwesenheitEintragen()
        vm.formularAendern { it.copy(von = LocalDate.of(2026, 12, 14), bis = LocalDate.of(2026, 12, 18)) }
        val f = vm.uiState.warteAuf { it.formular?.vorschau != null }.formular!!
        assertThat(f.vorschau?.urlaubstage).isEqualTo(5.0)
        vm.formularSpeichern()

        val s = vm.uiState.warteAuf { it.bloecke.isNotEmpty() && it.formular == null }
        val block = s.bloecke.single()
        assertThat(block.anzahlTage).isEqualTo(5)
        assertThat(block.urlaubstage).isEqualTo(5.0)
        assertThat(block.inZukunft).isTrue()
        assertThat(s.konto?.geplant).isEqualTo(5.0)
        assertThat(s.konto?.rest).isEqualTo(25.0)

        vm.loeschenAnfragen(block)
        vm.uiState.warteAuf { it.loeschenBestaetigen != null }
        vm.loeschenBestaetigen()
        val nachher = vm.uiState.warteAuf { it.bloecke.isEmpty() && it.loeschenBestaetigen == null }
        assertThat(nachher.konto?.rest).isEqualTo(30.0)
    }

    @Test
    fun `Fehler im Formular erst nach dem Speicherversuch`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.abwesenheitEintragen()
        val offen = vm.uiState.warteAuf { it.formular != null }.formular!!
        assertThat(offen.fehler).isEqualTo(FormularFehler.KEIN_ZEITRAUM)
        assertThat(offen.zeitraumFehler).isNull()

        vm.formularSpeichern()
        val nachVersuch = vm.uiState.warteAuf { it.formular?.fehlerZeigen == true }.formular!!
        assertThat(nachVersuch.zeitraumFehler).isEqualTo(FormularFehler.KEIN_ZEITRAUM)
        assertThat(nachVersuch.speichert).isFalse()
        assertThat(vm.uiState.value.bloecke).isEmpty()
    }

    @Test
    fun `Urlaubsformular uebersteht das Prozessende`() {
        val handle = SavedStateHandle()
        val vorher = vm(handle)
        vorher.uiState.warteAuf { !it.laden }
        vorher.abwesenheitEintragen()
        vorher.formularAendern { it.copy(von = LocalDate.of(2026, 12, 14), bis = LocalDate.of(2026, 12, 18), notiz = "Ski") }

        val nachher = vm(handle)
        val f = nachher.uiState.warteAuf { it.formular?.vorschau != null }.formular!!
        assertThat(f.notiz).isEqualTo("Ski")
        assertThat(f.vorschau?.urlaubstage).isEqualTo(5.0)
        nachher.formularSpeichern()
        assertThat(nachher.uiState.warteAuf { it.bloecke.isNotEmpty() && it.formular == null }.bloecke.single().urlaubstage).isEqualTo(5.0)
    }

    @Test
    fun `Urlaub aendern ersetzt den Block`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.abwesenheitEintragen()
        vm.formularAendern { it.copy(von = LocalDate.of(2026, 12, 14), bis = LocalDate.of(2026, 12, 18), notiz = "Ski") }
        vm.uiState.warteAuf { it.formular?.vorschau != null }
        vm.formularSpeichern()
        val alt = vm.uiState.warteAuf { it.bloecke.isNotEmpty() && it.formular == null }.bloecke.single()

        vm.bearbeiten(alt)
        val f = vm.uiState.warteAuf { it.formular?.vorschau != null }.formular!!
        assertThat(f.von).isEqualTo(alt.von)
        assertThat(f.notiz).isEqualTo("Ski")
        assertThat(f.ersetzt?.schluessel).isEqualTo(alt.schluessel)

        // Um zwei Tage verkürzen: 14.–16.12. → 3 Urlaubstage, alter Block weg
        vm.formularAendern { it.copy(bis = LocalDate.of(2026, 12, 16)) }
        vm.uiState.warteAuf { it.formular?.vorschau?.arbeitstage == 3 }
        vm.formularSpeichern()
        val s = vm.uiState.warteAuf { it.formular == null && it.bloecke.singleOrNull()?.anzahlTage == 3 }
        assertThat(s.bloecke.single().schluessel).isNotEqualTo(alt.schluessel)
        assertThat(s.bloecke.single().notiz).isEqualTo("Ski")
        assertThat(s.konto?.rest).isEqualTo(27.0)
    }

    @Test
    fun `Geloeschter Tag im Block bleibt beim Aendern der Notiz geloescht`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        blockierend { abwesenheiten.eintragen(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 18), AbwesenheitsTyp.URLAUB) }
        blockierend {
            val mittwoch = abwesenheiten.alle.first().single { it.datum == LocalDate.of(2026, 12, 16) }
            abwesenheiten.loeschen(mittwoch.id)
        }
        val alt = vm.uiState.warteAuf { it.bloecke.singleOrNull()?.anzahlTage == 4 }.bloecke.single()

        vm.bearbeiten(alt)
        vm.formularAendern { it.copy(notiz = "Berge") }
        val f = vm.uiState.warteAuf { it.formular?.vorschau != null && it.formular?.notiz == "Berge" }.formular!!
        assertThat(f.vorschau?.arbeitstage).isEqualTo(4)
        assertThat(f.vorschau?.urlaubstage).isEqualTo(4.0)
        vm.formularSpeichern()

        val s = vm.uiState.warteAuf { it.formular == null && it.bloecke.singleOrNull()?.notiz == "Berge" }
        assertThat(s.bloecke.single().anzahlTage).isEqualTo(4)
        assertThat(s.konto?.rest).isEqualTo(26.0)
    }

    @Test
    fun `Urlaub ueber den Jahreswechsel bleibt beim Bearbeiten und Loeschen vollstaendig`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.abwesenheitEintragen()
        vm.formularAendern { it.copy(von = LocalDate.of(2026, 12, 28), bis = LocalDate.of(2027, 1, 5), notiz = "Ski") }
        vm.uiState.warteAuf { it.formular?.vorschau != null }
        vm.formularSpeichern()

        // Im Dezember wird der ganze Block mit seinem vollen Zeitraum gezeigt
        val dezember = vm.uiState.warteAuf { it.bloecke.isNotEmpty() && it.formular == null }.bloecke.single()
        assertThat(dezember.von).isEqualTo(LocalDate.of(2026, 12, 28))
        assertThat(dezember.bis).isEqualTo(LocalDate.of(2027, 1, 5))
        val tage = dezember.anzahlTage

        // Nur die Notiz ändern: Die Januartage bleiben erhalten
        vm.bearbeiten(dezember)
        val f = vm.uiState.warteAuf { it.formular?.vorschau != null }.formular!!
        assertThat(f.bis).isEqualTo(LocalDate.of(2027, 1, 5))
        vm.formularAendern { it.copy(notiz = "Berge") }
        vm.formularSpeichern()
        val geaendert = vm.uiState.warteAuf { it.formular == null && it.bloecke.singleOrNull()?.notiz == "Berge" }.bloecke.single()
        assertThat(geaendert.anzahlTage).isEqualTo(tage)

        // Auch im Folgejahr erscheint derselbe vollständige Block
        vm.folgejahr()
        val januar = vm.uiState.warteAuf { it.jahr == 2027 && it.bloecke.isNotEmpty() }.bloecke.single()
        assertThat(januar.schluessel).isEqualTo(geaendert.schluessel)
        assertThat(januar.von).isEqualTo(LocalDate.of(2026, 12, 28))
        assertThat(januar.anzahlTage).isEqualTo(tage)

        // Löschen nennt den ganzen Zeitraum und entfernt ihn in beiden Jahren
        vm.loeschenAnfragen(januar)
        assertThat(vm.uiState.warteAuf { it.loeschenBestaetigen != null }.loeschenBestaetigen?.von).isEqualTo(LocalDate.of(2026, 12, 28))
        vm.loeschenBestaetigen()
        vm.uiState.warteAuf { it.bloecke.isEmpty() && it.loeschenBestaetigen == null }
        vm.vorjahr()
        assertThat(vm.uiState.warteAuf { it.jahr == 2026 }.bloecke).isEmpty()
    }

    @Test
    fun `Uebersicht zeigt Urlaub und Gleittage, weitere Arten nur wenn eingetragen`() {
        val leer = vm().uiState.warteAuf { !it.laden }
        assertThat(leer.uebersicht.map { it.typ }).containsExactly(AbwesenheitsTyp.URLAUB, AbwesenheitsTyp.GLEITTAG).inOrder()
        assertThat(leer.uebersicht.all { it.genommen == 0.0 && it.geplant == 0.0 }).isTrue()

        blockierend {
            abwesenheiten.speichern(Abwesenheit("u1", LocalDate.of(2026, 12, 14), AbwesenheitsTyp.URLAUB))
            abwesenheiten.speichern(Abwesenheit("g1", LocalDate.of(2026, 12, 15), AbwesenheitsTyp.GLEITTAG))
            abwesenheiten.speichern(Abwesenheit("g2", LocalDate.of(2026, 12, 16), AbwesenheitsTyp.GLEITTAG))
            abwesenheiten.speichern(Abwesenheit("k1", LocalDate.of(2026, 12, 17), AbwesenheitsTyp.KRANK))
        }
        val s = vm().uiState.warteAuf { it.uebersicht.size == 3 }
        assertThat(s.uebersicht.map { it.typ })
            .containsExactly(AbwesenheitsTyp.URLAUB, AbwesenheitsTyp.GLEITTAG, AbwesenheitsTyp.KRANK).inOrder()
        assertThat(s.uebersicht[0].geplant).isEqualTo(1.0)
        assertThat(s.uebersicht[1].geplant).isEqualTo(2.0)
        assertThat(s.uebersicht[2].geplant).isEqualTo(1.0)
    }

    @Test
    fun `Gewaehltes Jahr uebersteht das Prozessende`() {
        val handle = SavedStateHandle()
        val vorher = vm(handle)
        vorher.uiState.warteAuf { !it.laden }
        vorher.folgejahr()
        vorher.uiState.warteAuf { it.jahr == 2027 }
        assertThat(vm(handle).uiState.warteAuf { !it.laden }.jahr).isEqualTo(2027)
    }

    @Test
    fun `Jahreswechsel in der Anzeige`() {
        val vm = vm()
        vm.uiState.warteAuf { !it.laden }
        vm.folgejahr()
        val s = vm.uiState.warteAuf { it.jahr == 2027 }
        assertThat(s.vorjahrMoeglich).isTrue()
        assertThat(s.konto?.uebertrag).isEqualTo(30.0) // nichts genommen
        vm.vorjahr()
        assertThat(vm.uiState.warteAuf { it.jahr == 2026 }.jahr).isEqualTo(2026)
    }
}
