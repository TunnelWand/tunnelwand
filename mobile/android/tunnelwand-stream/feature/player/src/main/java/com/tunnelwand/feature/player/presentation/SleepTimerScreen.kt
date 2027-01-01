package com.tunnelwand.feature.player.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwButton
import com.tunnelwand.core.designsystem.component.TwChip
import com.tunnelwand.core.designsystem.component.TwChipVariant
import com.tunnelwand.core.designsystem.component.TwDestructiveButton
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwListItem
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R
import com.tunnelwand.feature.player.presentation.component.formatTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerScreen(
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    val ext = TunnelWandTheme.extendedColors

    var selectedDurationMs by remember { mutableLongStateOf(30 * 60 * 1000L) } // 30 min default

    val presets = listOf(
        stringResource(R.string.preset_15_min) to 15 * 60 * 1000L,
        stringResource(R.string.preset_30_min) to 30 * 60 * 1000L,
        stringResource(R.string.preset_45_min) to 45 * 60 * 1000L,
        stringResource(R.string.preset_1_hr) to 60 * 60 * 1000L,
        stringResource(R.string.preset_2_hr) to 2 * 60 * 60 * 1000L,
    )

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.sleep_timer),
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
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(TwSpacing.xxxxl))

            // Timer display
            if (sleepTimerState.isActive) {
                // Active timer state
                Text(
                    text = formatTime(sleepTimerState.remainingMs),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Light,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(TwSpacing.xs))
                Text(
                    text = stringResource(R.string.label_remaining),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textMedium,
                )
            } else {
                // Inactive state
                Text(
                    text = formatTime(selectedDurationMs),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Light,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(TwSpacing.xs))
                Text(
                    text = stringResource(R.string.label_select_duration),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textMedium,
                )
            }

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Preset buttons
            FlowRow(
                modifier = Modifier.padding(horizontal = TwSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
            ) {
                presets.forEach { (label, durationMs) ->
                    TwChip(
                        label = label,
                        variant = TwChipVariant.Filter,
                        selected = !sleepTimerState.isActive && selectedDurationMs == durationMs,
                        enabled = !sleepTimerState.isActive,
                        onSelectedChange = { selectedDurationMs = durationMs },
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.lg))

            // End of current episode option
            TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))

            TwListItem(
                title = stringResource(R.string.end_of_episode_title),
                subtitle = stringResource(R.string.end_of_episode_subtitle),
                onClick = {
                    // Set timer to remaining video duration
                },
                showChevron = false,
            )

            TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Action buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TwSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.md),
            ) {
                if (sleepTimerState.isActive) {
                    TwDestructiveButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { viewModel.cancelSleepTimer() },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TwButton(
                        text = stringResource(R.string.action_start),
                        onClick = { viewModel.startSleepTimer(selectedDurationMs) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}
