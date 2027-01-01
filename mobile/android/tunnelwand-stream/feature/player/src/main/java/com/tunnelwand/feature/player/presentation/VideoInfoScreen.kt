package com.tunnelwand.feature.player.presentation

import com.tunnelwand.core.domain.rule.SharedPath
import com.tunnelwand.feature.player.DisplayPathViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwButtonFull
import com.tunnelwand.core.designsystem.component.TwCard
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R
import com.tunnelwand.feature.player.presentation.component.ChapterItem
import com.tunnelwand.feature.player.presentation.component.formatTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoInfoScreen(
    videoPath: String,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
    displayPathViewModel: DisplayPathViewModel = hiltViewModel(),
) {
    val displayPath by displayPathViewModel.path.collectAsStateWithLifecycle()
    val videoInfo by viewModel.videoInfo.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val ext = TunnelWandTheme.extendedColors

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.video_info),
                showBackButton = true,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState()),
        ) {
            // Video thumbnail preview area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = TwIcons.Play,
                    contentDescription = null,
                    tint = ext.textDisabled,
                    modifier = Modifier.size(48.dp),
                )
            }

            Spacer(Modifier.height(TwSpacing.md))

            // Video title and path
            Column(modifier = Modifier.padding(horizontal = TwSpacing.md)) {
                Text(
                    text = videoInfo?.name ?: SharedPath.name(videoPath),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(TwSpacing.xxxs))
                Text(
                    text = displayPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textMedium,
                )
            }

            Spacer(Modifier.height(TwSpacing.lg))

            // Info cards grid
            val unknownValue = stringResource(R.string.value_unknown)
            FlowRow(
                modifier = Modifier.padding(horizontal = TwSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                maxItemsInEachRow = 3,
            ) {
                InfoCard(
                    label = stringResource(R.string.label_duration),
                    value = formatTime(videoInfo?.duration ?: 0L),
                    modifier = Modifier.weight(1f),
                )
                InfoCard(
                    label = stringResource(R.string.label_size),
                    value = formatFileSize(videoInfo?.size ?: 0L, unknownValue),
                    modifier = Modifier.weight(1f),
                )
                InfoCard(
                    label = stringResource(R.string.label_resolution),
                    value = videoInfo?.resolution?.ifEmpty { unknownValue } ?: unknownValue,
                    modifier = Modifier.weight(1f),
                )
                InfoCard(
                    label = stringResource(R.string.label_codec),
                    value = videoInfo?.codec?.ifEmpty { unknownValue } ?: unknownValue,
                    modifier = Modifier.weight(1f),
                )
                InfoCard(
                    label = stringResource(R.string.label_bitrate),
                    value = stringResource(R.string.value_not_available),
                    modifier = Modifier.weight(1f),
                )
                InfoCard(
                    label = stringResource(R.string.label_frame_rate),
                    value = stringResource(R.string.value_not_available),
                    modifier = Modifier.weight(1f),
                )
            }

            // Chapters section
            if (chapters.isNotEmpty()) {
                Spacer(Modifier.height(TwSpacing.xl))
                TwSectionHeader(title = stringResource(R.string.chapters))
                chapters.forEachIndexed { index, chapter ->
                    ChapterItem(
                        chapter = chapter,
                        index = index,
                        isActive = false,
                        onClick = { /* no-op in info screen */ },
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xl))

            // Play button
            TwButtonFull(
                text = stringResource(R.string.action_play),
                onClick = onPlay,
                leadingIcon = TwIcons.Play,
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            )

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}

@Composable
private fun InfoCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val ext = TunnelWandTheme.extendedColors

    TwCard(
        modifier = modifier,
        outlined = true,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ext.textMedium,
        )
        Spacer(Modifier.height(TwSpacing.xxxs))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatFileSize(bytes: Long, unknown: String): String {
    if (bytes <= 0) return unknown
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
    return "%.1f %s".format(bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}
