package com.tunnelwand.feature.player.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tunnelwand.core.designsystem.component.TwButton
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.player.R

/**
 * Compact in-player overlay shown when ExoPlayer reports a playback failure
 * (corrupt/unsupported file, decode error, or a dropped network stream).
 * Deliberately NOT a full-screen error state (see ConnectionErrorScreen for
 * that pattern) — the player surface stays mounted underneath so the user
 * can still back out without waiting for a screen transition.
 */
@Composable
fun PlayerErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.85f))
            .padding(TwSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = TwIcons.Error,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(TwSpacing.sm))

        Text(
            text = stringResource(R.string.error_playback_failed_title),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(TwSpacing.xxxs))

        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(TwSpacing.md))

        Row(
            horizontalArrangement = Arrangement.spacedBy(TwSpacing.sm),
        ) {
            TwOutlinedButton(text = stringResource(R.string.action_back), onClick = onDismiss)
            TwButton(text = stringResource(R.string.action_retry), onClick = onRetry, leadingIcon = TwIcons.Refresh)
        }
    }
}
