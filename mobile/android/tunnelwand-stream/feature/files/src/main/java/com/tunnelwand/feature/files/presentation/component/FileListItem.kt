package com.tunnelwand.feature.files.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.common.formatDuration
import com.tunnelwand.core.common.formatFileSize
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.FileEntry
import com.tunnelwand.core.ui.ThumbnailImage
import com.tunnelwand.core.ui.fileIconForExtension
import com.tunnelwand.feature.files.R

@Composable
fun FileListItem(
    entry: FileEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isClickable: Boolean = true,
    /** Dims a row that can't be picked in Watch Together's picker. */
    isDimmed: Boolean = false,
    onDownload: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
) {
    val ext = TunnelWandTheme.extendedColors
    var menuExpanded by remember { mutableStateOf(false) }
    val contentAlpha = if (isDimmed) 0.5f else 1f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isClickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Thumbnail / icon placeholder, with a resume-progress bar along the
        // bottom edge when this entry has an in-progress watch position.
        // Sized explicitly (not just wrapping content): otherwise the
        // progress bar's fillMaxWidth() below resolves against this Row's
        // full remaining width instead of the 48dp thumbnail, squeezing the
        // title/meta Column that follows it down to almost nothing.
        Box(modifier = Modifier.size(48.dp).alpha(contentAlpha)) {
            if (entry.thumbnailUrl != null) {
                ThumbnailImage(
                    url = entry.thumbnailUrl,
                    contentDescription = entry.name,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = fileIconForExtension(entry.extension),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            entry.resumeProgress?.let { progress ->
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                )
            }
        }

        Spacer(Modifier.width(TwSpacing.md))

        Column(modifier = Modifier.weight(1f).alpha(contentAlpha)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            val meta = buildString {
                entry.durationMs?.takeIf { it > 0L }?.let { append(it.formatDuration()) }
                if (entry.size > 0) {
                    if (isNotEmpty()) append(" \u00B7 ")
                    append(entry.size.formatFileSize())
                }
                if (entry.mimeType.isNotBlank()) {
                    if (isNotEmpty()) append(" \u00B7 ")
                    append(entry.extension.uppercase())
                }
            }
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textMedium,
                )
            }
        }

        // 3-dot menu
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = TwIcons.MoreVert,
                    contentDescription = stringResource(R.string.content_desc_options),
                    modifier = Modifier.size(20.dp),
                    tint = ext.textMedium,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                if (onDownload != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_download)) },
                        onClick = {
                            menuExpanded = false
                            onDownload()
                        },
                        leadingIcon = {
                            Icon(TwIcons.Download, contentDescription = null)
                        },
                    )
                }
                if (onShare != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_share)) },
                        onClick = {
                            menuExpanded = false
                            onShare()
                        },
                        leadingIcon = {
                            Icon(TwIcons.Share, contentDescription = null)
                        },
                    )
                }
            }
        }
    }
}
