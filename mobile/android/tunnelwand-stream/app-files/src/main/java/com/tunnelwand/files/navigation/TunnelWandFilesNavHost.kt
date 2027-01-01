package com.tunnelwand.files.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.tunnelwand.feature.documents.navigation.documentsGraph
import com.tunnelwand.feature.onboarding.navigation.onboardingGraph
import com.tunnelwand.feature.scan.navigation.scanGraph
import com.tunnelwand.navigation.DocumentLibraryRoute
import com.tunnelwand.navigation.OnboardingGraph

@Composable
fun TunnelWandFilesNavHost() {
    val startupViewModel: FilesStartupViewModel = hiltViewModel()
    val startupState by startupViewModel.uiState.collectAsStateWithLifecycle()
    var resolvedStartDestination by remember { mutableStateOf<Any?>(null) }

    LaunchedEffect(startupState.isLoading, startupState.destination) {
        if (!startupState.isLoading && resolvedStartDestination == null) {
            resolvedStartDestination = when (startupState.destination) {
                FilesStartupDestination.Library -> DocumentLibraryRoute
                FilesStartupDestination.Onboarding, null -> OnboardingGraph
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

    NavHost(
        navController = navController,
        startDestination = startDestination,
    ) {
        onboardingGraph(navController, home = DocumentLibraryRoute)
        documentsGraph(navController)
        scanGraph(navController)

    }
}
