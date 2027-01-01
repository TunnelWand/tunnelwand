package com.tunnelwand.feature.auditlog.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.auditlog.AuditLogScreen
import com.tunnelwand.navigation.AuditLogRoute

fun NavGraphBuilder.auditLogGraph(navController: NavHostController) {
    composable<AuditLogRoute> {
        AuditLogScreen()
    }
}
