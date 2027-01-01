package com.tunnelwand.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.icon.TwIcons

enum class TwChipVariant { Filled, Outlined, Subtle, Filter }

/**
 * Unified chip component. Use [variant] to select the visual style.
 *
 * For [TwChipVariant.Filter], pass [selected] and [onSelectedChange].
 * For other variants, pass [onClick].
 */
@Composable
fun TwChip(
    label: String,
    modifier: Modifier = Modifier,
    variant: TwChipVariant = TwChipVariant.Filled,
    leadingIcon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
    onSelectedChange: ((Boolean) -> Unit)? = null,
) {
    when (variant) {
        TwChipVariant.Filled -> {
            AssistChip(
                onClick = onClick,
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                modifier = modifier,
                enabled = enabled,
                leadingIcon = leadingIcon?.let {
                    { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
                },
                shape = MaterialTheme.shapes.small,
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                border = null,
            )
        }

        TwChipVariant.Outlined -> {
            AssistChip(
                onClick = onClick,
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                modifier = modifier,
                enabled = enabled,
                leadingIcon = leadingIcon?.let {
                    { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
                },
                shape = MaterialTheme.shapes.small,
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }

        TwChipVariant.Subtle -> {
            AssistChip(
                onClick = onClick,
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                modifier = modifier,
                enabled = enabled,
                leadingIcon = leadingIcon?.let {
                    { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
                },
                shape = MaterialTheme.shapes.small,
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                border = null,
            )
        }

        TwChipVariant.Filter -> {
            FilterChip(
                selected = selected,
                onClick = { onSelectedChange?.invoke(!selected) ?: onClick() },
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                modifier = modifier,
                enabled = enabled,
                leadingIcon = if (selected) {
                    { Icon(TwIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    leadingIcon?.let {
                        { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    }
                },
                shape = MaterialTheme.shapes.small,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }
    }
}
