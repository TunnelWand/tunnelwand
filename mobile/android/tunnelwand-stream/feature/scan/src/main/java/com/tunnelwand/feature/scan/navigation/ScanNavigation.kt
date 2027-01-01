package com.tunnelwand.feature.scan.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.scan.ScanScreen
import com.tunnelwand.navigation.ScanRoute

fun NavGraphBuilder.scanGraph(navController: NavHostController) {
    composable<ScanRoute> {
        ScanScreen(
            onBack = { navController.popBackStack() },
            onScanComplete = { navController.popBackStack() },
        )
    }
}
