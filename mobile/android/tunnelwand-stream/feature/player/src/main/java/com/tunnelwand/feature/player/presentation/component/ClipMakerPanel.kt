package com.tunnelwand.feature.player.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.player.ClipMakerState
import com.tunnelwand.feature.player.R
import kotlin.math.roundToLong

/**
 * Inline clip-trim overlay shown on top of the playing video when the user
 * taps the ✂ icon in the player top bar. Reads marks from the VM rather than
 * navigating away — the user keeps the video playing while picking start/end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipMakerPanel(
    state: ClipMakerState,
    currentPositionMs: Long,
    durationMs: Long,
    onMarkStart: () -> Unit,
    onMarkEnd: () -> Unit,
    onRangeChange: (Long, Long) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f))
            .padding(TwSpacing.md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.clip_maker_title),
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onCancel) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    tint = Color.White,
                )
            }
        }

        Spacer(Modifier.height(TwSpacing.xs))

        // Range readout
        val start = state.startMs ?: currentPositionMs
        val end = state.endMs ?: (start + 1_000L)
        val duration = (end - start).takeIf { it > 0L }
        Text(
            text = if (duration != null) {
                stringResource(
                    R.string.clip_time_range_with_duration,
                    formatClipTime(start),
                    formatClipTime(end),
                    formatClipDurationSec(duration),
                )
            } else {
                stringResource(R.string.clip_time_range, formatClipTime(start), formatClipTime(end))
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )

        val timelineDurationMs = durationMs
            .takeIf { it > 0L }
            ?: maxOf(end, currentPositionMs, start + 1_000L)
        val valueRange = 0f..(timelineDurationMs / 1000f).coerceAtLeast(1f)
        val sliderStart = (start / 1000f).coerceIn(valueRange.start, valueRange.endInclusive)
        val sliderEnd = (end / 1000f).coerceIn(sliderStart, valueRange.endInclusive)

        RangeSlider(
            value = sliderStart..sliderEnd,
            onValueChange = { range ->
                onRangeChange(
                    (range.start * 1000f).roundToLong(),
                    (range.endInclusive * 1000f).roundToLong(),
                )
            },
            valueRange = valueRange,
            enabled = !state.isSaving,
        )

        Spacer(Modifier.height(TwSpacing.sm))

        // Mark buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(TwSpacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedButton(
                onClick = onMarkStart,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    Icons.Filled.FiberManualRecord,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.action_mark_start))
            }
            OutlinedButton(
                onClick = onMarkEnd,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    Icons.Filled.Stop,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.action_mark_end))
            }
        }

        Spacer(Modifier.height(TwSpacing.sm))

        // Save / status row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TwSpacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = onSave,
                enabled = !state.isSaving && state.startMs != null && state.endMs != null,
                modifier = Modifier.weight(1f),
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else if (state.savedClipId != null) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.size(6.dp))
                Text(
                    when {
                        state.savedClipId != null -> stringResource(R.string.clip_saved, state.savedClipId)
                        state.isSaving -> stringResource(R.string.clip_saving)
                        else -> stringResource(R.string.action_save_clip)
                    },
                )
            }
        }

        state.errorMessage?.let { msg ->
            Spacer(Modifier.height(TwSpacing.xs))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismissError) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_dismiss),
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

private fun formatClipTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatClipDurationSec(ms: Long): String {
    val sec = ms / 1000.0
    return if (sec >= 60.0) "%.1f min".format(sec / 60.0) else "%.1fs".format(sec)
}
