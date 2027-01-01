package com.tunnelwand.feature.connection.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.feature.connection.R
import com.tunnelwand.core.designsystem.component.TwCard
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwIconButton
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Server
import com.tunnelwand.feature.connection.ConnectionViewModel
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
fun ServerManagementScreen(
    onBack: () -> Unit,
    onServerOptions: (Server) -> Unit,
    onAddServer: () -> Unit,
    viewModel: ConnectionViewModel = hiltViewModel(),
) {
    val savedServers by viewModel.savedServers.collectAsStateWithLifecycle()
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.label_server_management),
                showBackButton = true,
                onBack = onBack,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddServer,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = TwIcons.Add,
                    contentDescription = stringResource(R.string.action_add_server),
                )
            }
        },
    ) { paddingValues ->
        if (savedServers.isEmpty() && activeServer == null) {
            TwEmptyState(
                icon = TwIcons.Wifi,
                title = stringResource(R.string.title_no_servers),
                subtitle = stringResource(R.string.subtitle_no_servers),
                actionLabel = stringResource(R.string.action_add_server),
                onAction = onAddServer,
                modifier = Modifier.padding(paddingValues),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                // Active server card
                if (activeServer != null) {
                    item {
                        Spacer(Modifier.height(TwSpacing.md))
                        ActiveServerManagementCard(
                            server = activeServer!!,
                            onDisconnect = { viewModel.disconnectServer() },
                            onOptions = { onServerOptions(activeServer!!) },
                            modifier = Modifier.padding(horizontal = TwSpacing.md),
                        )
                    }
                }

                // Saved Servers section
                val inactiveServers = savedServers.filter { !it.isActive }
                if (inactiveServers.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(TwSpacing.xl))
                        TwSectionHeader(title = stringResource(R.string.section_saved_servers))
                    }

                    items(inactiveServers, key = { it.id }) { server ->
                        SavedServerItem(
                            server = server,
                            onOptions = { onServerOptions(server) },
                        )
                    }
                }

                item { Spacer(Modifier.height(TwSpacing.xxxl)) }
            }
        }
    }
}

@Composable
private fun ActiveServerManagementCard(
    server: Server,
    onDisconnect: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TwCard(
        containerColor = TunnelWandTheme.extendedColors.primaryAccent,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = TwIcons.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(TwSpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${server.host}:${server.port}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TunnelWandTheme.extendedColors.textMedium,
                )
                Spacer(Modifier.height(TwSpacing.xxxs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(TunnelWandTheme.extendedColors.success),
                    )
                    Spacer(Modifier.width(TwSpacing.xxxs))
                    Text(
                        text = stringResource(R.string.status_connected),
                        style = MaterialTheme.typography.labelSmall,
                        color = TunnelWandTheme.extendedColors.success,
                    )
                }
            }
            TwIconButton(
                icon = TwIcons.MoreVert,
                contentDescription = stringResource(R.string.cd_more_options),
                onClick = onOptions,
            )
        }

        Spacer(Modifier.height(TwSpacing.md))
        TwDivider()
        Spacer(Modifier.height(TwSpacing.sm))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TwOutlinedButton(
                text = stringResource(R.string.action_disconnect),
                onClick = onDisconnect,
            )
        }
    }
}

@Composable
private fun SavedServerItem(
    server: Server,
    onOptions: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = TwIcons.Wifi,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = TunnelWandTheme.extendedColors.textMedium,
        )
        Spacer(Modifier.width(TwSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = server.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${server.host}:${server.port}",
                style = MaterialTheme.typography.bodySmall,
                color = TunnelWandTheme.extendedColors.textMedium,
            )
            server.lastConnected?.let { instant ->
                val localDate = instant.toLocalDateTime(TimeZone.currentSystemDefault())
                val monthName = localDate.month.name.lowercase().replaceFirstChar { it.uppercase() }
                Text(
                    text = stringResource(R.string.label_last_connected_on, monthName, localDate.dayOfMonth),
                    style = MaterialTheme.typography.labelSmall,
                    color = TunnelWandTheme.extendedColors.textDisabled,
                )
            }
        }
        IconButton(onClick = onOptions) {
            Icon(
                imageVector = TwIcons.MoreVert,
                contentDescription = stringResource(R.string.cd_server_options),
                tint = TunnelWandTheme.extendedColors.textMedium,
            )
        }
    }
}
