package com.tunnelwand.feature.onboarding.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import com.tunnelwand.feature.onboarding.OnboardingViewModel
import com.tunnelwand.feature.onboarding.presentation.ManualIPScreen
import com.tunnelwand.feature.onboarding.presentation.PermissionsScreen
import com.tunnelwand.feature.onboarding.presentation.PrivacyTermsScreen
import com.tunnelwand.feature.onboarding.presentation.QRScannerScreen
import com.tunnelwand.feature.onboarding.presentation.WelcomeScreen
import com.tunnelwand.navigation.HomeRoute
import com.tunnelwand.navigation.ManualIPRoute
import com.tunnelwand.navigation.OnboardingGraph
import com.tunnelwand.navigation.PermissionsRoute
import com.tunnelwand.navigation.PrivacyTermsRoute
import com.tunnelwand.navigation.QRScannerRoute
import com.tunnelwand.navigation.WelcomeRoute

/**
 * @param home where a successful pairing goes. The host app must register it:
 * the streaming app has [HomeRoute], TunnelWand Files its document library.
 */
fun NavGraphBuilder.onboardingGraph(navController: NavHostController, home: Any = HomeRoute) {
    navigation<OnboardingGraph>(startDestination = WelcomeRoute) {
        composable<WelcomeRoute> {
            WelcomeScreen(
                onGetStarted = { navController.navigate(PrivacyTermsRoute) },
            )
        }
        composable<PrivacyTermsRoute> { backStackEntry ->
            val onboardingEntry = remember(backStackEntry) {
                navController.getBackStackEntry(OnboardingGraph)
            }
            val viewModel: OnboardingViewModel = hiltViewModel(
                onboardingEntry,
            )
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            PrivacyTermsScreen(
                termsAccepted = state.termsAccepted,
                privacyAccepted = state.privacyAccepted,
                onTermsChange = viewModel::setTermsAccepted,
                onPrivacyChange = viewModel::setPrivacyAccepted,
                onContinue = { navController.navigate(PermissionsRoute) },
                onBack = { navController.popBackStack() },
            )
        }
        composable<PermissionsRoute> { backStackEntry ->
            val onboardingEntry = remember(backStackEntry) {
                navController.getBackStackEntry(OnboardingGraph)
            }
            val viewModel: OnboardingViewModel = hiltViewModel(
                onboardingEntry,
            )
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            PermissionsScreen(
                storageGranted = state.storagePermissionGranted,
                onStorageToggle = viewModel::setStoragePermission,
                onGrantPermissions = { navController.navigate(QRScannerRoute) },
                onBack = { navController.popBackStack() },
            )
        }
        composable<QRScannerRoute> { backStackEntry ->
            val onboardingEntry = remember(backStackEntry) {
                navController.getBackStackEntry(OnboardingGraph)
            }
            val viewModel: OnboardingViewModel = hiltViewModel(
                onboardingEntry,
            )
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(state.connectedServer) {
                if (state.connectedServer != null) {
                    viewModel.completeOnboarding()
                    navController.navigate(home) {
                        popUpTo(OnboardingGraph) { inclusive = true }
                    }
                }
            }

            // Toolbar and system Back both clear a scan error, so opening the
            // scanner again starts clean.
            val leave = {
                viewModel.dismissError()
                navController.popBackStack()
                Unit
            }
            BackHandler(onBack = leave)

            QRScannerScreen(
                onBack = leave,
                onManualEntry = {
                    // Start the manual screen clean, without the scanner's error.
                    viewModel.dismissError()
                    navController.navigate(ManualIPRoute)
                },
                onQrScanned = viewModel::onQrCodeScanned,
                errorMessage = state.connectionError,
                isConnecting = state.isBusy,
                onDismissError = viewModel::dismissError,
            )
        }
        composable<ManualIPRoute> { backStackEntry ->
            val onboardingEntry = remember(backStackEntry) {
                navController.getBackStackEntry(OnboardingGraph)
            }
            val viewModel: OnboardingViewModel = hiltViewModel(
                onboardingEntry,
            )
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(state.connectedServer) {
                if (state.connectedServer != null) {
                    viewModel.completeOnboarding()
                    navController.navigate(home) {
                        popUpTo(OnboardingGraph) { inclusive = true }
                    }
                }
            }

            // Toolbar and system Back both clear the manual error, so the
            // scanner does not show it.
            val leave = {
                viewModel.dismissError()
                navController.popBackStack()
                Unit
            }
            BackHandler(onBack = leave)

            ManualIPScreen(
                serverUrl = state.serverUrl,
                pairingCode = state.pairingCode,
                certSha256 = state.certSha256.orEmpty(),
                isConnecting = state.isBusy,
                connectionError = state.connectionError,
                onServerUrlChange = viewModel::updateServerUrl,
                onPairingCodeChange = viewModel::updatePairingCode,
                onCertSha256Change = viewModel::updateCertSha256,
                onConnect = viewModel::connectToServer,
                onBack = leave,
            )
        }
    }
}
