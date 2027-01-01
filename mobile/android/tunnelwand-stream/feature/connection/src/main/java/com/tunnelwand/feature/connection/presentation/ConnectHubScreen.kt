package com.tunnelwand.feature.connection.presentation

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.feature.connection.R
import com.tunnelwand.core.designsystem.component.TwBadge
import com.tunnelwand.core.designsystem.component.TwBadgeVariant
import com.tunnelwand.core.designsystem.component.TwButtonFull
import com.tunnelwand.core.designsystem.component.TwCard
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwIconButton
import com.tunnelwand.core.designsystem.component.TwListItem
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.ConnectionState
import com.tunnelwand.core.model.Server
import com.tunnelwand.core.ui.CertificateFingerprintField
import com.tunnelwand.core.ui.ResizeForKeyboard
import com.tunnelwand.feature.connection.ConnectionViewModel

@Composable
fun ConnectHubScreen(
    onNavigateToServerManagement: () -> Unit,
    // Sign-in now lives only in Settings/Profile; kept here so this
    // composable's signature still matches the call site in
    // ConnectionNavigation.kt, but Connect Hub no longer surfaces it.
    onNavigateToSignIn: () -> Unit,
    onNavigateToQrScanner: () -> Unit,
    onServerClick: (Server) -> Unit,
    viewModel: ConnectionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val savedServers by viewModel.savedServers.collectAsStateWithLifecycle()
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
    // Pairing (or a server check) is running, or it just succeeded and the
    // hub is about to navigate: inputs and Connect stay disabled.
    val isBusy = uiState.isBusy
    val isPairing = uiState.connectionState is ConnectionState.Connecting

    // imePadding below needs adjustResize to see the keyboard on API 26-29.
    ResizeForKeyboard()

    var pendingDeleteServer by remember { mutableStateOf<Server?>(null) }
    var infoServer by remember { mutableStateOf<Server?>(null) }
    var showManualForm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.app_name),
                actions = {
                    TwIconButton(
                        icon = TwIcons.Settings,
                        contentDescription = stringResource(R.string.label_server_management),
                        onClick = onNavigateToServerManagement,
                    )
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                // Keeps the focused field and Connect above the keyboard.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TwSpacing.md),
        ) {
            Spacer(Modifier.height(TwSpacing.md))

            // Server info card
            activeServer?.let { server ->
                ActiveServerCard(
                    server = server,
                    isOffline = uiState.activeServerOffline,
                    isChecking = uiState.checkingActiveServer,
                    onRetry = viewModel::retryActiveServer,
                    retryEnabled = !isBusy,
                )
                Spacer(Modifier.height(TwSpacing.xl))
            }

            // Scan QR Code button
            TwButtonFull(
                text = stringResource(R.string.action_scan_qr_code),
                onClick = onNavigateToQrScanner,
                leadingIcon = TwIcons.QrCode,
                enabled = !isBusy,
            )

            Spacer(Modifier.height(TwSpacing.xl))

            // OR divider
            OrDivider()

            Spacer(Modifier.height(TwSpacing.xl))

            // Manual connect: collapsed behind a single secondary control by
            // default so a first-time user sees one clear primary path (Scan
            // QR Code) rather than two competing full-width CTAs and forms.
            // Tapping the control expands the form in place.
            TwOutlinedButton(
                text = if (showManualForm) {
                    stringResource(R.string.action_cancel)
                } else {
                    stringResource(R.string.action_connect_manually)
                },
                onClick = { showManualForm = !showManualForm },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isBusy,
            )

            if (showManualForm) {
                Column(modifier = Modifier.animateContentSize()) {
                    Spacer(Modifier.height(TwSpacing.md))

                    Text(
                        text = stringResource(R.string.label_manual_connect),
                        style = MaterialTheme.typography.titleSmall,
                        color = TunnelWandTheme.extendedColors.textMedium,
                    )

                    Spacer(Modifier.height(TwSpacing.sm))

                    TwTextField(
                        value = uiState.serverUrl,
                        onValueChange = viewModel::updateServerUrl,
                        label = stringResource(R.string.label_server_url),
                        placeholder = stringResource(R.string.placeholder_server_url_example),
                        leadingIcon = TwIcons.Wifi,
                        enabled = !isBusy,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    )

                    Spacer(Modifier.height(TwSpacing.sm))

                    TwTextField(
                        value = uiState.pairingCode,
                        onValueChange = viewModel::updatePairingCode,
                        label = stringResource(R.string.label_pairing_code),
                        placeholder = stringResource(R.string.placeholder_pairing_code),
                        leadingIcon = TwIcons.QrCode,
                        enabled = !isBusy,
                        imeAction = ImeAction.Next,
                    )

                    Spacer(Modifier.height(TwSpacing.sm))

                    CertificateFingerprintField(
                        value = uiState.certSha256,
                        onValueChange = viewModel::updateCertSha256,
                        label = stringResource(R.string.label_cert_fingerprint),
                        placeholder = stringResource(R.string.placeholder_cert_fingerprint),
                        enabled = !isBusy,
                        onDone = viewModel::connectManually,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(TwSpacing.md))

                    if (isPairing) {
                        PairingProgress()
                        Spacer(Modifier.height(TwSpacing.sm))
                    }

                    TwButtonFull(
                        text = if (isBusy) {
                            stringResource(R.string.action_connecting)
                        } else {
                            stringResource(R.string.action_connect)
                        },
                        onClick = viewModel::connectManually,
                        enabled = uiState.serverUrl.isNotBlank() && !isBusy,
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xl))

            // Recent Servers section
            if (savedServers.isNotEmpty()) {
                TwSectionHeader(title = stringResource(R.string.section_recent_servers))

                Spacer(Modifier.height(TwSpacing.xs))

                savedServers.forEach { server ->
                    RecentServerItem(
                        server = server,
                        onDelete = { pendingDeleteServer = server },
                        onInfo = { infoServer = server },
                        onClick = { onServerClick(server) },
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }

    pendingDeleteServer?.let { server ->
        // Reuses the same design-system-styled confirmation dialog as
        // ServerManagementScreen's delete flow (Tw* buttons + theme shapes)
        // instead of a raw Material AlertDialog.
        DeleteServerDialog(
            serverName = server.name,
            onDismiss = { pendingDeleteServer = null },
            onConfirm = { viewModel.deleteServer(server.id) },
        )
    }

    infoServer?.let { server ->
        ConnectionInfoDialog(
            server = server,
            onDismiss = { infoServer = null },
        )
    }
}

@Composable
private fun ActiveServerCard(
    server: Server,
    isOffline: Boolean,
    isChecking: Boolean,
    onRetry: () -> Unit,
    retryEnabled: Boolean,
) {
    TwCard(
        containerColor = TunnelWandTheme.extendedColors.primaryAccent,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = TwIcons.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp),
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
                    text = if (isOffline) {
                        stringResource(R.string.label_server_offline_hint)
                    } else {
                        stringResource(R.string.label_video_browser)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TunnelWandTheme.extendedColors.textMedium,
                )
            }
            when {
                isChecking -> TwBadge(
                    label = stringResource(R.string.status_checking),
                    variant = TwBadgeVariant.Info,
                )
                isOffline -> TwBadge(
                    label = stringResource(R.string.status_offline),
                    variant = TwBadgeVariant.Error,
                )
                else -> TwBadge(
                    label = stringResource(R.string.status_connected),
                    variant = TwBadgeVariant.Success,
                )
            }
        }
        if (isOffline || isChecking) {
            Spacer(Modifier.height(TwSpacing.sm))
            TwOutlinedButton(
                text = stringResource(R.string.action_retry),
                onClick = onRetry,
                enabled = retryEnabled && !isChecking,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PairingProgress() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
        )
        Spacer(Modifier.width(TwSpacing.sm))
        Text(
            text = stringResource(R.string.status_pairing),
            style = MaterialTheme.typography.bodyMedium,
            color = TunnelWandTheme.extendedColors.textMedium,
        )
    }
}

@Composable
private fun OrDivider() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TwDivider(modifier = Modifier.weight(1f))
        Text(
            text = stringResource(R.string.label_or),
            style = MaterialTheme.typography.labelMedium,
            color = TunnelWandTheme.extendedColors.textMedium,
            modifier = Modifier.padding(horizontal = TwSpacing.md),
            textAlign = TextAlign.Center,
        )
        TwDivider(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun RecentServerItem(
    server: Server,
    onDelete: () -> Unit,
    onInfo: () -> Unit,
    onClick: () -> Unit,
) {
    TwListItem(
        title = server.name,
        subtitle = "${server.host}:${server.port}",
        leadingIcon = TwIcons.Wifi,
        showChevron = false,
        onClick = onClick,
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (server.isActive) {
                    TwBadge(
                        label = stringResource(R.string.status_live),
                        variant = TwBadgeVariant.Success,
                    )
                    Spacer(Modifier.width(TwSpacing.xs))
                }
                TwIconButton(
                    icon = TwIcons.Info,
                    contentDescription = stringResource(R.string.cd_view_connection_info),
                    onClick = onInfo,
                    tint = TunnelWandTheme.extendedColors.textMedium,
                )
                TwIconButton(
                    icon = TwIcons.Close,
                    contentDescription = stringResource(R.string.cd_remove_server),
                    onClick = onDelete,
                    tint = TunnelWandTheme.extendedColors.textMedium,
                )
            }
        },
    )
}

/**
 * Real connection details for a saved server -- name, host, port, and the
 * full address it is reached at -- shown from the "View Connection Info"
 * row action instead of the previous no-op.
 */
@Composable
private fun ConnectionInfoDialog(
    server: Server,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(TwSpacing.xl),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(TunnelWandTheme.extendedColors.primaryAccent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = TwIcons.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(TwSpacing.md))
                    Text(
                        text = stringResource(R.string.title_connection_info),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Spacer(Modifier.height(TwSpacing.lg))

                ConnectionInfoRow(label = stringResource(R.string.label_name), value = server.name)
                Spacer(Modifier.height(TwSpacing.sm))
                ConnectionInfoRow(label = stringResource(R.string.label_host), value = server.host)
                Spacer(Modifier.height(TwSpacing.sm))
                ConnectionInfoRow(label = stringResource(R.string.label_port), value = server.port.toString())
                Spacer(Modifier.height(TwSpacing.sm))
                ConnectionInfoRow(label = stringResource(R.string.label_address), value = server.baseUrl)

                Spacer(Modifier.height(TwSpacing.xl))

                TwOutlinedButton(
                    text = stringResource(R.string.action_close),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ConnectionInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TunnelWandTheme.extendedColors.textMedium,
            modifier = Modifier.width(72.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
