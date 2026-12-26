package de.dsadm.zeitkonto.ui

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.ui.kalender.KalenderViewModel
import de.dsadm.zeitkonto.ui.urlaub.UrlaubViewModel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/** Tabs behalten ihr ViewModel: Ohne Blättern folgen Kalender und Urlaub dem heutigen Datum. */
@RunWith(RobolectricTestRunner::class)
class JahreswechselTest : ViewModelTestBasis() {

    private fun stelle(jahr: Int, monat: Int, tag: Int) {
        zeit.aktuell = LocalDateTime.of(jahr, monat, tag, 12, 0).atZone(zeit.zone()).toInstant()
    }

    /** Neuer Datenstand, damit neu gerechnet wird (sonst tut das der Minutentakt). */
    private fun datenAendern(tag: LocalDate) = blockierend { abwesenheiten.eintragen(tag, tag, AbwesenheitsTyp.URLAUB) }

    @Test
    fun `Kalender zeigt nach Neujahr den neuen Monat`() {
        stelle(2026, 12, 31)
        val vm = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet()
        vm.uiState.warteAuf { it.monat == YearMonth.of(2026, 12) }
        stelle(2027, 1, 1)
        datenAendern(LocalDate.of(2027, 1, 4))
        vm.uiState.warteAuf { it.monat == YearMonth.of(2027, 1) && it.aktuellerMonat }
    }

    @Test
    fun `Kalender behaelt einen geblaetterten Monat, Heute folgt wieder dem Datum`() {
        stelle(2026, 12, 31)
        val vm = KalenderViewModel(SavedStateHandle(), konto, zeit).verwaltet()
        vm.uiState.warteAuf { !it.laden }
        vm.vorMonat()
        vm.uiState.warteAuf { it.monat == YearMonth.of(2026, 11) }
        stelle(2027, 1, 1)
        datenAendern(LocalDate.of(2027, 1, 4))
        vm.uiState.warteAuf { !it.laden && it.monat == YearMonth.of(2026, 11) && !it.aktuellerMonat }
        vm.heute()
        vm.uiState.warteAuf { it.monat == YearMonth.of(2027, 1) }
        stelle(2027, 2, 1)
        datenAendern(LocalDate.of(2027, 2, 1))
        vm.uiState.warteAuf { it.monat == YearMonth.of(2027, 2) }
    }

    @Test
    fun `Urlaub zeigt nach Neujahr das neue Jahr`() {
        stelle(2026, 12, 31)
        val vm = UrlaubViewModel(SavedStateHandle(), konto, abwesenheiten, konfig, zeit).verwaltet()
        vm.uiState.warteAuf { it.jahr == 2026 }
        stelle(2027, 1, 1)
        datenAendern(LocalDate.of(2027, 1, 4))
        vm.uiState.warteAuf { it.jahr == 2027 }
    }

    @Test
    fun `Urlaub behaelt ein geblaettertes Jahr`() {
        stelle(2026, 12, 31)
        val vm = UrlaubViewModel(SavedStateHandle(), konto, abwesenheiten, konfig, zeit).verwaltet()
        vm.uiState.warteAuf { !it.laden }
        vm.folgejahr()
        vm.folgejahr()
        vm.uiState.warteAuf { it.jahr == 2028 }
        stelle(2027, 1, 1)
        datenAendern(LocalDate.of(2027, 1, 4))
        vm.uiState.warteAuf { it.jahr == 2028 && it.uebersicht.isNotEmpty() }
    }
}
