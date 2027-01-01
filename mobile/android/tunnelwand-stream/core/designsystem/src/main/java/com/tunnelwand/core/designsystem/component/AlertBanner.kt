package com.tunnelwand.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

enum class TwAlertType { Success, Error, Warning, Info }

@Composable
fun TwAlertBanner(
    message: String,
    modifier: Modifier = Modifier,
    type: TwAlertType = TwAlertType.Info,
    title: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val ext = TunnelWandTheme.extendedColors

    val (containerColor, iconTint, icon) = when (type) {
        TwAlertType.Success -> Triple(
            ext.success.copy(alpha = 0.12f),
            ext.success,
            TwIcons.CheckCircle,
        )
        TwAlertType.Error -> Triple(
            MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
            MaterialTheme.colorScheme.error,
            TwIcons.Error,
        )
        TwAlertType.Warning -> Triple(
            ext.warning.copy(alpha = 0.12f),
            ext.warning,
            TwIcons.Warning,
        )
        TwAlertType.Info -> Triple(
            ext.info.copy(alpha = 0.12f),
            ext.info,
            TwIcons.Info,
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(TwSpacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = iconTint,
            )
            Spacer(Modifier.width(TwSpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = iconTint,
                        )
                    }
                }
            }
            if (onDismiss != null) {
                TwIconButton(
                    icon = TwIcons.Close,
                    contentDescription = "Dismiss",
                    onClick = onDismiss,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
