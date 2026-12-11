package de.dsadm.zeitkonto.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsActions
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.ui.heute.BuchungZeile
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.domain.rechner.TagesWarnung
import de.dsadm.zeitkonto.domain.rechner.UrlaubsKonto
import de.dsadm.zeitkonto.ui.heute.HeuteScreen
import de.dsadm.zeitkonto.ui.heute.HeuteUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import de.dsadm.zeitkonto.ui.urlaub.AbwesenheitsBlock
import de.dsadm.zeitkonto.ui.urlaub.UrlaubAktionen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubScreen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubUiState
import de.dsadm.zeitkonto.ui.urlaub.UebersichtZeile
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoScreen
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoUiState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import de.dsadm.zeitkonto.ui.kalender.KalenderScreen
import de.dsadm.zeitkonto.ui.kalender.KalenderTag
import de.dsadm.zeitkonto.ui.kalender.KalenderUiState
import java.time.DayOfWeek
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** Render-Tests der zustandslosen Screens mit festem UiState. */
@RunWith(RobolectricTestRunner::class)
class ScreenTests {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Heute zeigt Zeit, Gehen-Zeit und passende Knoepfe`() {
        var gekommen = false
        var gegangen = false
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 25),
                        ist = Duration.ofMinutes(250),
                        soll = Duration.ofHours(8),
                        fortschritt = 0.52f,
                        status = StempelStatus.ARBEITET,
                        gehenUm = LocalTime.of(16, 30),
                        warnungen = setOf(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN),
                    ),
                    onKommen = { gekommen = true },
                    onPause = {},
                    onGehen = { gegangen = true },
                    onHomeoffice = {},
                )
            }
        }
        compose.onNodeWithTag("ist").assertTextEquals("4:10")
        compose.onNodeWithTag("heute_liste").performScrollToNode(hasTestTag("gehen_um"))
        compose.onNodeWithText("Soll erreicht um").assertIsDisplayed()
        compose.onNodeWithText("16:30").assertIsDisplayed()
        compose.onNodeWithText("Mehr als 10:00 Arbeitszeit heute").assertIsDisplayed()
        // Bei der Arbeit nur Pause und Gehen
        compose.onNodeWithTag("kommen").assertDoesNotExist()
        compose.onNodeWithTag("pause").assertIsEnabled()
        compose.onNodeWithTag("gehen").assertIsEnabled().performClick()
        assertTrue(gegangen)
        assertTrue(!gekommen)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "en-rUS")
    fun `Heute auf Englisch`() {
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 25),
                        ist = Duration.ofMinutes(250),
                        soll = Duration.ofHours(8),
                        fortschritt = 0.52f,
                        status = StempelStatus.ARBEITET,
                        gehenUm = LocalTime.of(16, 30),
                        warnungen = setOf(TagesWarnung.HOECHSTARBEITSZEIT_UEBERSCHRITTEN),
                    ),
                    onKommen = {}, onPause = {}, onGehen = {}, onHomeoffice = {},
                )
            }
        }
        compose.onNodeWithTag("heute_liste").performScrollToNode(hasTestTag("gehen_um"))
        compose.onNodeWithText("Target reached at").assertIsDisplayed()
        compose.onNodeWithText("More than 10:00 of working time today").assertIsDisplayed()
        compose.onNodeWithText("Clock out").assertIsDisplayed()
    }

    @Test
    fun `Heute ohne Anwesenheit zeigt nur Kommen, an freien Tagen ohne Balken`() {
        var gekommen = false
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(laden = false, datum = LocalDate.of(2026, 11, 29), status = StempelStatus.NICHT_ANWESEND),
                    onKommen = { gekommen = true }, onPause = {}, onGehen = {}, onHomeoffice = {},
                )
            }
        }
        compose.onNodeWithText("Freier Tag").assertIsDisplayed()
        compose.onNodeWithTag("fortschritt").assertDoesNotExist()
        compose.onNodeWithText("Tagessaldo").assertDoesNotExist()
        compose.onNodeWithTag("pause").assertDoesNotExist()
        compose.onNodeWithTag("gehen").assertDoesNotExist()
        compose.onNodeWithTag("kommen").performClick()
        assertTrue(gekommen)
    }

    @Test
    fun `Heute zeigt waehrend der Arbeit die Restzeit und Homeoffice als Chip`() {
        var homeoffice: Boolean? = null
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 25),
                        ist = Duration.ofMinutes(252),
                        soll = Duration.ofHours(8),
                        tagessaldo = Duration.ofMinutes(-228),
                        status = StempelStatus.ARBEITET,
                    ),
                    onKommen = {}, onPause = {}, onGehen = {}, onHomeoffice = { homeoffice = it },
                )
            }
        }
        compose.onNodeWithText("Noch offen").assertIsDisplayed()
        compose.onNodeWithText("3:48").assertIsDisplayed()
        compose.onNodeWithText("Tagessaldo").assertDoesNotExist()
        compose.onNodeWithTag("homeoffice").performClick()
        assertTrue(homeoffice == true)
    }

    @Test
    fun `Heute morgens vor dem ersten Stempel zeigt offene Zeit statt rotem Minus`() {
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 30),
                        soll = Duration.ofHours(8),
                        tagessaldo = Duration.ofHours(-8),
                        status = StempelStatus.NICHT_ANWESEND,
                    ),
                    onKommen = {}, onPause = {}, onGehen = {}, onHomeoffice = {},
                )
            }
        }
        compose.onNodeWithText("Noch offen").assertIsDisplayed()
        compose.onNodeWithText("8:00").assertIsDisplayed()
        compose.onNodeWithText("Tagessaldo").assertDoesNotExist()
    }

    @Test
    fun `Heute mit vergessener Buchung zeigt Hinweis und Kommen`() {
        var korrigiert: LocalDate? = null
        var gekommen = false
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 30),
                        soll = Duration.ofHours(8),
                        vergesseneTage = listOf(LocalDate.of(2026, 11, 27)),
                    ),
                    onKommen = { gekommen = true }, onPause = {}, onGehen = {}, onHomeoffice = {},
                    onKorrigieren = { korrigiert = it },
                )
            }
        }
        // Kommen bleibt möglich (das ViewModel fragt vorher nach dem Ende), der Hinweis führt zum Tag
        compose.onNodeWithTag("kommen").performClick()
        compose.onNodeWithText("Korrigieren", substring = true, ignoreCase = true).performClick()
        assertTrue(gekommen)
        assertTrue(korrigiert == LocalDate.of(2026, 11, 27))
    }

    @Test
    fun `Heute in der Pause zeigt Pause seit und Pause beenden`() {
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 25),
                        soll = Duration.ofHours(8),
                        status = StempelStatus.IN_PAUSE,
                        seit = LocalTime.of(12, 0),
                        buchungen = listOf(
                            BuchungZeile("a", BuchungsTyp.ARBEIT, LocalTime.of(8, 0), null, Duration.ofHours(4), laeuft = true),
                            BuchungZeile("p", BuchungsTyp.PAUSE, LocalTime.of(12, 0), null, Duration.ofMinutes(5), laeuft = true),
                        ),
                    ),
                    onKommen = {}, onPause = {}, onGehen = {}, onHomeoffice = {},
                )
            }
        }
        compose.onNodeWithTag("status").assertTextEquals("Pause seit 12:00")
        compose.onNodeWithText("Pause beenden").assertIsDisplayed()
        compose.onNodeWithTag("gehen").assertIsEnabled()
    }

    @Test
    fun `Heute zeigt Saldo-Chip zum Zeitkonto und die Zeitleiste der Buchungen`() {
        var zumSaldo = false
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 25),
                        ist = Duration.ofMinutes(337),
                        soll = Duration.ofHours(8),
                        fortschritt = 0.7f,
                        status = StempelStatus.ARBEITET,
                        gehenUm = LocalTime.of(16, 12),
                        saldoGesamt = Duration.ofMinutes(1105),
                        uhrzeit = LocalTime.of(13, 42),
                        buchungen = listOf(
                            BuchungZeile("1", BuchungsTyp.ARBEIT, LocalTime.of(7, 35), LocalTime.of(11, 50), Duration.ofMinutes(255), laeuft = false),
                            BuchungZeile("2", BuchungsTyp.PAUSE, LocalTime.of(11, 50), LocalTime.of(12, 20), Duration.ofMinutes(30), laeuft = false),
                            BuchungZeile("3", BuchungsTyp.ARBEIT, LocalTime.of(12, 20), null, Duration.ofMinutes(82), laeuft = true),
                        ),
                    ),
                    onKommen = {}, onPause = {}, onGehen = {}, onHomeoffice = {},
                    onSaldo = { zumSaldo = true },
                )
            }
        }
        compose.onNodeWithText("Saldo +18:25").assertIsDisplayed()
        compose.onNodeWithTag("saldo_chip").performClick()
        assertTrue(zumSaldo)
        compose.onNodeWithTag("fortschritt").assertExists()
        compose.onNodeWithTag("heute_liste").performScrollToNode(hasTestTag("zeitleiste"))
        compose.onNodeWithTag("zeitleiste").assertExists()
        compose.onNodeWithText("07:35").assertExists()
        compose.onNodeWithText("Soll 16:12").assertExists()
    }

    @Test
    fun `Heute ohne Gesamtsaldo und ohne Buchungen zeigt weder Chip noch Zeitleiste`() {
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(laden = false, datum = LocalDate.of(2026, 11, 25), soll = Duration.ofHours(8)),
                    onKommen = {}, onPause = {}, onGehen = {}, onHomeoffice = {},
                )
            }
        }
        compose.onNodeWithTag("saldo_chip").assertDoesNotExist()
        compose.onNodeWithTag("zeitleiste").assertDoesNotExist()
    }

    @Test
    fun `Abgeschlossene Buchung laesst sich ueber die Bedienhilfe loeschen`() {
        var geloescht: String? = null
        compose.setContent {
            ZeitkontoTheme {
                HeuteScreen(
                    state = HeuteUiState(
                        laden = false,
                        datum = LocalDate.of(2026, 11, 25),
                        buchungen = listOf(BuchungZeile("b1", BuchungsTyp.ARBEIT, LocalTime.of(8, 0), LocalTime.of(8, 0), Duration.ZERO, laeuft = false)),
                    ),
                    onKommen = {}, onPause = {}, onGehen = {}, onHomeoffice = {},
                    onLoeschen = { geloescht = it },
                )
            }
        }
        compose.onNodeWithTag("heute_liste").performScrollToNode(hasText("08:00 – 08:00"))
        val aktionen = compose.onNodeWithText("08:00 – 08:00").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { aktionen.single { it.label == "Buchung löschen" }.action() }
        assertTrue(geloescht == "b1")
    }

    private fun kalenderState(monat: YearMonth): KalenderUiState {
        val start = monat.atDay(1).with(DayOfWeek.MONDAY)
        val ende = monat.atEndOfMonth().with(DayOfWeek.SUNDAY)
        val tage = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(ende) }.map {
            KalenderTag(
                datum = it, imMonat = YearMonth.from(it) == monat, heute = false, feiertag = null,
                abwesenheit = null, abwesenheitHalb = false, homeoffice = false, hatBuchungen = false,
                offeneBuchung = false, saldo = null, arbeitstag = it.dayOfWeek < DayOfWeek.SATURDAY,
            )
        }.toList()
        return KalenderUiState(laden = false, monat = monat, wochen = tage.chunked(7))
    }

    @Test
    fun `Kalender zeigt nur Noetiges - Heute-Knopf, Nullsaldo bei Abwesenheit, Legende`() {
        val basis = kalenderState(YearMonth.of(2026, 11))
        val urlaub = LocalDate.of(2026, 11, 16)
        val gearbeitet = LocalDate.of(2026, 11, 5)
        val state = basis.copy(
            wochen = basis.wochen.map { w ->
                w.map {
                    when (it.datum) {
                        urlaub -> it.copy(abwesenheit = AbwesenheitsTyp.URLAUB, saldo = Duration.ZERO)
                        gearbeitet -> it.copy(saldo = Duration.ZERO)
                        else -> it
                    }
                }
            },
        )
        var aktuell by mutableStateOf(true)
        compose.setContent {
            ZeitkontoTheme {
                KalenderScreen(state.copy(aktuellerMonat = aktuell), onTag = {}, onVor = {}, onNaechster = {}, onHeute = {})
            }
        }
        compose.onNodeWithTag("zu_heute").assertDoesNotExist()
        // Urlaubstag ohne „0:00“, normaler Arbeitstag mit; beides für die Bedienhilfe lesbar
        compose.onNodeWithTag("tag_$urlaub").assertContentDescriptionEquals("Montag, 16. November 2026, Urlaub")
        compose.onNodeWithTag("tag_$gearbeitet").assertContentDescriptionEquals("Donnerstag, 5. November 2026, Saldo 0:00")
        // Farblegende nur mit vorkommenden Arten, Kürzel im Farbfeld
        compose.onNode(hasText("Urlaub") and hasAnyAncestor(hasTestTag("legende")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("U") and hasAnyAncestor(hasTestTag("legende")), useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasText("Krank") and hasAnyAncestor(hasTestTag("legende")), useUnmergedTree = true).assertCountEquals(0)
        aktuell = false
        compose.onNodeWithTag("zu_heute").assertIsDisplayed()
    }

    @Test
    fun `Kalender - zwei halbe Abwesenheiten passen als ein Kuerzel mit Plus in die Zelle`() {
        val basis = kalenderState(YearMonth.of(2026, 11))
        val tag = LocalDate.of(2026, 11, 17)
        val state = basis.copy(
            wochen = basis.wochen.map { w ->
                w.map {
                    if (it.datum == tag) {
                        it.copy(abwesenheit = AbwesenheitsTyp.KIND_KRANK, abwesenheitHalb = true, zweiteAbwesenheit = AbwesenheitsTyp.SCHULUNG)
                    } else it
                }
            },
        )
        compose.setContent { ZeitkontoTheme { KalenderScreen(state, onTag = {}, onVor = {}, onNaechster = {}, onHeute = {}) } }
        // In der Zelle nur das erste Kürzel plus „+“, vollständig in der Beschreibung und der Legende
        compose.onNode(hasText("KK½+") and hasAnyAncestor(hasTestTag("tag_$tag")), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("tag_$tag").assertContentDescriptionEquals("Dienstag, 17. November 2026, Kind krank (½), Schulung (½)")
        compose.onNode(hasText("Kind krank") and hasAnyAncestor(hasTestTag("legende")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("Schulung") and hasAnyAncestor(hasTestTag("legende")), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `Kalender wechselt den Monat per Wischen, Tippen bleibt moeglich`() {
        var monat by mutableStateOf(YearMonth.of(2026, 11))
        var getippt: LocalDate? = null
        compose.setContent {
            ZeitkontoTheme {
                KalenderScreen(
                    kalenderState(monat), onTag = { getippt = it },
                    onVor = { monat = monat.minusMonths(1) },
                    onNaechster = { monat = monat.plusMonths(1) },
                    onHeute = {},
                )
            }
        }
        compose.onNodeWithTag("monat").assertTextEquals("November 2026")
        compose.onNodeWithTag("monatsraster").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("monat").assertTextEquals("Dezember 2026")
        compose.onNodeWithTag("monatsraster").performTouchInput { swipeRight() }
        compose.onNodeWithTag("monatsraster").performTouchInput { swipeRight() }
        compose.onNodeWithTag("monat").assertTextEquals("Oktober 2026")
        // Kurzes Zucken wechselt nicht
        compose.onNodeWithTag("monatsraster").performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - 20.dp.toPx())
        }
        compose.onNodeWithTag("monat").assertTextEquals("Oktober 2026")
        // Erstes Tippen markiert nur und zeigt die Detailzeile, das zweite öffnet den Tag
        compose.onNodeWithTag("tag_2026-10-15").performClick()
        assertEquals(null, getippt)
        compose.onNodeWithTag("tag_2026-10-15").assertIsSelected()
        compose.onNode(hasText("15.10.", substring = true) and hasAnyAncestor(hasTestTag("tag_detail")), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("tag_2026-10-15").performClick()
        assertEquals(LocalDate.of(2026, 10, 15), getippt)
    }

    @Test
    fun `Kalender - heute ist markiert, die Detailzeile zeigt Zeiten und Bilanz und oeffnet den Tag`() {
        val basis = kalenderState(YearMonth.of(2026, 11))
        val heute = LocalDate.of(2026, 11, 24)
        val state = basis.copy(
            wochen = basis.wochen.map { w ->
                w.map {
                    if (it.datum == heute) {
                        it.copy(
                            heute = true, homeoffice = true, hatBuchungen = true,
                            kommen = LocalTime.of(7, 50), gehen = LocalTime.of(16, 40), pause = Duration.ofMinutes(30),
                            ist = Duration.ofMinutes(500), soll = Duration.ofHours(8), saldo = Duration.ofMinutes(20),
                        )
                    } else it
                }
            },
        )
        var geoeffnet: LocalDate? = null
        compose.setContent { ZeitkontoTheme { KalenderScreen(state, onTag = { geoeffnet = it }, onVor = {}, onNaechster = {}, onHeute = {}) } }
        compose.onNodeWithTag("tag_$heute").assertIsSelected()
        fun imDetail(text: String, substring: Boolean = false) =
            compose.onNode(hasText(text, substring = substring) and hasAnyAncestor(hasTestTag("tag_detail")), useUnmergedTree = true).assertExists()
        imDetail("24.11. · Homeoffice", substring = true)
        imDetail("07:50 – 16:40 · Pause 0:30")
        imDetail("Ist 8:20 von 8:00")
        imDetail("+0:20")
        compose.onNodeWithTag("tag_oeffnen").performScrollTo().performClick()
        assertEquals(heute, geoeffnet)
    }

    @Test
    fun `Urlaub wechselt das Jahr per Wischen, Vorjahr nur wenn moeglich`() {
        var jahr by mutableStateOf(2026)
        val konto = UrlaubsKonto(
            jahr = 2026, anspruch = 30.0, uebertrag = 0.0, verfallsdatum = LocalDate.of(2026, 3, 31),
            verfallen = 0.0, genommen = 0.0, geplant = 0.0, verfallDroht = false,
        )
        compose.setContent {
            ZeitkontoTheme {
                UrlaubScreen(
                    // Stichtag-Jahr 2026: davor gibt es kein Vorjahr
                    UrlaubUiState(laden = false, jahr = jahr, konto = konto, vorjahrMoeglich = jahr > 2026),
                    UrlaubAktionen(vorjahr = { jahr-- }, folgejahr = { jahr++ }),
                )
            }
        }
        compose.onNodeWithTag("jahr").assertTextEquals("2026")
        compose.onNodeWithTag("urlaubsliste").performTouchInput { swipeRight() }
        compose.onNodeWithTag("jahr").assertTextEquals("2026")
        compose.onNodeWithTag("urlaubsliste").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("jahr").assertTextEquals("2027")
        compose.onNodeWithTag("urlaubsliste").performTouchInput { swipeRight() }
        compose.onNodeWithTag("jahr").assertTextEquals("2026")
    }

    @Test
    fun `Zeitkonto zeigt Saldo und Gleittage`() {
        var geplant = false
        compose.setContent {
            ZeitkontoTheme {
                ZeitkontoScreen(
                    state = ZeitkontoUiState(laden = false, saldo = Duration.ofMinutes(750), gleittage = 1.5625),
                    onGleittagPlanen = { geplant = true },
                    onFormularAendern = {},
                    onFormularSpeichern = {},
                    onFormularSchliessen = {},
                )
            }
        }
        compose.onNodeWithTag("saldo").assertTextEquals("+12:30")
        compose.onNodeWithText("≈ 1,56 Gleittage").assertIsDisplayed()
        compose.onNodeWithTag("gleittag").performClick()
        assertTrue(geplant)
    }

    @Test
    fun `Zeitkonto zeigt Skala, Planung und das Wochendiagramm`() {
        fun woche(kw: Int, saldo: Long, aktuell: Boolean = false): de.dsadm.zeitkonto.ui.zeitkonto.WocheZeile {
            val montag = LocalDate.of(2026, 1, 5).plusWeeks((kw - 2).toLong())
            return de.dsadm.zeitkonto.ui.zeitkonto.WocheZeile(
                2026, kw, montag, montag.plusDays(4), Duration.ofHours(40), Duration.ofHours(40).plusMinutes(saldo),
                Duration.ofMinutes(saldo), emptyList(), aktuell = aktuell,
            )
        }
        compose.setContent {
            ZeitkontoTheme {
                ZeitkontoScreen(
                    state = ZeitkontoUiState(
                        laden = false, saldo = Duration.ofMinutes(1105), saldoVortag = Duration.ofMinutes(1105),
                        gleittage = 2.3, geplanteGleittage = 1.0, saldoNachPlanung = Duration.ofMinutes(625),
                        obergrenze = Duration.ofHours(40),
                        wochen = listOf(woche(48, 95, aktuell = true), woche(47, -40), woche(46, 130)),
                    ),
                    onGleittagPlanen = {}, onFormularAendern = {}, onFormularSpeichern = {}, onFormularSchliessen = {},
                )
            }
        }
        compose.onNodeWithTag("saldo_skala").assertExists()
        compose.onNodeWithText("Obergrenze 40:00").assertExists()
        compose.onNodeWithText("Bleibt: +10:25").assertExists()
        compose.onNodeWithText("1 Tag verplant").assertExists()
        compose.onNodeWithTag("zeitkonto_liste").performScrollToNode(hasTestTag("wochen_diagramm"))
        compose.onNodeWithText("letzte 3").assertExists()
        compose.onNodeWithTag("zeitkonto_liste").performScrollToNode(hasText("Ist 39:20 von 40:00"))
        compose.onNodeWithText("Ist 39:20 von 40:00").assertExists()
    }

    @Test
    fun `Zeitkonto ueber der Obergrenze nennt den Ueberhang und bietet Gleittag planen an`() {
        var geplant = false
        compose.setContent {
            ZeitkontoTheme {
                ZeitkontoScreen(
                    state = ZeitkontoUiState(
                        laden = false, saldo = Duration.ofMinutes(44 * 60 + 30), saldoVortag = Duration.ofMinutes(44 * 60 + 30),
                        obergrenze = Duration.ofHours(40), obergrenzeUeberschritten = true,
                    ),
                    onGleittagPlanen = { geplant = true },
                    onFormularAendern = {}, onFormularSpeichern = {}, onFormularSchliessen = {},
                )
            }
        }
        compose.onNodeWithTag("zeitkonto_liste").performScrollToNode(hasTestTag("obergrenze_hinweis"))
        compose.onNodeWithText("4:30 über der Obergrenze von 40:00.").assertIsDisplayed()
        compose.onNode(hasText("Gleittag planen") and hasAnyAncestor(hasTestTag("obergrenze_hinweis"))).performClick()
        assertTrue(geplant)
    }

    @Test
    fun `Zeitkonto ueber der Obergrenze mit ausreichend geplanten Gleittagen beruhigt statt aufzufordern`() {
        compose.setContent {
            ZeitkontoTheme {
                ZeitkontoScreen(
                    state = ZeitkontoUiState(
                        laden = false, saldo = Duration.ofMinutes(44 * 60 + 30), saldoVortag = Duration.ofMinutes(44 * 60 + 30),
                        obergrenze = Duration.ofHours(40), obergrenzeUeberschritten = true,
                        geplanteGleittage = 1.0, saldoNachPlanung = Duration.ofMinutes(36 * 60 + 30),
                    ),
                    onGleittagPlanen = {}, onFormularAendern = {}, onFormularSpeichern = {}, onFormularSchliessen = {},
                )
            }
        }
        compose.onNodeWithTag("zeitkonto_liste").performScrollToNode(hasTestTag("obergrenze_hinweis"))
        compose.onNodeWithText("4:30 über der Obergrenze von 40:00. Mit den geplanten Gleittagen bist du wieder darunter.").assertIsDisplayed()
        compose.onNode(hasText("Gleittag planen") and hasAnyAncestor(hasTestTag("obergrenze_hinweis"))).assertDoesNotExist()
    }

    @Test
    fun `Zeitkonto wertet das heutige Minus erst nach dem Ausstempeln und klappt die laufende Woche auf`() {
        val tag = de.dsadm.zeitkonto.ui.zeitkonto.TagZeile(
            LocalDate.of(2026, 11, 25), Duration.ofHours(8), Duration.ofHours(4), Duration.ofHours(-4), null, null, false,
        )
        val woche = de.dsadm.zeitkonto.ui.zeitkonto.WocheZeile(
            2026, 48, tag.datum, tag.datum, tag.soll, tag.ist, tag.saldo, listOf(tag), aktuell = true,
        )
        compose.setContent {
            ZeitkontoTheme {
                ZeitkontoScreen(
                    state = ZeitkontoUiState(
                        laden = false, saldo = Duration.ofHours(6), saldoVortag = Duration.ofHours(10),
                        tagOffen = true, wochen = listOf(woche),
                    ),
                    onGleittagPlanen = {}, onFormularAendern = {}, onFormularSpeichern = {}, onFormularSchliessen = {},
                )
            }
        }
        compose.onNodeWithText("−4:00 heute bisher").assertIsDisplayed()
        compose.onNodeWithText("Diese Woche").assertIsDisplayed()
        compose.onNodeWithText("4:00 von 8:00").assertExists()
    }

    @Test
    fun `Urlaub zeigt Rest, Verfallshinweis und Bloecke`() {
        val konto = UrlaubsKonto(
            jahr = 2027, anspruch = 30.0, uebertrag = 5.0, verfallsdatum = LocalDate.of(2027, 3, 31),
            verfallen = 2.0, genommen = 3.0, geplant = 5.0, verfallDroht = true,
        )
        val block = AbwesenheitsBlock(
            "b", true, AbwesenheitsTyp.URLAUB, Umfang.GANZ,
            LocalDate.of(2027, 7, 5), LocalDate.of(2027, 7, 9), 5, 5.0, null, true,
        )
        compose.setContent {
            ZeitkontoTheme {
                UrlaubScreen(
                    UrlaubUiState(
                        laden = false, jahr = 2027, konto = konto, bloecke = listOf(block),
                        uebersicht = listOf(
                            UebersichtZeile(AbwesenheitsTyp.URLAUB, 3.0, 5.0),
                            UebersichtZeile(AbwesenheitsTyp.GLEITTAG, 2.5, 1.0),
                        ),
                    ),
                    UrlaubAktionen(),
                )
            }
        }
        compose.onNodeWithTag("rest").assertTextEquals("25")
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(hasTestTag("uebersicht"))
        compose.onNodeWithText("ÜBERSICHT 2027").assertIsDisplayed()
        compose.onNode(hasAnyAncestor(hasTestTag("uebersicht_GLEITTAG")) and hasText("2,5")).assertIsDisplayed()
        val verfall = "2 Tage Übertrag verfallen am 31.03.2027, wenn sie nicht vorher genommen werden."
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(hasText(verfall))
        compose.onNodeWithText(verfall).assertIsDisplayed()
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(hasText("05.07. – 09.07.2027"))
        compose.onNodeWithText("05.07. – 09.07.2027").assertIsDisplayed()
        compose.onNode(hasText("Urlaub") and hasAnyAncestor(hasTestTag("block_b")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("5 Tage · geplant", substring = true) and hasAnyAncestor(hasTestTag("block_b")), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `Urlaubskonto zeigt Kennzahlen und laesst die Jahreswerte aendern`() {
        val konto = UrlaubsKonto(
            jahr = 2026, anspruch = 30.0, uebertrag = 4.0, verfallsdatum = LocalDate.of(2026, 3, 31),
            verfallen = 0.0, genommen = 24.5, geplant = 3.0, verfallDroht = false,
        )
        var anspruch: String? = null
        compose.setContent {
            ZeitkontoTheme {
                UrlaubScreen(
                    UrlaubUiState(laden = false, jahr = 2026, konto = konto),
                    UrlaubAktionen(setzeAnspruch = { anspruch = it; it.isNotBlank() }),
                )
            }
        }
        compose.onNodeWithTag("rest").assertTextEquals("6,5")
        compose.onNodeWithText("Tage frei von 34").assertIsDisplayed()
        compose.onNodeWithTag("urlaub_punkte").assertExists()
        compose.onNodeWithTag("urlaubsliste").performScrollToNode(hasTestTag("jahr_anspruch"))
        compose.onNodeWithText("30 Tage · automatisch").assertIsDisplayed()
        compose.onNodeWithTag("jahr_anspruch").performClick()
        compose.onNodeWithTag("texteingabe").performTextReplacement("28")
        compose.onNodeWithTag("text_ok").performClick()
        compose.runOnIdle { assertTrue(anspruch == "28") }
        compose.onNodeWithTag("texteingabe").assertDoesNotExist()
    }

    @Test
    fun `Urlaub zeigt einen negativen Uebertrag mit Minus`() {
        val konto = UrlaubsKonto(
            jahr = 2027, anspruch = 30.0, uebertrag = -2.0, verfallsdatum = LocalDate.of(2027, 3, 31),
            verfallen = 0.0, genommen = 3.0, geplant = 0.0, verfallDroht = false,
        )
        compose.setContent {
            ZeitkontoTheme { UrlaubScreen(UrlaubUiState(laden = false, jahr = 2027, konto = konto), UrlaubAktionen()) }
        }
        compose.onNodeWithTag("rest").assertTextEquals("25")
        compose.onNodeWithText("−2 Tage", substring = true, useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("+-2").assertCountEquals(0)
    }
}
