package com.tunnelwand.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tunnelwand.core.common.StartDestination
import com.tunnelwand.core.model.ConnectionState
import com.tunnelwand.feature.audio.navigation.audioGraph
import com.tunnelwand.feature.auditlog.navigation.auditLogGraph
import com.tunnelwand.feature.auth.navigation.authGraph
import com.tunnelwand.feature.chat.navigation.chatGraph
import com.tunnelwand.feature.clips.navigation.clipsGraph
import com.tunnelwand.feature.connection.ConnectionViewModel
import com.tunnelwand.feature.connection.navigation.connectionGraph
import com.tunnelwand.feature.downloads.navigation.downloadsGraph
import com.tunnelwand.feature.files.navigation.filesGraph
import com.tunnelwand.feature.home.navigation.homeGraph
import com.tunnelwand.feature.notifications.navigation.notificationsGraph
import com.tunnelwand.feature.onboarding.navigation.onboardingGraph
import com.tunnelwand.feature.onboarding.presentation.QRScannerScreen
import com.tunnelwand.feature.player.navigation.playerGraph
import com.tunnelwand.feature.settings.navigation.settingsGraph
import com.tunnelwand.feature.watchtogether.WatchSessionBar
import com.tunnelwand.feature.watchtogether.navigation.watchTogetherGraph
import kotlinx.coroutines.launch

@Composable
fun TunnelWandNavHost() {
    val startupViewModel: StartupViewModel = hiltViewModel()
    val startupState by startupViewModel.uiState.collectAsStateWithLifecycle()
    var resolvedStartDestination by remember { mutableStateOf<Any?>(null) }

    LaunchedEffect(startupState.isLoading, startupState.destination) {
        if (!startupState.isLoading && resolvedStartDestination == null) {
            resolvedStartDestination = when (startupState.destination) {
                StartDestination.Home -> HomeRoute
                StartDestination.ConnectHub -> ConnectionGraph
                StartDestination.Onboarding, null -> OnboardingGraph
            }
        }
    }

    val startDestination = resolvedStartDestination
    if (startDestination == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    // Surfaced wherever the user has already landed — the background
    // reachability check that produces this never blocks or redirects
    // navigation (see StartupViewModel.verifyActiveServerInBackground).
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(navController) {
        startupViewModel.desktopUnreachable.collect {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Desktop unreachable")
            }
        }
    }

    LaunchedEffect(navController) {
        startupViewModel.sessionExpired.collect {
            navController.navigate(ConnectionGraph) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = true
                }
                launchSingleTop = true
            }
        }
    }

    // Determine which top-level destinations show the bottom bar
    val showBottomBar = TopLevelDestination.visible.any { dest ->
        currentDestination?.hierarchy?.any { it.hasRoute(dest.route::class) } == true
    }

    // The room bar is redundant on the room's own screen, and the player is
    // full-bleed — anywhere else, being in a room is worth surfacing.
    val showSessionBar = currentDestination?.hierarchy?.none {
        it.hasRoute(WatchTogetherActiveRoute::class) || it.hasRoute(PlayerRoute::class)
    } != false

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                if (showSessionBar) {
                    WatchSessionBar(
                        onOpenSession = { sessionId ->
                            navController.navigate(WatchTogetherActiveRoute(sessionId)) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
                if (showBottomBar) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        TopLevelDestination.visible.forEach { destination ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.hasRoute(destination.route::class)
                            } == true

                            NavigationBarItem(
                                // Stable e2e selector (e.g. "nav_home"/"nav_saved") so UI
                                // tests don't depend on screen coordinates or ambiguous labels.
                                modifier = Modifier.testTag("nav_${destination.label.lowercase()}"),
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigateToTopLevelDestination(destination)
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) destination.selectedIcon else destination.icon,
                                        contentDescription = destination.label,
                                    )
                                },
                                label = { Text(destination.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding),
        ) {
            // Feature navigation graphs
            onboardingGraph(navController)
            authGraph(navController)
            connectionGraph(navController)
            homeGraph(navController)
            filesGraph(navController)
            playerGraph(navController)
            audioGraph(navController)
            settingsGraph(navController)
            downloadsGraph(navController)
            watchTogetherGraph(navController)
            chatGraph(navController)
            clipsGraph(navController)
            notificationsGraph(navController)
            auditLogGraph(navController)

            composable<ConnectionQrScannerRoute> { backStackEntry ->
                val connectionEntry = remember(backStackEntry) {
                    navController.getBackStackEntry(ConnectionGraph)
                }
                val viewModel: ConnectionViewModel = hiltViewModel(connectionEntry)
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val connectionState = uiState.connectionState

                LaunchedEffect(connectionState) {
                    when (connectionState) {
                        is ConnectionState.Connected -> {
                            // Land on Home, matching the startup gate (StartupDestination.Home)
                            // and onboarding's post-pairing hand-off, so there is exactly one
                            // post-connection landing screen anywhere in the app.
                            navController.navigate(HomeRoute) {
                                popUpTo(ConnectionGraph) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                        is ConnectionState.Error -> {
                            navController.navigate(ConnectionErrorRoute) {
                                popUpTo(ConnectionQrScannerRoute) { inclusive = true }
                            }
                        }
                        else -> Unit
                    }
                }

                QRScannerScreen(
                    onBack = { navController.popBackStack() },
                    onManualEntry = { navController.popBackStack() },
                    onQrScanned = viewModel::connectFromQr,
                    isConnecting = connectionState is ConnectionState.Connecting,
                )
            }
        }
    }
}

private fun NavHostController.navigateToTopLevelDestination(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo<HomeRoute> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
