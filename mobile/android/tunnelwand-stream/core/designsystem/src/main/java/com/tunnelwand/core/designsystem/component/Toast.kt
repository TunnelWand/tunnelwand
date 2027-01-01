package com.tunnelwand.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

enum class TwToastType { Success, Error, Warning, Info }

@Composable
fun TwToast(
    message: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
    type: TwToastType = TwToastType.Info,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val ext = TunnelWandTheme.extendedColors

    val (containerColor, contentColor, icon) = when (type) {
        TwToastType.Success -> Triple(ext.success, MaterialTheme.colorScheme.onPrimary, TwIcons.CheckCircle)
        TwToastType.Error -> Triple(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, TwIcons.Error)
        TwToastType.Warning -> Triple(ext.warning, MaterialTheme.colorScheme.onPrimary, TwIcons.Warning)
        TwToastType.Info -> Triple(ext.info, MaterialTheme.colorScheme.onPrimary, TwIcons.Info)
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = TwSpacing.md),
            shape = MaterialTheme.shapes.small,
            color = containerColor,
            contentColor = contentColor,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.sm),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = contentColor,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    modifier = Modifier.weight(1f),
                )
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                        )
                    }
                }
                if (onDismiss != null) {
                    TwIconButton(
                        icon = TwIcons.Close,
                        contentDescription = "Dismiss",
                        onClick = onDismiss,
                        tint = contentColor,
                    )
                }
            }
        }
    }
}
