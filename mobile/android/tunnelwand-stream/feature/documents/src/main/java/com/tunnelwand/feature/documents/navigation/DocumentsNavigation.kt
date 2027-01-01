package com.tunnelwand.feature.documents.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.documents.DocumentLibraryScreen
import com.tunnelwand.navigation.DocumentLibraryRoute
import com.tunnelwand.navigation.ScanRoute

fun NavGraphBuilder.documentsGraph(navController: NavHostController) {
    composable<DocumentLibraryRoute> {
        DocumentLibraryScreen(
            onScanNew = { navController.navigate(ScanRoute) },
        )
    }
}
