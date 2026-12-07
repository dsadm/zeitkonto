package de.dsadm.zeitkonto.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.ui.heute.BuchungZeile
import de.dsadm.zeitkonto.ui.heute.HeuteScreen
import de.dsadm.zeitkonto.ui.heute.HeuteUiState
import de.dsadm.zeitkonto.ui.kalender.KalenderScreen
import de.dsadm.zeitkonto.ui.kalender.KalenderTag
import de.dsadm.zeitkonto.ui.kalender.KalenderUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import de.dsadm.zeitkonto.ui.urlaub.AbwesenheitsBlock
import de.dsadm.zeitkonto.ui.urlaub.UrlaubAktionen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubScreen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubUiState
import de.dsadm.zeitkonto.ui.zeitkonto.TagZeile
import de.dsadm.zeitkonto.ui.zeitkonto.WocheZeile
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoScreen
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoUiState
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.IsoFields

/**
 * Erzeugt die Screenshots für die README (docs/screenshots) mit erfundenen Beispieldaten,
 * nur wenn ZK_VORSCHAU auf ein Verzeichnis zeigt (sonst übersprungen):
 * `ZK_VORSCHAU=docs/screenshots ./gradlew :app:testDebugUnitTest --tests '*ReadmeBilder*'`
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w411dp-h891dp-xxhdpi")
open class ReadmeBilder {
    @get:Rule
    val compose = createComposeRule()

    private val ziel: File? = System.getenv("ZK_VORSCHAU")?.let(::File)

    private val heute = LocalDate.of(2026, 11, 25)

    private fun bild(name: String, dunkel: Boolean = false, inhalt: @Composable () -> Unit) {
        assumeTrue(ziel != null)
        compose.setContent {
            ZeitkontoTheme(dunkel = dunkel) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { inhalt() }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        ziel!!.mkdirs()
        File(ziel, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val heuteState = HeuteUiState(
        laden = false,
        datum = heute,
        ist = Duration.ofMinutes(5 * 60 + 37),
        soll = Duration.ofHours(8),
        fortschritt = 0.70f,
        tagessaldo = Duration.ofMinutes(-143),
        status = StempelStatus.ARBEITET,
        seit = LocalTime.of(12, 20),
        gehenUm = LocalTime.of(16, 12),
        saldoGesamt = Duration.ofMinutes(1105),
        uhrzeit = LocalTime.of(13, 42),
        buchungen = listOf(
            BuchungZeile("1", BuchungsTyp.ARBEIT, LocalTime.of(7, 35), LocalTime.of(11, 50), Duration.ofMinutes(255), laeuft = false),
            BuchungZeile("2", BuchungsTyp.PAUSE, LocalTime.of(11, 50), LocalTime.of(12, 20), Duration.ofMinutes(30), laeuft = false),
            BuchungZeile("3", BuchungsTyp.ARBEIT, LocalTime.of(12, 20), null, Duration.ofMinutes(82), laeuft = true),
        ),
    )

    private fun zeitkontoState(): ZeitkontoUiState {
        val salden = listOf(95, -40, 130, 0, 210, -480, 75, 60, 145, -15, 90, 35)
        val wochen = salden.mapIndexed { i, s ->
            val montag = heute.with(DayOfWeek.MONDAY).minusWeeks(i.toLong())
            val soll = Duration.ofHours(if (i == 0) 24 else 40)
            // Laufende Woche Mo–Mi mit Tagen (in der App aufgeklappt): +1:30, +2:28, heute -2:23
            val tage = if (i != 0) emptyList() else listOf(90, 148, -143).mapIndexed { t, m ->
                val acht = Duration.ofHours(8)
                TagZeile(montag.plusDays(t.toLong()), acht, acht.plusMinutes(m.toLong()), Duration.ofMinutes(m.toLong()), null, null, t == 1)
            }
            WocheZeile(
                jahr = montag.get(IsoFields.WEEK_BASED_YEAR), kw = montag.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
                von = montag, bis = if (i == 0) heute else montag.plusDays(6),
                soll = soll, ist = soll.plusMinutes(s.toLong()), saldo = Duration.ofMinutes(s.toLong()),
                tage = tage, aktuell = i == 0,
            )
        }
        return ZeitkontoUiState(
            laden = false,
            saldo = Duration.ofMinutes(1105),
            saldoVortag = Duration.ofMinutes(1105 + 143),
            gleittage = 1105 / 480.0,
            geplanteGleittage = 1.0,
            saldoNachPlanung = Duration.ofMinutes(1105 - 480),
            obergrenze = Duration.ofHours(40),
            wochen = wochen,
            tagOffen = true,
        )
    }

    private fun kalenderState(): KalenderUiState {
        val monat = YearMonth.from(heute)
        val start = monat.atDay(1).with(DayOfWeek.MONDAY)
        val ende = monat.atEndOfMonth().with(DayOfWeek.SUNDAY)
        val homeoffice = setOf(3, 6, 12, 20, 24)
        val urlaub = 16..18
        val salden = listOf(35, -20, 50, 0, 75, -10, 25, 40, -35, 15, 60, 5, 20)
        var n = 0
        val tage = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(ende) }.map { d ->
            val imMonat = YearMonth.from(d) == monat
            val arbeitstag = d.dayOfWeek < DayOfWeek.SATURDAY
            val tag = d.dayOfMonth
            val abwesenheit = when {
                !imMonat || !arbeitstag -> null
                tag in urlaub -> AbwesenheitsTyp.URLAUB
                tag == 9 -> AbwesenheitsTyp.KRANK
                tag == 27 -> AbwesenheitsTyp.GLEITTAG
                else -> null
            }
            val gestempelt = imMonat && arbeitstag && abwesenheit == null && !d.isAfter(heute)
            KalenderTag(
                datum = d, imMonat = imMonat, heute = d == heute,
                feiertag = if (d == LocalDate.of(2026, 11, 1)) FeiertagArt.ALLERHEILIGEN else null,
                abwesenheit = abwesenheit, abwesenheitHalb = false,
                homeoffice = imMonat && tag in homeoffice && gestempelt,
                hatBuchungen = gestempelt, offeneBuchung = false,
                saldo = when {
                    gestempelt && d != heute -> Duration.ofMinutes(salden[n++ % salden.size].toLong())
                    imMonat && abwesenheit != null && !d.isAfter(heute) -> Duration.ZERO
                    else -> null
                },
                arbeitstag = arbeitstag,
            ).let {
                // Heute ist vorausgewählt: die Detailzeile zeigt Zeiten, Pause und Bilanz
                if (d == heute) it.copy(
                    homeoffice = true, kommen = LocalTime.of(7, 50), gehen = LocalTime.of(16, 40), pause = Duration.ofMinutes(30),
                    ist = Duration.ofMinutes(500), soll = Duration.ofHours(8), saldo = Duration.ofMinutes(20),
                ) else it.copy(soll = if (imMonat && arbeitstag) Duration.ofHours(8) else Duration.ZERO)
            }
        }.toList()
        return KalenderUiState(
            laden = false, monat = monat, wochen = tage.chunked(7),
            sollMonat = Duration.ofHours(17 * 8L), istMonat = Duration.ofHours(17 * 8L).plusMinutes(265),
        )
    }

    private fun urlaubState(): UrlaubUiState {
        val konto = UrlaubsKonto(
            jahr = 2026, anspruch = 30.0, uebertrag = 4.0, verfallsdatum = LocalDate.of(2026, 3, 31),
            verfallen = 0.0, genommen = 24.5, geplant = 3.0, verfallDroht = false,
        )
        fun block(id: String, typ: AbwesenheitsTyp, umfang: Umfang, von: LocalDate, bis: LocalDate, tage: Int, urlaub: Double, notiz: String? = null) =
            AbwesenheitsBlock(id, tage > 1, typ, umfang, von, bis, tage, urlaub, notiz, von.isAfter(heute))
        val bloecke = listOf(
            block("1", AbwesenheitsTyp.URLAUB, Umfang.GANZ, LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 30), 3, 3.0),
            block("2", AbwesenheitsTyp.GLEITTAG, Umfang.GANZ, LocalDate.of(2026, 11, 27), LocalDate.of(2026, 11, 27), 1, 0.0),
            block("3", AbwesenheitsTyp.URLAUB, Umfang.GANZ, LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 18), 3, 3.0),
            block("4", AbwesenheitsTyp.KRANK, Umfang.GANZ, LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 9), 1, 0.0),
            block("5", AbwesenheitsTyp.URLAUB, Umfang.GANZ, LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 21), 15, 15.0, if (java.util.Locale.getDefault().language == "de") "Sommerurlaub" else "Summer vacation"),
            block("6", AbwesenheitsTyp.SCHULUNG, Umfang.GANZ, LocalDate.of(2026, 6, 9), LocalDate.of(2026, 6, 10), 2, 0.0),
        )
        return UrlaubUiState(laden = false, jahr = 2026, konto = konto, bloecke = bloecke, vorjahrMoeglich = true)
    }

    @Test
    fun heute() = bild("heute") { HeuteScreen(heuteState, {}, {}, {}, {}) }

    @Test
    fun heuteDunkel() = bild("heute-dunkel", dunkel = true) { HeuteScreen(heuteState, {}, {}, {}, {}) }

    @Test
    fun zeitkonto() = bild("zeitkonto") { ZeitkontoScreen(zeitkontoState(), {}, {}, {}, {}) }

    @Test
    fun kalender() = bild("kalender") { KalenderScreen(kalenderState(), {}, {}, {}, {}) }

    @Test
    fun urlaub() = bild("urlaub") { UrlaubScreen(urlaubState(), UrlaubAktionen()) }
}
