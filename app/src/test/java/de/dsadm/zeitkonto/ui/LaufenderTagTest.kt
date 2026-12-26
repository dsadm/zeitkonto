package de.dsadm.zeitkonto.ui

import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.ui.common.minusNurVomLaufendenTag
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoUiState
import org.junit.Test
import java.time.Duration

/** Ein Minus, das nur vom noch offenen heutigen Tag kommt, wird nicht als Defizit gewertet. */
class LaufenderTagTest {
    private fun h(stunden: Long) = Duration.ofHours(stunden)

    @Test
    fun `Minus nur vom laufenden Tag ist noch offen`() {
        // Vorher +2:00, heute bisher −5:00 → −3:00 kommt allein vom laufenden Tag
        assertThat(minusNurVomLaufendenTag(h(-3), h(-5))).isTrue()
        // Der Tag selbst
        assertThat(minusNurVomLaufendenTag(h(-5), h(-5))).isTrue()
    }

    @Test
    fun `Schon vorher im Minus bleibt eine Wertung`() {
        // Vorher −1:00, heute bisher −2:00
        assertThat(minusNurVomLaufendenTag(h(-3), h(-2))).isFalse()
    }

    @Test
    fun `Abgeschlossener Tag oder kein Minus`() {
        assertThat(minusNurVomLaufendenTag(h(-3), null)).isFalse()
        assertThat(minusNurVomLaufendenTag(h(2), h(-5))).isFalse()
        assertThat(minusNurVomLaufendenTag(Duration.ZERO, h(-5))).isFalse()
    }

    @Test
    fun `Sekunden unter einer Minute sind weder Minus noch Defizit`() {
        fun s(sekunden: Long) = Duration.ofSeconds(sekunden)
        // Angezeigt wird „0:00“
        assertThat(minusNurVomLaufendenTag(s(-20), h(-5))).isFalse()
        // Vorher −0:00 (−20 s), heute −5 h: das angezeigte Minus kommt allein vom laufenden Tag
        assertThat(minusNurVomLaufendenTag(h(-5).plusSeconds(-20), h(-5))).isTrue()
    }

    @Test
    fun `Zeitkonto kennt den Beitrag des laufenden Tages`() {
        val offen = ZeitkontoUiState(saldo = h(-3), saldoVortag = h(2), tagOffen = true)
        assertThat(offen.laufenderTag).isEqualTo(h(-5))
        assertThat(offen.copy(tagOffen = false).laufenderTag).isNull()
    }
}
