package com.tunnelwand.feature.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun NotificationsScreen(
    onBack: () -> Unit = {},
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.notifications_title),
                showBackButton = true,
                onBack = onBack,
                actions = {
                    IconButton(onClick = viewModel::markAllRead) {
                        Icon(
                            imageVector = Icons.Filled.DoneAll,
                            contentDescription = stringResource(
                                R.string.notifications_mark_all_read_content_description,
                            ),
                        )
                    }
                    IconButton(
                        onClick = viewModel::clearAll,
                        enabled = uiState.notifications.isNotEmpty(),
                        modifier = Modifier.testTag("notifications_clear_all"),
                    ) {
                        Icon(
                            imageVector = TwIcons.Delete,
                            contentDescription = stringResource(
                                R.string.notifications_clear_all_content_description,
                            ),
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        if (uiState.errorMessage != null && uiState.notifications.isEmpty()) {
            TwEmptyState(
                icon = TwIcons.Error,
                title = stringResource(R.string.notifications_load_error_title),
                subtitle = uiState.errorMessage,
                actionLabel = stringResource(R.string.notifications_retry_action),
                onAction = viewModel::refresh,
                modifier = Modifier.padding(paddingValues),
            )
        } else if (uiState.notifications.isEmpty()) {
            TwEmptyState(
                icon = TwIcons.Notifications,
                title = stringResource(R.string.notifications_empty_title),
                subtitle = stringResource(R.string.notifications_empty_subtitle),
                modifier = Modifier.padding(paddingValues),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                items(uiState.notifications, key = { it.id }) { notification ->
                    NotificationListItem(
                        item = notification,
                        onClick = { viewModel.markReadLocally(notification.id) },
                    )
                    TwDivider()
                }
            }
        }
    }
}

@Composable
private fun NotificationListItem(
    item: NotificationItem,
    onClick: () -> Unit,
) {
    val ext = TunnelWandTheme.extendedColors
    val iconVector = when (item.type) {
        NotificationType.DOWNLOAD -> TwIcons.Download
        NotificationType.SHARE -> TwIcons.Share
        NotificationType.SYSTEM -> TwIcons.Settings
        NotificationType.INFO -> TwIcons.Info
    }
    val iconColor = when (item.type) {
        NotificationType.DOWNLOAD -> ext.success
        NotificationType.SHARE -> MaterialTheme.colorScheme.primary
        NotificationType.SYSTEM -> ext.warning
        NotificationType.INFO -> ext.info
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let {
                if (!item.isRead) {
                    it.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                } else {
                    it
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        // Icon
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(TwSpacing.sm))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (!item.isRead) FontWeight.Bold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = item.timestamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMedium,
                )
            }
            Spacer(Modifier.height(TwSpacing.xxxs))
            Text(
                text = item.body,
                style = MaterialTheme.typography.bodyMedium,
                color = ext.textMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Unread indicator dot
        if (!item.isRead) {
            Spacer(Modifier.width(TwSpacing.xs))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}
