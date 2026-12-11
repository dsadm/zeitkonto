package de.dsadm.zeitkonto.schnellzugriff

import android.content.Context
import android.service.quicksettings.Tile
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import de.dsadm.zeitkonto.data.BERLIN
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Zeitbuchung
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.ui.ViewModelTestBasis
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlin.time.Duration.Companion.seconds

class ZaehlenderAktualisierer : SchnellzugriffAktualisierer {
    var aufrufe = 0
    override suspend fun aktualisieren() {
        aufrufe++
    }
}

@RunWith(RobolectricTestRunner::class)
class SchnellzugriffTest : ViewModelTestBasis() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val aktualisierer = ZaehlenderAktualisierer()
    private lateinit var aktionen: SchnellAktionen

    @Before
    fun setUp() {
        aktionen = SchnellAktionen(konto, buchungen, zeit, aktualisierer)
    }

    private fun status() = runBlocking { aktionen.status() }
    private fun uhr(stunde: Int, minute: Int = 0) {
        zeit.aktuell = um(25, stunde, minute)
    }

    @Test
    fun `Kommen, Pause und Gehen ueber den Schnellzugriff`() {
        assertThat(status().status).isEqualTo(StempelStatus.NICHT_ANWESEND)
        assertThat(status().stempelnMoeglich).isTrue()

        runBlocking { aktionen.kommenOderGehen() }
        var s = status()
        assertThat(s.status).isEqualTo(StempelStatus.ARBEITET)
        assertThat(s.seit).isEqualTo(LocalTime.of(8, 0))

        uhr(12)
        runBlocking { aktionen.pauseUmschalten() }
        s = status()
        assertThat(s.status).isEqualTo(StempelStatus.IN_PAUSE)
        assertThat(s.seit).isEqualTo(LocalTime.of(12, 0))

        uhr(12, 30)
        runBlocking { aktionen.pauseUmschalten() }
        s = status()
        assertThat(s.status).isEqualTo(StempelStatus.ARBEITET)
        assertThat(s.seit).isEqualTo(LocalTime.of(8, 0))

        uhr(17)
        runBlocking { aktionen.kommenOderGehen() }
        s = status()
        assertThat(s.status).isEqualTo(StempelStatus.NICHT_ANWESEND)
        assertThat(s.seit).isNull()
        assertThat(s.istHeute).isEqualTo(Duration.ofMinutes(8 * 60 + 30))
        assertThat(aktualisierer.aufrufe).isEqualTo(4)
    }

    @Test
    fun `Gehen beendet auch eine laufende Pause`() {
        runBlocking { aktionen.kommenOderGehen() }
        uhr(12)
        runBlocking { aktionen.pauseUmschalten() }
        uhr(12, 30)
        runBlocking { aktionen.kommenOderGehen() }
        assertThat(status().status).isEqualTo(StempelStatus.NICHT_ANWESEND)
        assertThat(runBlocking { buchungen.offene.first() }).isEmpty()
    }

    @Test
    fun `Pause ohne Anwesenheit tut nichts`() {
        assertThat(runBlocking { aktionen.pauseUmschalten() }).isNull()
        assertThat(runBlocking { buchungen.alle.first() }).isEmpty()
        assertThat(aktualisierer.aufrufe).isEqualTo(0)
    }

    @Test
    fun `Heute, voraussichtliches Gehen und Saldo bis gestern`() {
        modellAb(LocalDate.of(2026, 11, 23))
        blockierend { buchungen.speichern(Zeitbuchung("mo", um(23, 8), um(23, 17), BERLIN, BuchungsTyp.ARBEIT)) }
        runBlocking { aktionen.kommenOderGehen() }
        uhr(10)
        val s = status()
        assertThat(s.istHeute).isEqualTo(Duration.ofHours(2))
        assertThat(s.sollHeute).isEqualTo(Duration.ofHours(8))
        // 8 h netto + 30 min Pause nach ArbZG
        assertThat(s.gehenUm).isEqualTo(LocalTime.of(16, 30))
        // Mo: 9 h brutto − 30 min Pause − 8 h Soll = +0:30; Di: −8:00
        assertThat(s.saldoVortag).isEqualTo(Duration.ofMinutes(30 - 8 * 60))
        assertThat(s.stand).isEqualTo(LocalTime.of(10, 0))
    }

    @Test
    fun `Vergessene Buchung vom Vortag wird nicht per Schnellzugriff beendet`() {
        blockierend { buchungen.speichern(Zeitbuchung("alt", um(24, 8), null, BERLIN, BuchungsTyp.ARBEIT)) }
        val s = status()
        assertThat(s.vergessen).isTrue()
        assertThat(s.stempelnMoeglich).isFalse()
        assertThat(runBlocking { aktionen.kommenOderGehen() }).isNull()
        assertThat(runBlocking { buchungen.offene.first() }.single().id).isEqualTo("alt")
        assertThat(KachelTexte.anzeige(context, s).hinweis).isEqualTo("Tippen öffnet die App")
    }

    @Test
    fun `Texte fuer Widget und Kachel`() {
        val nicht = status()
        assertThat(WidgetTexte.titel(context, nicht)).isEqualTo("Nicht anwesend")
        assertThat(WidgetTexte.kommenGehen(context, nicht)).isEqualTo("Kommen")
        KachelTexte.anzeige(context, nicht).let {
            assertThat(it.aktiv).isFalse()
            assertThat(it.untertitel).isEqualTo("Nicht anwesend")
            assertThat(it.hinweis).isEqualTo("Tippen für Kommen")
        }

        runBlocking { aktionen.kommenOderGehen() }
        val da = status()
        assertThat(WidgetTexte.titel(context, da)).isEqualTo("Anwesend seit 08:00")
        assertThat(WidgetTexte.kommenGehen(context, da)).isEqualTo("Gehen")
        assertThat(WidgetTexte.pause(context, da)).isEqualTo("Pause")
        assertThat(WidgetTexte.heute(context, da)).isEqualTo("Heute 0:00 von 8:00 (Stand 08:00)")
        KachelTexte.anzeige(context, da).let {
            assertThat(it.aktiv).isTrue()
            assertThat(it.untertitel).isEqualTo("Seit 08:00")
            assertThat(it.hinweis).isEqualTo("Tippen für Gehen")
        }
        assertThat(if (KachelTexte.anzeige(context, da).aktiv) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE).isEqualTo(Tile.STATE_ACTIVE)

        uhr(12)
        runBlocking { aktionen.pauseUmschalten() }
        val pause = status()
        assertThat(WidgetTexte.titel(context, pause)).isEqualTo("Pause seit 12:00")
        assertThat(WidgetTexte.pause(context, pause)).isEqualTo("Pause beenden")
        assertThat(KachelTexte.anzeige(context, pause).untertitel).isEqualTo("Pause seit 12:00")
    }

    @Test
    fun `Widget zeigt Status, Werte und beide Knoepfe`() {
        runBlocking { aktionen.kommenOderGehen() }
        val s = status()
        rendern(s, DpSize(250.dp, 160.dp)) {
            onNode(hasText("Anwesend seit 08:00")).assertExists()
            onNode(hasText("Saldo bis gestern 0:00")).assertExists()
            onNode(hasTextEqualTo("Gehen")).assertExists()
            onNode(hasTextEqualTo("Pause")).assertExists()
        }
    }

    @Test
    fun `Flaches Widget zeigt nur den Knopf`() {
        // Eine Zeile hoch: Titel und Knopf passen nicht beide – der Knopf darf nicht abgeschnitten werden
        rendern(status(), DpSize(120.dp, 60.dp)) {
            onNode(hasText("Nicht anwesend")).assertDoesNotExist()
            onNode(hasTextEqualTo("Kommen")).assertExists()
        }
    }

    @Test
    fun `Kleines Widget zeigt nur Status und Kommen`() {
        rendern(status(), DpSize(120.dp, 100.dp)) {
            onNode(hasText("Nicht anwesend")).assertExists()
            onNode(hasTextEqualTo("Kommen")).assertExists()
            onNode(hasTextEqualTo("Pause")).assertDoesNotExist()
            onNode(hasText("Saldo bis gestern")).assertDoesNotExist()
        }
    }

    /** Daten vorher erzeugen: im Glance-Testblock läuft eine Uhr mit Zeitlimit. */
    private fun rendern(s: SchnellStatus, groesse: DpSize, pruefen: GlanceAppWidgetUnitTest.() -> Unit) =
        runGlanceAppWidgetUnitTest(timeout = 20.seconds) {
            setContext(context)
            setAppWidgetSize(groesse)
            provideComposable { WidgetInhalt(s) }
            pruefen()
        }
}

@RunWith(RobolectricTestRunner::class)
class SchnellzugriffOhneEinrichtungTest : ViewModelTestBasis(einrichten = false) {
    @Test
    fun `Vor der Einrichtung fuehrt der Schnellzugriff in die App`() {
        val aktionen = SchnellAktionen(konto, buchungen, zeit, ZaehlenderAktualisierer())
        val s = runBlocking { aktionen.status() }
        assertThat(s.eingerichtet).isFalse()
        assertThat(runBlocking { aktionen.kommenOderGehen() }).isNull()
        assertThat(runBlocking { buchungen.alle.first() }).isEmpty()
        val c: Context = ApplicationProvider.getApplicationContext()
        assertThat(WidgetTexte.titel(c, s)).isEqualTo("Zeitkonto einrichten")
    }
}
