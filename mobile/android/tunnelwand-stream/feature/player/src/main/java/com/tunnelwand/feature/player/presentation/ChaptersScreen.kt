package com.tunnelwand.feature.player.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwEmptyState
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R
import com.tunnelwand.feature.player.presentation.component.ChapterItem

@Composable
fun ChaptersScreen(
    videoPath: String,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val currentPosition by viewModel.currentPosition.collectAsStateWithLifecycle()
    val duration by viewModel.duration.collectAsStateWithLifecycle()
    val ext = TunnelWandTheme.extendedColors

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.chapters),
                showBackButton = true,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        if (chapters.isEmpty()) {
            TwEmptyState(
                icon = TwIcons.List,
                title = stringResource(R.string.empty_chapters_title),
                subtitle = stringResource(R.string.empty_chapters_subtitle),
                modifier = Modifier.padding(paddingValues),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                // Video preview area
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = TwIcons.Play,
                            contentDescription = null,
                            tint = ext.textDisabled,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }

                // Chapter progress bar
                item {
                    ChapterProgressBar(
                        chapters = chapters,
                        currentPositionMs = currentPosition,
                        durationMs = duration,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
                    )
                    Spacer(Modifier.height(TwSpacing.xs))
                }

                // Chapter list
                itemsIndexed(chapters, key = { index, _ -> index }) { index, chapter ->
                    val isActive = currentPosition in chapter.startTime..chapter.endTime
                    ChapterItem(
                        chapter = chapter,
                        index = index,
                        isActive = isActive,
                        onClick = { viewModel.seekToChapter(chapter) },
                    )
                }

                item { Spacer(Modifier.height(TwSpacing.xxxl)) }
            }
        }
    }
}

@Composable
private fun ChapterProgressBar(
    chapters: List<com.tunnelwand.core.model.Chapter>,
    currentPositionMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    val ext = TunnelWandTheme.extendedColors
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        ext.success,
        ext.info,
    )

    Row(
        modifier = modifier
            .height(4.dp)
            .fillMaxWidth(),
    ) {
        if (durationMs > 0) {
            chapters.forEachIndexed { index, chapter ->
                val weight = ((chapter.endTime - chapter.startTime).toFloat() / durationMs).coerceAtLeast(0.01f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .height(4.dp)
                        .padding(horizontal = 0.5.dp)
                        .background(
                            color = colors[index % colors.size],
                            shape = MaterialTheme.shapes.extraSmall,
                        ),
                )
            }
        }
    }
}
