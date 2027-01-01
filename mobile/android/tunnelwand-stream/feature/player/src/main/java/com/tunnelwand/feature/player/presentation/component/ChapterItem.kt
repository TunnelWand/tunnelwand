package com.tunnelwand.feature.player.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Chapter
import com.tunnelwand.feature.player.R

@Composable
fun ChapterItem(
    chapter: Chapter,
    index: Int,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = TunnelWandTheme.extendedColors
    val bgColor = if (isActive) {
        ext.primaryAccent
    } else {
        MaterialTheme.colorScheme.surface
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Timestamp
        Text(
            text = formatTime(chapter.startTime),
            style = MaterialTheme.typography.labelMedium,
            color = if (isActive) {
                MaterialTheme.colorScheme.secondary
            } else {
                ext.textMedium
            },
        )

        Spacer(Modifier.width(TwSpacing.md))

        // Title and duration
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isActive) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            val durationMs = chapter.endTime - chapter.startTime
            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = ext.textMedium,
            )
        }

        // Chapter number
        Text(
            text = stringResource(R.string.chapter_number_label, index + 1),
            style = MaterialTheme.typography.labelSmall,
            color = ext.textDisabled,
        )
    }
}
