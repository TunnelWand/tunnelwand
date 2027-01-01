package com.tunnelwand.feature.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwDestructiveButton
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun StorageScreen(
    onBack: () -> Unit,
    viewModel: StorageViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val message = uiState.message?.let { stringResource(it) }
    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.title_storage),
                showBackButton = true,
                onBack = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TwSpacing.md),
        ) {
            Spacer(Modifier.height(TwSpacing.xl))

            val total = uiState.deviceTotalBytes.coerceAtLeast(1L)
            val otherBytes = (uiState.deviceUsedBytes - uiState.appBytes).coerceAtLeast(0L)

            // Device usage headline
            Text(
                text = stringResource(
                    R.string.label_storage_used_of_total,
                    formatBytes(uiState.deviceUsedBytes),
                    formatBytes(uiState.deviceTotalBytes),
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(TwSpacing.sm))

            // Segmented storage bar (real proportions of device total)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                StorageSegment(uiState.downloadsBytes, total, TunnelWandTheme.extendedColors.success)
                StorageSegment(uiState.cacheBytes, total, TunnelWandTheme.extendedColors.warning)
                StorageSegment(otherBytes, total, MaterialTheme.colorScheme.primary)
            }

            Spacer(Modifier.height(TwSpacing.xl))

            // Breakdown — only what this screen actually manages
            StorageBreakdownItem(
                label = stringResource(R.string.label_downloads),
                size = formatBytes(uiState.downloadsBytes),
                color = TunnelWandTheme.extendedColors.success,
            )
            StorageBreakdownItem(
                label = stringResource(R.string.label_cache),
                size = formatBytes(uiState.cacheBytes),
                color = TunnelWandTheme.extendedColors.warning,
            )
            StorageBreakdownItem(
                label = stringResource(R.string.label_other_apps_system),
                size = formatBytes(otherBytes),
                color = MaterialTheme.colorScheme.primary,
            )

            Spacer(Modifier.height(TwSpacing.xxxl))
            TwDivider()
            Spacer(Modifier.height(TwSpacing.xxxl))

            // Action buttons — disabled when there's nothing to clear
            TwOutlinedButton(
                text = if (uiState.hasCache) {
                    stringResource(R.string.action_clear_cache_with_size, formatBytes(uiState.cacheBytes))
                } else {
                    stringResource(R.string.label_clear_cache)
                },
                onClick = viewModel::clearCache,
                enabled = !uiState.loading && uiState.hasCache,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(TwSpacing.md))

            TwDestructiveButton(
                text = if (uiState.hasDownloads) {
                    stringResource(
                        R.string.action_clear_downloads_with_size,
                        formatBytes(uiState.downloadsBytes),
                    )
                } else {
                    stringResource(R.string.label_clear_downloads)
                },
                onClick = viewModel::clearDownloads,
                enabled = !uiState.loading && uiState.hasDownloads,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StorageSegment(
    bytes: Long,
    total: Long,
    color: Color,
) {
    if (bytes <= 0L) return
    Box(
        modifier = Modifier
            .weight((bytes.toFloat() / total).coerceIn(0.001f, 1f))
            .height(12.dp)
            .background(color),
    )
}

@Composable
private fun StorageBreakdownItem(
    label: String,
    size: String,
    color: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(TwSpacing.sm))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = size,
            style = MaterialTheme.typography.bodyMedium,
            color = TunnelWandTheme.extendedColors.textMedium,
        )
    }
}
