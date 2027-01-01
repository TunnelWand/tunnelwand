package com.tunnelwand.feature.connection.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tunnelwand.feature.connection.R
import com.tunnelwand.core.designsystem.component.TwButtonFull
import com.tunnelwand.core.designsystem.component.TwCard
import com.tunnelwand.core.designsystem.component.TwListItem
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

/**
 * @param onRetry "Try Again". The caller (see `ConnectionNavigation.kt`) wires
 * this to `ConnectionViewModel.retryConnection()`, which genuinely re-attempts
 * the last connection when it safely can (a previously paired server that
 * went unreachable) and otherwise just clears the error, matching
 * [onConnectDifferent] — there is nothing to safely replay for a fresh
 * QR-pairing attempt, since its pairing code is consumed the moment the
 * desktop validates it. Either way this screen only needs to invoke the
 * callback; which behavior happens is a ViewModel-level decision.
 */
@Composable
fun ConnectionErrorScreen(
    errorMessage: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onConnectDifferent: () -> Unit,
) {
    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.title_connection_error),
                showBackButton = true,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TwSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(TwSpacing.xxxxxl))

            // Error icon
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = TwIcons.Error,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.height(TwSpacing.xl))

            Text(
                text = stringResource(R.string.title_connection_failed),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(TwSpacing.sm))

            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = TunnelWandTheme.extendedColors.textMedium,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Troubleshooting tips
            TwCard {
                Text(
                    text = stringResource(R.string.title_troubleshooting_tips),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(Modifier.height(TwSpacing.sm))

                TroubleshootingTip(
                    icon = TwIcons.Wifi,
                    text = stringResource(R.string.tip_check_wifi),
                )
                TroubleshootingTip(
                    icon = TwIcons.Wifi,
                    text = stringResource(R.string.tip_desktop_running),
                )
                TroubleshootingTip(
                    icon = TwIcons.Home,
                    text = stringResource(R.string.tip_same_network),
                )
                TroubleshootingTip(
                    icon = TwIcons.Info,
                    text = stringResource(R.string.tip_firewall),
                )
            }

            Spacer(Modifier.height(TwSpacing.xxxl))

            TwButtonFull(
                text = stringResource(R.string.action_try_again),
                onClick = onRetry,
            )

            Spacer(Modifier.height(TwSpacing.sm))

            TwOutlinedButton(
                text = stringResource(R.string.action_connect_different_server),
                onClick = onConnectDifferent,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}

@Composable
private fun TroubleshootingTip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
) {
    TwListItem(
        title = text,
        leadingIcon = icon,
        showChevron = false,
        onClick = null,
    )
}
