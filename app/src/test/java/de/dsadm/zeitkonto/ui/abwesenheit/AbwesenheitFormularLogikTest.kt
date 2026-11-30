package de.dsadm.zeitkonto.ui.abwesenheit

import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Arbeitszeitmodell
import de.dsadm.zeitkonto.domain.model.Einstellungen
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate

class AbwesenheitFormularLogikTest {
    private val daten = KontoDaten(
        Einstellungen(stichtag = LocalDate.of(2026, 1, 1)),
        listOf(
            Arbeitszeitmodell.gleichverteilt(
                "m", LocalDate.of(2026, 1, 1), Duration.ofHours(40),
                setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
            ),
        ),
    )
    private val konto = Zeitkonto(daten)

    private fun aktualisiere(f: AbwesenheitFormular) = AbwesenheitFormularLogik.aktualisiere(f, konto)

    @Test
    fun `ohne Zeitraum nicht speicherbar`() {
        val f = aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.URLAUB))
        assertThat(f.fehler).isEqualTo(FormularFehler.KEIN_ZEITRAUM)
        assertThat(f.speicherbar).isFalse()
    }

    @Test
    fun `Urlaubsvorschau ueber Weihnachten`() {
        val f = aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.URLAUB, LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 31)))
        assertThat(f.fehler).isNull()
        assertThat(f.vorschau?.arbeitstage).isEqualTo(8)
        assertThat(f.vorschau?.urlaubstage).isEqualTo(7.0) // 6 ganze + 24./31. je 0,5
        assertThat(f.speicherbar).isTrue()
    }

    @Test
    fun `halber Gleittag zeigt Saldowirkung`() {
        val f = aktualisiere(
            AbwesenheitFormular(AbwesenheitsTyp.GLEITTAG, LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 27), umfang = Umfang.HALB),
        )
        assertThat(f.vorschau?.soll).isEqualTo(Duration.ofHours(8))
        assertThat(f.vorschau?.urlaubstage).isEqualTo(0.0)
    }

    @Test
    fun `Urlaubsvorschau beachtet Krank und die ersetzte Fassung`() {
        val krank = Abwesenheit("k", LocalDate.of(2026, 11, 25), AbwesenheitsTyp.KRANK)
        val alt = listOf(24, 26).map { Abwesenheit("u$it", LocalDate.of(2026, 11, it), AbwesenheitsTyp.URLAUB, blockId = "b") }
        val mitBestand = Zeitkonto(daten.copy(abwesenheiten = listOf(krank) + alt))
        val f = AbwesenheitFormular(AbwesenheitsTyp.URLAUB, LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 27))
        // Neu eintragen: 24./26. schon Urlaub, 25. krank → nur der 27. verbraucht Urlaub
        assertThat(AbwesenheitFormularLogik.aktualisiere(f, mitBestand).vorschau?.urlaubstage).isEqualTo(1.0)
        // Den Block ändern: die alte Fassung fällt weg, Krank bleibt vorrangig
        val aendern = f.copy(ersetzt = Ersetzung("b", istBlock = true))
        assertThat(AbwesenheitFormularLogik.aktualisiere(aendern, mitBestand).vorschau?.urlaubstage).isEqualTo(3.0)
        assertThat(AbwesenheitFormularLogik.aktualisiere(aendern, mitBestand).vorschau?.arbeitstage).isEqualTo(4)
    }

    @Test
    fun `nur Wochenende ergibt Fehler`() {
        val f = aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.URLAUB, LocalDate.of(2026, 11, 28), LocalDate.of(2026, 11, 29)))
        assertThat(f.fehler).isEqualTo(FormularFehler.KEINE_ARBEITSTAGE)
        assertThat(f.speicherbar).isFalse()
    }

    @Test
    fun `Ende vor Beginn`() {
        val f = aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.URLAUB, LocalDate.of(2026, 11, 27), LocalDate.of(2026, 11, 26)))
        assertThat(f.fehler).isEqualTo(FormularFehler.ENDE_VOR_BEGINN)
    }

    @Test
    fun `Stunden nur bei Dienstreise und Schulung geprueft`() {
        val tag = LocalDate.of(2026, 11, 26)
        assertThat(aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.DIENSTREISE, tag, tag, stundenText = "x")).fehler)
            .isEqualTo(FormularFehler.STUNDEN_UNGUELTIG)
        assertThat(aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.DIENSTREISE, tag, tag, stundenText = "10,5")).speicherbar).isTrue()
        assertThat(aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.URLAUB, tag, tag, stundenText = "x")).speicherbar).isTrue()
    }

    @Test
    fun `einzelner Tag ohne Ende`() {
        val f = aktualisiere(AbwesenheitFormular(AbwesenheitsTyp.KRANK, LocalDate.of(2026, 11, 26)))
        assertThat(f.vorschau?.arbeitstage).isEqualTo(1)
        assertThat(f.speicherbar).isTrue()
    }
}
