package com.tunnelwand.feature.player.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwChip
import com.tunnelwand.core.designsystem.component.TwChipVariant
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwListItemToggle
import com.tunnelwand.core.designsystem.component.TwListItemValue
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.player.AspectRatio
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaybackSettingsScreen(
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val aspectRatio by viewModel.aspectRatio.collectAsStateWithLifecycle()
    val autoPlayNext by viewModel.autoPlayNext.collectAsStateWithLifecycle()
    val rememberPosition by viewModel.rememberPosition.collectAsStateWithLifecycle()
    val hardwareDecoding by viewModel.hardwareDecoding.collectAsStateWithLifecycle()

    val speedOptions = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.playback_title),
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
            // ── Speed control ──────────────────────────────────────────────
            TwSectionHeader(title = stringResource(R.string.label_speed))

            FlowRow(
                modifier = Modifier.padding(horizontal = TwSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
            ) {
                speedOptions.forEach { speed ->
                    TwChip(
                        label = "${speed}x",
                        variant = TwChipVariant.Filter,
                        selected = playbackSpeed == speed,
                        onSelectedChange = { viewModel.setPlaybackSpeed(speed) },
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.lg))

            // ── Aspect ratio ───────────────────────────────────────────────
            TwSectionHeader(title = stringResource(R.string.aspect_ratio))

            FlowRow(
                modifier = Modifier.padding(horizontal = TwSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
            ) {
                AspectRatio.entries.forEach { ratio ->
                    TwChip(
                        label = ratio.label,
                        variant = TwChipVariant.Filter,
                        selected = aspectRatio == ratio,
                        onSelectedChange = { viewModel.setAspectRatio(ratio) },
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.lg))
            TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))
            Spacer(Modifier.height(TwSpacing.xs))

            // ── Toggle settings ────────────────────────────────────────────
            TwListItemToggle(
                title = stringResource(R.string.toggle_autoplay_next_title),
                subtitle = stringResource(R.string.toggle_autoplay_next_subtitle),
                checked = autoPlayNext,
                onCheckedChange = { viewModel.toggleAutoPlayNext() },
            )

            TwListItemToggle(
                title = stringResource(R.string.toggle_remember_position_title),
                subtitle = stringResource(R.string.toggle_remember_position_subtitle),
                checked = rememberPosition,
                onCheckedChange = { viewModel.toggleRememberPosition() },
            )

            TwListItemToggle(
                title = stringResource(R.string.toggle_hardware_decoding_title),
                subtitle = stringResource(R.string.toggle_hardware_decoding_subtitle),
                checked = hardwareDecoding,
                onCheckedChange = { viewModel.toggleHardwareDecoding() },
            )

            Spacer(Modifier.height(TwSpacing.xs))
            TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))
            Spacer(Modifier.height(TwSpacing.xs))

            // ── Quality ────────────────────────────────────────────────────
            TwListItemValue(
                title = stringResource(R.string.label_quality),
                value = stringResource(R.string.value_auto),
                onClick = { /* quality selection */ },
            )

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}
