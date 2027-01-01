package com.tunnelwand.feature.connection.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tunnelwand.feature.connection.R
import com.tunnelwand.core.designsystem.component.TwBottomSheet
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwListItem
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Server

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerOptionsSheet(
    server: Server,
    isConnected: Boolean,
    onDismiss: () -> Unit,
    onEditName: () -> Unit,
    onSetDefault: () -> Unit,
    onViewInfo: () -> Unit,
    onDisconnect: () -> Unit,
    onDelete: () -> Unit,
) {
    TwBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = TwSpacing.xl),
        ) {
            // Server header
            Column(
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            ) {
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
            }

            Spacer(Modifier.height(TwSpacing.md))
            TwDivider()

            // Action items
            TwListItem(
                title = stringResource(R.string.title_edit_server_name),
                leadingIcon = TwIcons.Edit,
                showChevron = false,
                onClick = {
                    onDismiss()
                    onEditName()
                },
            )

            TwListItem(
                title = stringResource(R.string.menu_set_as_default),
                leadingIcon = TwIcons.Favorite,
                showChevron = false,
                onClick = {
                    onDismiss()
                    onSetDefault()
                },
            )

            TwListItem(
                title = stringResource(R.string.cd_view_connection_info),
                leadingIcon = TwIcons.Info,
                showChevron = false,
                onClick = {
                    onDismiss()
                    onViewInfo()
                },
            )

            if (isConnected) {
                TwListItem(
                    title = stringResource(R.string.action_disconnect),
                    leadingIcon = TwIcons.Close,
                    showChevron = false,
                    onClick = {
                        onDismiss()
                        onDisconnect()
                    },
                )
            }

            TwDivider()

            TwListItem(
                title = stringResource(R.string.menu_delete_server),
                leadingIcon = TwIcons.Delete,
                showChevron = false,
                onClick = {
                    onDismiss()
                    onDelete()
                },
            )
        }
    }
}
