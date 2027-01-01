package com.tunnelwand.feature.auth.navigation

import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import com.tunnelwand.core.common.StartDestination
import com.tunnelwand.core.common.resolveStartDestination
import com.tunnelwand.feature.auth.AuthViewModel
import com.tunnelwand.feature.auth.presentation.CreateAccountScreen
import com.tunnelwand.feature.auth.presentation.ForgotPasswordScreen
import com.tunnelwand.feature.auth.presentation.SignInScreen
import com.tunnelwand.navigation.AuthGraph
import com.tunnelwand.navigation.ConnectHubRoute
import com.tunnelwand.navigation.CreateAccountRoute
import com.tunnelwand.navigation.FileBrowserRoute
import com.tunnelwand.navigation.ForgotPasswordRoute
import com.tunnelwand.navigation.SignInRoute
import com.tunnelwand.navigation.UserProfileRoute

/**
 * Auth's own "where does the user land after this" decision, expressed with
 * the shared [resolveStartDestination] (onboarding is always already
 * complete by the time any auth screen runs, so it's fixed to `true` here —
 * only the paired-server check varies).
 */
private fun authDestinationFor(hasPairedServer: Boolean) =
    when (resolveStartDestination(hasPairedServer, hasCompletedOnboarding = true)) {
        StartDestination.Home -> FileBrowserRoute()
        StartDestination.ConnectHub, StartDestination.Onboarding -> ConnectHubRoute
    }

fun NavGraphBuilder.authGraph(navController: NavHostController) {
    navigation<AuthGraph>(startDestination = SignInRoute) {
        composable<SignInRoute> { backStackEntry ->
            val viewModel: AuthViewModel = hiltViewModel()

            // Sign In is now reachable only from Settings/Profile (onboarding no
            // longer gates on it, and ConnectHubScreen's onNavigateToSignIn is
            // vestigial/never invoked — see the comment on that parameter). Detect
            // that entry point from the back stack, since SignInRoute itself takes
            // no nav args: previousBackStackEntry skips over NavGraph entries (like
            // AuthGraph), landing on whatever screen actually navigated here. If a
            // future entry point genuinely wants forward-navigation, it falls
            // through to the original File Browser / Connect Hub destination below.
            val cameFromProfile = remember(backStackEntry) {
                navController.previousBackStackEntry?.destination
                    ?.hasRoute(UserProfileRoute::class) == true
            }

            SignInScreen(
                onNavigateToCreateAccount = {
                    navController.navigate(CreateAccountRoute)
                },
                onNavigateToForgotPassword = {
                    navController.navigate(ForgotPasswordRoute)
                },
                onSkip = { hasPairedServer ->
                    val destination = authDestinationFor(hasPairedServer)
                    navController.navigate(destination) {
                        popUpTo(AuthGraph) { inclusive = true }
                    }
                },
                onSignInSuccess = { hasPairedServer ->
                    if (cameFromProfile) {
                        navController.popBackStack()
                    } else {
                        val destination = authDestinationFor(hasPairedServer)
                        navController.navigate(destination) {
                            popUpTo(AuthGraph) { inclusive = true }
                        }
                    }
                },
                onBack = { navController.popBackStack() },
                viewModel = viewModel,
            )
        }
        composable<CreateAccountRoute> {
            val viewModel: AuthViewModel = hiltViewModel()
            CreateAccountScreen(
                onNavigateToSignIn = {
                    navController.popBackStack(SignInRoute, inclusive = false)
                },
                onAccountCreated = { hasPairedServer ->
                    val destination = authDestinationFor(hasPairedServer)
                    navController.navigate(destination) {
                        popUpTo(AuthGraph) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() },
                viewModel = viewModel,
            )
        }
        composable<ForgotPasswordRoute> {
            ForgotPasswordScreen(
                onNavigateToSignIn = {
                    navController.popBackStack(SignInRoute, inclusive = false)
                },
                onBack = { navController.popBackStack() },
            )
        }
    }
}
