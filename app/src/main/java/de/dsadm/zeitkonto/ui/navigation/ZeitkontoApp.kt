package de.dsadm.zeitkonto.ui.navigation

import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.dsadm.zeitkonto.ui.common.fehlerAnsage
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.AppZustand
import de.dsadm.zeitkonto.ui.VergessenDialog
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.common.UhrzeitDialog
import de.dsadm.zeitkonto.ui.einrichtung.EinrichtungRoute
import de.dsadm.zeitkonto.ui.anleitung.AnleitungScreen
import de.dsadm.zeitkonto.ui.einstellungen.EinstellungenRoute
import de.dsadm.zeitkonto.ui.export.ExportRoute
import de.dsadm.zeitkonto.ui.sicherung.SicherungRoute
import de.dsadm.zeitkonto.ui.heute.HeuteRoute
import de.dsadm.zeitkonto.ui.kalender.KalenderRoute
import de.dsadm.zeitkonto.ui.tag.TagRoute
import de.dsadm.zeitkonto.ui.tag.TagViewModel
import de.dsadm.zeitkonto.ui.urlaub.UrlaubRoute
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoRoute
import java.time.LocalDate
import java.time.LocalTime

enum class Tab(val route: String, @param:StringRes val titel: Int, val icon: ImageVector) {
    HEUTE("heute", R.string.nav_heute, Icons.Outlined.Today),
    ZEITKONTO("zeitkonto", R.string.nav_zeitkonto, Icons.Outlined.AccountBalance),
    URLAUB("urlaub", R.string.nav_urlaub, Icons.Outlined.BeachAccess),
    KALENDER("kalender", R.string.nav_kalender, Icons.Outlined.CalendarMonth),
}

private const val ROUTE_EINSTELLUNGEN = "einstellungen"
private const val ROUTE_SICHERUNG = "sicherung"
private const val ROUTE_EXPORT = "export"
private const val ROUTE_ANLEITUNG = "anleitung"
private const val ROUTE_TAG = "tag/{${TagViewModel.ARG_DATUM}}"

private fun NavHostController.zumTab(tab: Tab) = navigate(tab.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private fun NavHostController.zumTag(datum: LocalDate) = navigate("tag/$datum") { launchSingleTop = true }

/**
 * Eine Ebene zurück – geschützt gegen Doppeltipps: Nur die Seite, die gerade ganz angezeigt wird
 * (RESUMED), geht zurück, und nie über die Startseite hinaus. Ein zweiter Tipp während des
 * Übergangs bleibt so wirkungslos, statt auch die Startseite zu entfernen (leere Seite).
 */
fun NavHostController.sicherZurueck(): Boolean {
    val aktuell = currentBackStackEntry ?: return false
    if (previousBackStackEntry == null || !aktuell.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return false
    return popBackStack()
}

@Composable
fun ZeitkontoApp(
    zustand: AppZustand,
    vergessen: VergessenDialog?,
    onVergessenBeenden: (LocalTime) -> Unit,
    onVergessenSpaeter: () -> Unit,
    // Nach Abschluss wechselt der Zustand automatisch auf BEREIT; austauschbar für Tests ohne Hilt
    einrichtung: @Composable () -> Unit = { EinrichtungRoute(onFertig = {}) },
) {
    // Wurzelfläche: Sie setzt die Textfarbe des Designs – Einrichtung und Lesefehler haben kein eigenes
    // Scaffold und wären im dunklen Design sonst schwarz auf fast schwarz.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AppInhalt(zustand, vergessen, onVergessenBeenden, onVergessenSpaeter, einrichtung)
    }
}

@Composable
private fun AppInhalt(
    zustand: AppZustand,
    vergessen: VergessenDialog?,
    onVergessenBeenden: (LocalTime) -> Unit,
    onVergessenSpaeter: () -> Unit,
    einrichtung: @Composable () -> Unit,
) {
    when (zustand) {
        AppZustand.LADEN -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        AppZustand.EINRICHTUNG -> einrichtung()
        AppZustand.LESEFEHLER -> Lesefehler()
        AppZustand.BEREIT -> {
            HauptNavigation()
            vergessen?.let { VergessenAbfrage(it, onVergessenBeenden, onVergessenSpaeter) }
        }
    }
}

/** Die Datenbank ließ sich nicht lesen: erklären statt abstürzen. */
@Composable
private fun Lesefehler() {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(
            stringResource(R.string.lesefehler_titel),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.lesefehler_text), style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HauptNavigation() {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val eintrag by nav.currentBackStackEntryAsState()
    val ziel = eintrag?.destination
    val aktuellerTab = Tab.entries.firstOrNull { tab -> ziel?.hierarchy?.any { it.route == tab.route } == true }
    var menueOffen by remember { mutableStateOf(false) }
    val titel = when {
        aktuellerTab != null -> stringResource(aktuellerTab.titel)
        ziel?.route == ROUTE_TAG -> eintrag?.arguments?.getString(TagViewModel.ARG_DATUM)
            ?.let { Formatierung.datum(LocalDate.parse(it)) }.orEmpty()
        ziel?.route == ROUTE_SICHERUNG -> stringResource(R.string.einst_sicherung)
        ziel?.route == ROUTE_EXPORT -> stringResource(R.string.einst_export)
        ziel?.route == ROUTE_ANLEITUNG -> stringResource(R.string.menue_anleitung)
        else -> stringResource(R.string.menue_einstellungen)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titel) },
                navigationIcon = {
                    if (aktuellerTab == null && ziel != null) {
                        IconButton(onClick = { nav.sicherZurueck() }, modifier = Modifier.testTag("zurueck")) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.zurueck))
                        }
                    }
                },
                actions = {
                    if (aktuellerTab != null) {
                        IconButton(onClick = { menueOffen = true }, modifier = Modifier.testTag("menue")) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.menue_mehr))
                        }
                        DropdownMenu(expanded = menueOffen, onDismissRequest = { menueOffen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menue_einstellungen)) },
                                onClick = {
                                    menueOffen = false
                                    nav.navigate(ROUTE_EINSTELLUNGEN) { launchSingleTop = true }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menue_anleitung)) },
                                modifier = Modifier.testTag("menue_anleitung"),
                                onClick = {
                                    menueOffen = false
                                    nav.navigate(ROUTE_ANLEITUNG) { launchSingleTop = true }
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (aktuellerTab != null) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == aktuellerTab,
                            onClick = { nav.zumTab(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.titel)) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innen ->
        NavHost(
            nav,
            startDestination = Tab.HEUTE.route,
            modifier = Modifier.padding(innen),
            enterTransition = { Uebergaenge.hinein(istTabWechsel()) },
            exitTransition = { Uebergaenge.hinaus(istTabWechsel()) },
            popEnterTransition = { Uebergaenge.zurueckHinein(istTabWechsel()) },
            popExitTransition = { Uebergaenge.zurueckHinaus(istTabWechsel()) },
            // Zurück-Wischgeste: sonst eigener Standard (Seite schrumpft auf 70 %, Feder-Überblendung)
            predictivePopEnterTransition = { rand -> Uebergaenge.zurueckHinein(istTabWechsel(), vonRechts = rand == BackEventCompat.EDGE_RIGHT) },
            predictivePopExitTransition = { rand -> Uebergaenge.zurueckHinaus(istTabWechsel(), vonRechts = rand == BackEventCompat.EDGE_RIGHT) },
        ) {
            seite(Tab.HEUTE.route) { HeuteRoute(snackbar, onKorrigieren = nav::zumTag, onSaldo = { nav.zumTab(Tab.ZEITKONTO) }) }
            seite(Tab.ZEITKONTO.route) { ZeitkontoRoute(onTag = nav::zumTag) }
            seite(Tab.URLAUB.route) { UrlaubRoute() }
            seite(Tab.KALENDER.route) { KalenderRoute(onTag = nav::zumTag) }
            seite(ROUTE_TAG) { TagRoute() }
            seite(ROUTE_EINSTELLUNGEN) {
                EinstellungenRoute(
                    onSicherung = { nav.navigate(ROUTE_SICHERUNG) { launchSingleTop = true } },
                    onExport = { nav.navigate(ROUTE_EXPORT) { launchSingleTop = true } },
                    onAnleitung = { nav.navigate(ROUTE_ANLEITUNG) { launchSingleTop = true } },
                )
            }
            seite(ROUTE_SICHERUNG) { SicherungRoute() }
            seite(ROUTE_EXPORT) { ExportRoute() }
            seite(ROUTE_ANLEITUNG) { AnleitungScreen() }
        }
    }
}

/**
 * Ziel mit deckendem Hintergrund: Ohne ihn scheinen sich überlagernde Seiten während eines
 * Übergangs (und der Zurück-Wischgeste) durcheinander hindurch.
 */
private fun NavGraphBuilder.seite(route: String, inhalt: @Composable () -> Unit) = composable(route) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { inhalt() }
}

/*
 * Kurze Übergänge nach Material Motion statt des 700-ms-Standardüberblendens von Navigation
 * Compose: Tabs „fade through“ (~150 ms), Detailseiten mit kleiner horizontaler Bewegung (~220 ms).
 * Zurück von einer Detailseite: keine Überblendung – die vorige Seite liegt sofort fertig darunter,
 * die Detailseite schiebt sich (bei der Wischgeste dem Finger folgend) zur Seite weg.
 */
private val TAB_ROUTEN = Tab.entries.map { it.route }.toSet()

private fun AnimatedContentTransitionScope<NavBackStackEntry>.istTabWechsel() =
    initialState.destination.route in TAB_ROUTEN && targetState.destination.route in TAB_ROUTEN

private object Uebergaenge {
    private const val TAB_MS = 150
    private const val DETAIL_MS = 220
    private val kurven = FastOutSlowInEasing
    private fun versatz(breite: Int) = breite / 12

    fun hinein(tab: Boolean): EnterTransition =
        if (tab) fadeIn(tween(TAB_MS, delayMillis = 40))
        else fadeIn(tween(DETAIL_MS, easing = kurven)) + slideInHorizontally(tween(DETAIL_MS, easing = kurven), ::versatz)

    fun hinaus(tab: Boolean): ExitTransition = fadeOut(tween(if (tab) 60 else 90))

    // Leichte Parallaxe statt Einblenden: die vorige Seite ist ab dem ersten Frame vollständig sichtbar
    // vonRechts: Wischgeste vom rechten Rand – dann geht die Seite nach links weg
    fun zurueckHinein(tab: Boolean, vonRechts: Boolean = false): EnterTransition =
        if (tab) hinein(true)
        else slideInHorizontally(tween(DETAIL_MS, easing = kurven)) { if (vonRechts) it / 10 else -it / 10 }

    fun zurueckHinaus(tab: Boolean, vonRechts: Boolean = false): ExitTransition =
        if (tab) hinaus(true)
        else slideOutHorizontally(tween(DETAIL_MS, easing = kurven)) { if (vonRechts) -it else it }
}

/** „Ausstempeln vergessen?“ mit Vorschlag für das Ende; [abbrechen] ersetzt „Später“ (z. B. vor dem Kommen). */
@Composable
fun VergessenAbfrage(d: VergessenDialog, onBeenden: (LocalTime) -> Unit, onSpaeter: () -> Unit, abbrechen: String? = null) {
    var uhrzeitWahl by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onSpaeter,
        title = { Text(stringResource(R.string.vergessen_titel)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.vergessen_text, Formatierung.datumLang(d.datum), Formatierung.uhrzeit(d.beginn)))
                Text(stringResource(R.string.vergessen_vorschlag, Formatierung.uhrzeit(d.vorschlag)), style = MaterialTheme.typography.bodySmall)
                if (d.fehler) Text(stringResource(R.string.fehler_ende_zukunft), color = MaterialTheme.colorScheme.error, modifier = Modifier.fehlerAnsage())
                TextButton(onClick = { uhrzeitWahl = true }, modifier = Modifier.testTag("vergessen_andere")) {
                    Text(stringResource(R.string.vergessen_andere_uhrzeit))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onBeenden(d.vorschlag) }, modifier = Modifier.testTag("vergessen_uebernehmen")) {
                Text(stringResource(R.string.vergessen_uebernehmen, Formatierung.uhrzeit(d.vorschlag)))
            }
        },
        dismissButton = { TextButton(onClick = onSpaeter) { Text(abbrechen ?: stringResource(R.string.vergessen_spaeter)) } },
    )
    if (uhrzeitWahl) {
        UhrzeitDialog(stringResource(R.string.tag_ende_titel), d.vorschlag, { t ->
            uhrzeitWahl = false
            onBeenden(t)
        }, { uhrzeitWahl = false })
    }
}
