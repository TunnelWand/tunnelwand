package com.tunnelwand.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

// ── Default List Item ───────────────────────────────────────────────────────

@Composable
fun TwListItem(
    title: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    showChevron: Boolean = true,
    trailingContent: @Composable (() -> Unit)? = null,
) {
    val ext = TunnelWandTheme.extendedColors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = ext.textMedium,
            )
            Spacer(Modifier.width(TwSpacing.md))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textMedium,
                )
            }
        }

        if (trailingContent != null) {
            Spacer(Modifier.width(TwSpacing.xs))
            trailingContent()
        } else if (showChevron) {
            Icon(
                imageVector = TwIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = ext.textMedium,
            )
        }
    }
}

// ── List Item with Toggle ───────────────────────────────────────────────────

@Composable
fun TwListItemToggle(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    TwListItem(
        title = title,
        subtitle = subtitle,
        leadingIcon = leadingIcon,
        showChevron = false,
        onClick = { if (enabled) onCheckedChange(!checked) },
        modifier = modifier,
        trailingContent = {
            TwSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        },
    )
}

// ── List Item with Value ────────────────────────────────────────────────────

@Composable
fun TwListItemValue(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
) {
    val ext = TunnelWandTheme.extendedColors

    TwListItem(
        title = title,
        subtitle = subtitle,
        leadingIcon = leadingIcon,
        showChevron = false,
        onClick = onClick,
        modifier = modifier,
        trailingContent = {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = ext.textMedium,
            )
            Spacer(Modifier.width(TwSpacing.xxxs))
            Icon(
                imageVector = TwIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = ext.textMedium,
            )
        },
    )
}
