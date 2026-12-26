package de.dsadm.zeitkonto.ui

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.ui.kalender.KalenderViewModel
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoViewModel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.LocalDate

/** Nach Mitternacht läuft die Nachtschicht weiter: Ihr Tag ist noch offen, kein rotes Minus. */
@RunWith(RobolectricTestRunner::class)
class NachtschichtAnzeigeTest : ViewModelTestBasis() {

    private fun schicht(tag: Int) {
        modellAb(LocalDate.of(2026, 11, 1))
        blockierend { buchungen.speichern(Zeitbuchung("n", um(tag, 22), null, BERLIN, BuchungsTyp.ARBEIT)) }
        zeit.aktuell = um(tag + 1, 1)
    }

    @Test
    fun `Kalender wertet den Tag der laufenden Schicht und den neuen Tag nicht`() {
        schicht(24)
        val s = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet().uiState.warteAuf { !it.laden }
        assertThat(s.wochen.flatten().filter { it.laeuft }.map { it.datum })
            .containsExactly(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 25))
        // −5:00 aus der Schicht (3 von 8 h) und −8:00 vom noch nicht begonnenen Tag
        assertThat(s.laufenderTag).isEqualTo(Duration.ofHours(-13))
    }

    @Test
    fun `Zeitkonto zaehlt die laufende Schicht zum offenen Stand`() {
        schicht(24)
        val s = ZeitkontoViewModel(SavedStateHandle(), konto, abwesenheiten, zeit).verwaltet().uiState.warteAuf { !it.laden }
        assertThat(s.tagOffen).isTrue()
        assertThat(s.laufenderTag).isEqualTo(Duration.ofHours(-13))
        assertThat(s.wochen.flatMap { it.tage }.filter { it.laeuft }.map { it.datum })
            .containsExactly(LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 25))
    }

    @Test
    fun `Schicht von Sonntag auf Montag bleibt in der Vorwoche offen`() {
        schicht(29)
        val s = ZeitkontoViewModel(SavedStateHandle(), konto, abwesenheiten, zeit).verwaltet().uiState.warteAuf { !it.laden }
        val vorwoche = s.wochen[1]
        assertThat(vorwoche.tage.last().datum).isEqualTo(LocalDate.of(2026, 11, 29))
        assertThat(vorwoche.tage.last().laeuft).isTrue()
        // Sonntag ohne Soll: 3 h Plus; Montag −8:00
        assertThat(s.laufenderTag).isEqualTo(Duration.ofHours(-5))
    }
}
