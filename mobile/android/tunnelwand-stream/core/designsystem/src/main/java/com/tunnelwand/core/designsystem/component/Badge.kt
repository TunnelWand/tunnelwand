package com.tunnelwand.core.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

enum class TwBadgeVariant { Success, Error, Warning, Info }

@Composable
fun TwBadge(
    label: String,
    modifier: Modifier = Modifier,
    variant: TwBadgeVariant = TwBadgeVariant.Info,
    showIcon: Boolean = false,
) {
    val ext = TunnelWandTheme.extendedColors

    val (containerColor, contentColor, icon) = when (variant) {
        TwBadgeVariant.Success -> Triple(
            ext.success.copy(alpha = 0.15f),
            ext.success,
            TwIcons.CheckCircle,
        )
        TwBadgeVariant.Error -> Triple(
            MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
            MaterialTheme.colorScheme.error,
            TwIcons.Error,
        )
        TwBadgeVariant.Warning -> Triple(
            ext.warning.copy(alpha = 0.15f),
            ext.warning,
            TwIcons.Warning,
        )
        TwBadgeVariant.Info -> Triple(
            ext.info.copy(alpha = 0.15f),
            ext.info,
            TwIcons.Info,
        )
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TwSpacing.xs, vertical = TwSpacing.xxxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showIcon) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = contentColor,
                )
                Spacer(Modifier.width(TwSpacing.xxxs))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
