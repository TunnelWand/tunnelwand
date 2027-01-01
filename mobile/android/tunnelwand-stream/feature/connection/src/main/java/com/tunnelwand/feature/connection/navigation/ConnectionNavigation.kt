package com.tunnelwand.feature.connection.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import com.tunnelwand.core.model.ConnectionState
import com.tunnelwand.core.model.Server
import com.tunnelwand.feature.connection.ConnectionViewModel
import com.tunnelwand.feature.connection.R
import com.tunnelwand.feature.connection.presentation.ConnectHubScreen
import com.tunnelwand.feature.connection.presentation.ConnectionErrorScreen
import com.tunnelwand.feature.connection.presentation.DeleteServerDialog
import com.tunnelwand.feature.connection.presentation.EditServerNameDialog
import com.tunnelwand.feature.connection.presentation.ServerActionToast
import com.tunnelwand.feature.connection.presentation.ServerManagementScreen
import com.tunnelwand.feature.connection.presentation.ServerOptionsSheet
import com.tunnelwand.navigation.ConnectHubRoute
import com.tunnelwand.navigation.ConnectionErrorRoute
import com.tunnelwand.navigation.ConnectionGraph
import com.tunnelwand.navigation.ConnectionQrScannerRoute
import com.tunnelwand.navigation.HomeRoute
import com.tunnelwand.navigation.ServerManagementRoute
import com.tunnelwand.navigation.SignInRoute

fun NavGraphBuilder.connectionGraph(navController: NavHostController) {
    navigation<ConnectionGraph>(startDestination = ConnectHubRoute) {
        composable<ConnectHubRoute> { backStackEntry ->
            // Graph-scoped (not route-scoped): ConnectHub, ServerManagement, and
            // ConnectionError all share one ConnectionViewModel instance for the
            // lifetime of ConnectionGraph. They are one user journey (attempt ->
            // error -> retry/switch/manage) and must observe the same
            // connectionState/connectionError StateFlow. Route-scoping ConnectHub
            // here previously created a second VM instance, which caused the error
            // screen to show a stale generic message and made Try Again / Connect
            // to Different Server loop back to the error screen indefinitely.
            val parentEntry = remember(backStackEntry) {
                navController.getBackStackEntry(ConnectionGraph)
            }
            val viewModel: ConnectionViewModel = hiltViewModel(parentEntry)
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            // Toast copy, resolved once per composition so the plain onClick
            // lambdas below (not themselves @Composable) can reference them.
            val toastDefaultServerUpdated = stringResource(R.string.toast_default_server_updated)
            val toastDisconnected = stringResource(R.string.toast_disconnected)
            val toastServerRenamed = stringResource(R.string.toast_server_renamed)
            val toastServerDeleted = stringResource(R.string.toast_server_deleted)

            // Toast state
            var toastMessage by remember { mutableStateOf<String?>(null) }
            var toastIsError by remember { mutableStateOf(false) }

            // Sheet / dialog state
            var selectedServer by remember { mutableStateOf<Server?>(null) }
            var showOptionsSheet by remember { mutableStateOf(false) }
            var showEditDialog by remember { mutableStateOf(false) }
            var showDeleteDialog by remember { mutableStateOf(false) }

            val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()

            // Handle connection errors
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
                        navController.navigate(ConnectionErrorRoute)
                    }
                    else -> Unit
                }
            }

            ConnectHubScreen(
                onNavigateToServerManagement = {
                    navController.navigate(ServerManagementRoute)
                },
                onNavigateToSignIn = {
                    navController.navigate(SignInRoute)
                },
                onNavigateToQrScanner = {
                    navController.navigate(ConnectionQrScannerRoute)
                },
                onServerClick = { server ->
                    selectedServer = server
                    showOptionsSheet = true
                },
                viewModel = viewModel,
            )

            // Server options bottom sheet
            if (showOptionsSheet && selectedServer != null) {
                ServerOptionsSheet(
                    server = selectedServer!!,
                    isConnected = selectedServer?.id == activeServer?.id,
                    onDismiss = { showOptionsSheet = false },
                    onEditName = {
                        viewModel.setEditingServer(selectedServer!!)
                        showEditDialog = true
                    },
                    onSetDefault = {
                        viewModel.setDefaultServer(selectedServer!!.id)
                        toastMessage = toastDefaultServerUpdated
                    },
                    onViewInfo = {
                        // Could navigate to a detail screen
                    },
                    onDisconnect = {
                        viewModel.disconnectServer()
                        toastMessage = toastDisconnected
                    },
                    onDelete = {
                        showDeleteDialog = true
                    },
                )
            }

            // Edit server name dialog
            if (showEditDialog && selectedServer != null) {
                EditServerNameDialog(
                    server = selectedServer!!,
                    onDismiss = { showEditDialog = false },
                    onSave = { newName ->
                        viewModel.editServerName(selectedServer!!.id, newName)
                        toastMessage = toastServerRenamed
                    },
                    viewModel = viewModel,
                )
            }

            // Delete server confirmation dialog
            if (showDeleteDialog && selectedServer != null) {
                DeleteServerDialog(
                    serverName = selectedServer!!.name,
                    onDismiss = { showDeleteDialog = false },
                    onConfirm = {
                        viewModel.deleteServer(selectedServer!!.id)
                        toastMessage = toastServerDeleted
                        selectedServer = null
                    },
                )
            }

            // Toast overlay
            ServerActionToast(
                message = toastMessage,
                isError = toastIsError,
                onDismiss = {
                    toastMessage = null
                    toastIsError = false
                },
            )
        }

        composable<ServerManagementRoute> { backStackEntry ->
            val parentEntry = remember(backStackEntry) {
                navController.getBackStackEntry(ConnectionGraph)
            }
            val viewModel: ConnectionViewModel = hiltViewModel(parentEntry)

            // Toast copy, resolved once per composition so the plain onClick
            // lambdas below (not themselves @Composable) can reference them.
            val toastDefaultServerUpdated = stringResource(R.string.toast_default_server_updated)
            val toastDisconnected = stringResource(R.string.toast_disconnected)
            val toastServerRenamed = stringResource(R.string.toast_server_renamed)
            val toastServerDeleted = stringResource(R.string.toast_server_deleted)

            var selectedServer by remember { mutableStateOf<Server?>(null) }
            var showOptionsSheet by remember { mutableStateOf(false) }
            var showEditDialog by remember { mutableStateOf(false) }
            var showDeleteDialog by remember { mutableStateOf(false) }
            var toastMessage by remember { mutableStateOf<String?>(null) }

            val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()

            ServerManagementScreen(
                onBack = { navController.popBackStack() },
                onServerOptions = { server ->
                    selectedServer = server
                    showOptionsSheet = true
                },
                onAddServer = {
                    // Opened from the hub, going back is enough. Opened from
                    // More, there is no hub underneath.
                    if (navController.previousBackStackEntry?.destination?.hasRoute<ConnectHubRoute>() == true) {
                        navController.popBackStack()
                    } else {
                        viewModel.startAddingServer()
                        navController.navigate(ConnectHubRoute)
                    }
                },
                viewModel = viewModel,
            )

            // Server options bottom sheet
            if (showOptionsSheet && selectedServer != null) {
                ServerOptionsSheet(
                    server = selectedServer!!,
                    isConnected = selectedServer?.id == activeServer?.id,
                    onDismiss = { showOptionsSheet = false },
                    onEditName = {
                        viewModel.setEditingServer(selectedServer!!)
                        showEditDialog = true
                    },
                    onSetDefault = {
                        viewModel.setDefaultServer(selectedServer!!.id)
                        toastMessage = toastDefaultServerUpdated
                    },
                    onViewInfo = {},
                    onDisconnect = {
                        viewModel.disconnectServer()
                        toastMessage = toastDisconnected
                    },
                    onDelete = { showDeleteDialog = true },
                )
            }

            if (showEditDialog && selectedServer != null) {
                EditServerNameDialog(
                    server = selectedServer!!,
                    onDismiss = { showEditDialog = false },
                    onSave = { newName ->
                        viewModel.editServerName(selectedServer!!.id, newName)
                        toastMessage = toastServerRenamed
                    },
                    viewModel = viewModel,
                )
            }

            if (showDeleteDialog && selectedServer != null) {
                DeleteServerDialog(
                    serverName = selectedServer!!.name,
                    onDismiss = { showDeleteDialog = false },
                    onConfirm = {
                        viewModel.deleteServer(selectedServer!!.id)
                        toastMessage = toastServerDeleted
                        selectedServer = null
                    },
                )
            }

            ServerActionToast(
                message = toastMessage,
                isError = false,
                onDismiss = { toastMessage = null },
            )
        }

        composable<ConnectionErrorRoute> { backStackEntry ->
            val parentEntry = remember(backStackEntry) {
                navController.getBackStackEntry(ConnectionGraph)
            }
            val viewModel: ConnectionViewModel = hiltViewModel(parentEntry)
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            // Clear the error before leaving: Connect Hub navigates here
            // whenever it sees an error, so popping with the error still set
            // would land right back on this screen.
            val leave = {
                viewModel.dismissError()
                navController.popBackStack()
                Unit
            }
            BackHandler(onBack = leave)

            ConnectionErrorScreen(
                errorMessage = uiState.errorMessage
                    ?: stringResource(R.string.fallback_connection_error_message),
                onBack = leave,
                onRetry = {
                    viewModel.retryConnection()
                    navController.popBackStack()
                },
                onConnectDifferent = {
                    viewModel.retryConnection()
                    navController.popBackStack()
                },
            )
        }
    }
}
