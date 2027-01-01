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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwChip
import com.tunnelwand.core.designsystem.component.TwChipVariant
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwListItemToggle
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwSlider
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.domain.rule.EqualizerPresets
import com.tunnelwand.feature.player.EqualizerViewModel
import com.tunnelwand.feature.player.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(
    onBack: () -> Unit,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val equalizerState by viewModel.state.collectAsStateWithLifecycle()
    val ext = TunnelWandTheme.extendedColors

    val presets = listOf("Flat", "Bass Boost", "Treble Boost", "Vocal", "Rock", "Pop", "Jazz", "Classical")
    val bands = EqualizerPresets.BANDS

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.equalizer),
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
            // Enable toggle
            TwListItemToggle(
                title = stringResource(R.string.action_enable_equalizer),
                checked = equalizerState.enabled,
                onCheckedChange = { viewModel.toggleEnabled() },
            )

            Spacer(Modifier.height(TwSpacing.md))
            TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))
            Spacer(Modifier.height(TwSpacing.md))

            // ── Preset selector ────────────────────────────────────────────
            TwSectionHeader(title = stringResource(R.string.label_preset))

            FlowRow(
                modifier = Modifier.padding(horizontal = TwSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
            ) {
                presets.forEach { preset ->
                    TwChip(
                        label = preset,
                        variant = TwChipVariant.Filter,
                        selected = equalizerState.preset == preset,
                        enabled = equalizerState.enabled,
                        onSelectedChange = { viewModel.setPreset(preset) },
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xl))

            // ── Frequency band sliders ─────────────────────────────────────
            TwSectionHeader(title = stringResource(R.string.label_frequency_bands))

            // Vertical-style band sliders rendered as horizontal rows
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TwSpacing.md)
                    .height(200.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                bands.forEach { band ->
                    val value = equalizerState.bands[band] ?: 0f
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                        modifier = Modifier
                            .weight(1f)
                            .height(200.dp),
                    ) {
                        // dB label
                        Text(
                            text = "${if (value >= 0) "+" else ""}${value.toInt()}dB",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textMedium,
                        )

                        Spacer(Modifier.height(TwSpacing.xxxs))

                        // Vertical slider (rendered as rotated horizontal)
                        VerticalSlider(
                            value = value,
                            onValueChange = { viewModel.setBand(band, it) },
                            valueRange = -12f..12f,
                            enabled = equalizerState.enabled,
                            modifier = Modifier
                                .weight(1f)
                                .width(40.dp),
                        )

                        Spacer(Modifier.height(TwSpacing.xxxs))

                        // Frequency label
                        Text(
                            text = band,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textMedium,
                        )
                    }
                }
            }

            Spacer(Modifier.height(TwSpacing.xl))
            TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))
            Spacer(Modifier.height(TwSpacing.md))

            // ── Bass boost ─────────────────────────────────────────────────
            TwSlider(
                value = equalizerState.bassBoost,
                onValueChange = { viewModel.setBassBoost(it) },
                valueRange = 0f..1000f,
                label = stringResource(R.string.label_bass_boost),
                valueLabel = "${equalizerState.bassBoost.toInt()}",
                enabled = equalizerState.enabled,
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            )

            Spacer(Modifier.height(TwSpacing.md))

            // ── Virtualizer ────────────────────────────────────────────────
            TwSlider(
                value = equalizerState.virtualizer,
                onValueChange = { viewModel.setVirtualizer(it) },
                valueRange = 0f..1000f,
                label = stringResource(R.string.label_virtualizer),
                valueLabel = "${equalizerState.virtualizer.toInt()}",
                enabled = equalizerState.enabled,
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            )

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}

@Composable
private fun VerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    // Use a standard Slider with rotated layout approach
    // In Compose, we use a Column with a Slider for vertical feel
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        enabled = enabled,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            disabledActiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            disabledInactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        ),
    )
}
