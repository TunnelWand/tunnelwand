package com.tunnelwand.feature.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Text
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.navigation.ACCOUNTS_ENABLED
import com.tunnelwand.core.designsystem.component.TwButton
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwListItem
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.ui.platform.testTag
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.component.TwListItemValue
import com.tunnelwand.core.common.FeatureFlags
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun SettingsScreen(
    onNavigateToStorage: () -> Unit,
    onNavigateToClips: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToAuditLog: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToFeedback: () -> Unit = {},
    onBack: () -> Unit = {},
    onNavigateToServers: () -> Unit = {},
    onNavigateToWatchTogether: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showDeviceNameDialog by remember { mutableStateOf(false) }
    var deviceNameDraft by remember { mutableStateOf("") }

    // SAF directory picker for the download location. Cancelling returns null → keep previous.
    val downloadLocationPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                viewModel.setDownloadLocation(treeUri.toString())
            } catch (_: SecurityException) {
                // Permission couldn't be persisted — keep the previous location.
            }
        }
    }
    val openUrl: (String) -> Unit = { url ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) { /* no browser/store — ignore gracefully */ }
    }

    if (showDeviceNameDialog) {
        // A design-system Dialog (Surface + TwButton/TwOutlinedButton) rather
        // than a raw Material AlertDialog, so corner radius and button styling
        // match the rest of the app (see EditServerNameDialog for the same
        // pattern).
        Dialog(onDismissRequest = { showDeviceNameDialog = false }) {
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
                    Text(
                        text = stringResource(R.string.title_device_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(TwSpacing.sm))
                    Text(
                        text = stringResource(R.string.msg_device_name_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TunnelWandTheme.extendedColors.textMedium,
                    )
                    Spacer(Modifier.height(TwSpacing.sm))
                    TwTextField(
                        value = deviceNameDraft,
                        onValueChange = { deviceNameDraft = it },
                        // A label rather than only a placeholder: the
                        // placeholder vanishes once the field has a value, so
                        // there is otherwise nothing stable to point at (and
                        // testTag does not reach inside a Dialog, which
                        // renders in its own window).
                        label = stringResource(R.string.label_device_name),
                        placeholder = stringResource(R.string.placeholder_device_name_default),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings-device-name-input"),
                    )
                    Spacer(Modifier.height(TwSpacing.xl))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.weight(1f))
                        TwOutlinedButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { showDeviceNameDialog = false },
                        )
                        Spacer(Modifier.width(TwSpacing.sm))
                        TwButton(
                            text = stringResource(R.string.action_save),
                            onClick = {
                                viewModel.setDeviceName(deviceNameDraft)
                                showDeviceNameDialog = false
                            },
                        )
                    }
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TwTopAppBar(title = stringResource(R.string.title_settings))
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            // ── Computer ──
            item {
                TwSectionHeader(title = stringResource(R.string.section_computer))
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_computers),
                    subtitle = stringResource(R.string.subtitle_computers),
                    leadingIcon = TwIcons.Wifi,
                    onClick = onNavigateToServers,
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_watch_together),
                    subtitle = stringResource(R.string.subtitle_watch_together),
                    leadingIcon = TwIcons.VideoLibraryOutlined,
                    onClick = onNavigateToWatchTogether,
                )
            }
            if (FeatureFlags.NOTIFICATIONS_ENABLED) {
                item {
                    TwListItem(
                        title = stringResource(R.string.label_notifications),
                        leadingIcon = TwIcons.Notifications,
                        onClick = onNavigateToNotifications,
                    )
                }
            }
            item { TwDivider() }

            // ── Account ──
            item {
                TwSectionHeader(title = stringResource(R.string.section_account))
            }
            if (ACCOUNTS_ENABLED) {
                item {
                    TwListItem(
                        title = stringResource(R.string.label_profile),
                        subtitle = stringResource(R.string.subtitle_profile),
                        leadingIcon = TwIcons.Profile,
                        onClick = onNavigateToProfile,
                    )
                }
            }
            item {
                // What other devices see this phone as. Without this it was
                // stuck on the raw hardware name ("Google sdk_gphone64_x86_64").
                TwListItemValue(
                    title = stringResource(R.string.label_device_name),
                    value = uiState.deviceName.ifBlank { stringResource(R.string.value_not_set) },
                    leadingIcon = Icons.Filled.Smartphone,
                    onClick = {
                        deviceNameDraft = uiState.deviceName
                        showDeviceNameDialog = true
                    },
                    modifier = Modifier.testTag("settings-device-name-row"),
                )
            }
            item {
                TwDivider()
                Spacer(Modifier.height(TwSpacing.xs))
            }

            // NOTE: no PLAYBACK section here. Its rows (Default Quality,
            // Auto-play, Hardware Decoding, Subtitle Language) were all
            // persisted-but-never-read — the toggle moved and nothing changed.
            // The player's own Playback Settings screen is the real home for
            // these; re-add here only once a setting is actually consumed.

            // ── Downloads ──
            item {
                TwSectionHeader(title = stringResource(R.string.section_downloads))
            }
            item {
                TwListItemValue(
                    title = stringResource(R.string.label_download_location),
                    value = uiState.downloadLocation,
                    leadingIcon = TwIcons.Folder,
                    onClick = { downloadLocationPicker.launch(null) },
                )
            }
            item {
                TwDivider()
                Spacer(Modifier.height(TwSpacing.xs))
            }

            // ── Security ──
            item {
                TwSectionHeader(title = stringResource(R.string.section_security))
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_desktop_recovery_approvals),
                    subtitle = when {
                        uiState.recoveryChallenges.isNotEmpty() ->
                            stringResource(R.string.recovery_requests_pending, uiState.recoveryChallenges.size)
                        uiState.recoveryError != null -> uiState.recoveryError
                        uiState.recoveryMessage != null -> uiState.recoveryMessage
                        else -> stringResource(R.string.subtitle_recovery_default)
                    },
                    leadingIcon = TwIcons.Warning,
                    showChevron = false,
                    onClick = viewModel::refreshRecoveryChallenges,
                    trailingContent = {
                        if (uiState.recoveryLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = TwIcons.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                )
            }
            items(
                items = uiState.recoveryChallenges,
                key = { it.challengeId },
            ) { challenge ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = challenge.code,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.msg_match_code),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val isApproving = uiState.loadingChallengeId == challenge.challengeId
                        Button(
                            onClick = { viewModel.approveRecoveryChallenge(challenge.challengeId) },
                            // Only this row disables/shows a spinner while its
                            // own approval is in flight — other pending
                            // challenges stay interactive.
                            enabled = !isApproving,
                        ) {
                            if (isApproving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            } else {
                                Text(stringResource(R.string.action_approve))
                            }
                        }
                    }
                }
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_audit_log),
                    subtitle = stringResource(R.string.subtitle_audit_log),
                    leadingIcon = Icons.Filled.History,
                    onClick = onNavigateToAuditLog,
                )
            }
            item {
                TwDivider()
                Spacer(Modifier.height(TwSpacing.xs))
            }

            // ── Tools ──
            item {
                TwSectionHeader(title = stringResource(R.string.section_tools))
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_my_clips),
                    subtitle = stringResource(R.string.subtitle_my_clips),
                    leadingIcon = TwIcons.VideoLibrary,
                    onClick = onNavigateToClips,
                )
            }
            item {
                TwDivider()
                Spacer(Modifier.height(TwSpacing.xs))
            }

            // ── Storage ──
            item {
                TwSectionHeader(title = stringResource(R.string.section_storage))
            }
            item {
                TwListItemValue(
                    title = stringResource(R.string.label_storage_management),
                    value = uiState.usedSpace,
                    leadingIcon = Icons.Filled.Storage,
                    onClick = onNavigateToStorage,
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_clear_cache),
                    subtitle = uiState.cacheSize,
                    leadingIcon = Icons.Filled.Cached,
                    showChevron = false,
                    onClick = viewModel::clearCache,
                )
            }
            item {
                TwDivider()
                Spacer(Modifier.height(TwSpacing.xs))
            }

            // ── About ──
            item {
                TwSectionHeader(title = stringResource(R.string.section_about))
            }
            item {
                // Not tappable — nothing happens on tap, so this uses
                // TwListItem directly (no onClick, no chevron) rather than
                // TwListItemValue, which always renders a chevron and implies
                // interactivity. Compare "Clear Cache" above, which also
                // suppresses the chevron despite having a real onClick.
                TwListItem(
                    title = stringResource(R.string.label_version),
                    leadingIcon = TwIcons.Info,
                    showChevron = false,
                    trailingContent = {
                        Text(
                            text = uiState.appVersion,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TunnelWandTheme.extendedColors.textMedium,
                        )
                    },
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_about),
                    subtitle = stringResource(R.string.subtitle_about),
                    leadingIcon = TwIcons.Info,
                    onClick = onNavigateToAbout,
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_privacy_policy),
                    leadingIcon = Icons.Filled.Policy,
                    onClick = { openUrl("https://tunnelwand.com/privacy") },
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_terms_of_service),
                    leadingIcon = Icons.Filled.Gavel,
                    onClick = { openUrl("https://tunnelwand.com/terms") },
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_licenses),
                    leadingIcon = Icons.Filled.Description,
                    onClick = { openUrl("https://tunnelwand.com/licenses") },
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_rate_app),
                    leadingIcon = Icons.Filled.Star,
                    onClick = { openUrl("market://details?id=com.tunnelwand") },
                )
            }
            item {
                TwListItem(
                    title = stringResource(R.string.label_feedback),
                    subtitle = stringResource(R.string.subtitle_feedback),
                    leadingIcon = Icons.Filled.Feedback,
                    onClick = onNavigateToFeedback,
                )
            }
            item {
                Spacer(Modifier.height(TwSpacing.xxxl))
            }
        }
    }
}
