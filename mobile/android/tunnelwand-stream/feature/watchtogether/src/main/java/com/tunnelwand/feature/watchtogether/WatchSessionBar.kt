package com.tunnelwand.feature.watchtogether

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TwSpacing

/**
 * App-wide indicator for the Watch Together room this device is in.
 *
 * Deliberately shows the *active room* rather than offering to start one:
 * starting a session is rare and belongs on a video, while being in a room is
 * ongoing state that every screen needs to surface. Tapping it returns to the
 * room, which is how a user gets back after wandering off to pick a video.
 *
 * Renders nothing when there is no active session, so callers can mount it
 * unconditionally.
 */
@Composable
fun WatchSessionBar(
    onOpenSession: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WatchSessionBarViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sessionId = state.sessionId ?: return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("watch_session_bar"),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier
                .clickable { onOpenSession(sessionId) }
                .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = TwIcons.Record,
                contentDescription = null,
                modifier = Modifier.size(TwSpacing.sm),
                tint = MaterialTheme.colorScheme.primary,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = TwSpacing.sm),
            ) {
                Text(
                    // An idle room is waiting, not broken — say so rather than
                    // showing a blank title.
                    text = if (state.isIdle) stringResource(R.string.badge_waiting_for_video) else state.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.inviteCode.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.label_code_with_value, state.inviteCode),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            Icon(
                imageVector = Icons.Filled.People,
                contentDescription = stringResource(R.string.content_desc_participants),
                modifier = Modifier.size(TwSpacing.md),
            )
            Text(
                text = state.participantCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = TwSpacing.xxxs),
            )
        }
    }
}
