package com.tunnelwand.feature.files.presentation.component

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
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.FileEntry

@Composable
fun FolderListItem(
    entry: FileEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    itemCount: String = "",
) {
    val ext = TunnelWandTheme.extendedColors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = TwIcons.Folder,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(TwSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (itemCount.isNotBlank()) {
                Text(
                    text = itemCount,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textMedium,
                )
            }
        }
        Icon(
            imageVector = TwIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = ext.textMedium,
        )
    }
}
