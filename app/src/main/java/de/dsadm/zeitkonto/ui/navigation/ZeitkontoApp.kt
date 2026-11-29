package de.dsadm.zeitkonto.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.ui.heute.HeuteRoute
import de.dsadm.zeitkonto.ui.platzhalter.PlatzhalterScreen
import de.dsadm.zeitkonto.ui.urlaub.UrlaubRoute
import de.dsadm.zeitkonto.ui.zeitkonto.ZeitkontoRoute

enum class Tab(val route: String, @param:StringRes val titel: Int, val icon: ImageVector) {
    HEUTE("heute", R.string.nav_heute, Icons.Outlined.Today),
    ZEITKONTO("zeitkonto", R.string.nav_zeitkonto, Icons.Outlined.AccountBalance),
    URLAUB("urlaub", R.string.nav_urlaub, Icons.Outlined.BeachAccess),
    KALENDER("kalender", R.string.nav_kalender, Icons.Outlined.CalendarMonth),
}

private const val ROUTE_EINSTELLUNGEN = "einstellungen"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZeitkontoApp(bereit: Boolean) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val eintrag by nav.currentBackStackEntryAsState()
    val ziel = eintrag?.destination
    val aktuellerTab = Tab.entries.firstOrNull { tab -> ziel?.hierarchy?.any { it.route == tab.route } == true }
    var menueOffen by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(aktuellerTab?.titel ?: R.string.menue_einstellungen))
                },
                navigationIcon = {
                    if (aktuellerTab == null && ziel != null) {
                        IconButton(onClick = { nav.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.zurueck))
                        }
                    }
                },
                actions = {
                    if (aktuellerTab != null) {
                        IconButton(onClick = { menueOffen = true }) {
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
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.titel)) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innen ->
        if (!bereit) {
            Box(Modifier.fillMaxSize().padding(innen), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        NavHost(nav, startDestination = Tab.HEUTE.route, modifier = Modifier.padding(innen)) {
            composable(Tab.HEUTE.route) { HeuteRoute(snackbar) }
            composable(Tab.ZEITKONTO.route) { ZeitkontoRoute() }
            composable(Tab.URLAUB.route) { UrlaubRoute() }
            composable(Tab.KALENDER.route) { PlatzhalterScreen(R.string.kalender_folgt) }
            composable(ROUTE_EINSTELLUNGEN) { PlatzhalterScreen(R.string.einstellungen_folgt) }
        }
    }
}
