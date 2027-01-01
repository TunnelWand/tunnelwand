package com.tunnelwand.feature.watchtogether

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import com.tunnelwand.core.designsystem.component.TwOutlinedButton
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwAlertBanner
import com.tunnelwand.core.designsystem.component.TwAlertType
import com.tunnelwand.core.designsystem.component.TwBadge
import com.tunnelwand.core.designsystem.component.TwBadgeVariant
import com.tunnelwand.core.designsystem.component.TwButtonFull
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwSwitch
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun WatchTogetherActiveScreen(
    sessionId: String,
    onBack: () -> Unit,
    onLeave: () -> Unit,
    onPlayVideo: (String) -> Unit = {},
    onChooseVideo: () -> Unit = {},
    viewModel: WatchTogetherViewModel = hiltViewModel(),
) {
    val activeState by viewModel.activeState.collectAsStateWithLifecycle()
    val ext = TunnelWandTheme.extendedColors
    val context = LocalContext.current

    val hasVideo = activeState.videoPath.isNotBlank()
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(sessionId) {
        viewModel.loadActiveSession(sessionId)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.watch_together),
                showBackButton = true,
                onBack = onBack,
                // Kept distinct from Back on purpose: Back leaves the SCREEN
                // while staying in the session (that is how "Choose something
                // to watch" works), whereas this leaves the SESSION.
                actions = {
                    TextButton(
                        onClick = {
                            viewModel.leaveSession()
                            onLeave()
                        },
                        modifier = Modifier.testTag("watchtogether-leave-btn"),
                    ) {
                        Text(
                            text = stringResource(R.string.action_leave),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            activeState.errorMessage?.let { message ->
                TwAlertBanner(
                    message = message,
                    type = TwAlertType.Error,
                    modifier = Modifier.padding(TwSpacing.md),
                )
            }

            // Two tabs: session details vs chat. Previously both stacked in
            // one column, which left the chat header stranded above ~half a
            // screen of empty space on a session that had no messages yet.
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.tab_now_playing)) },
                    modifier = Modifier.testTag("watchtogether-tab-nowplaying"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.tab_chat)) },
                    modifier = Modifier.testTag("watchtogether-tab-chat"),
                )
            }

            if (selectedTab == 0) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (hasVideo) {
                        // Real content — show it, and make it open the player.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onPlayVideo(activeState.videoPath) }
                                .padding(TwSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 80.dp, height = 45.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = TwIcons.Play,
                                    contentDescription = null,
                                    tint = ext.textDisabled,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(Modifier.width(TwSpacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeState.videoTitle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                TwBadge(
                                    label = activeState.syncStatus,
                                    variant = TwBadgeVariant.Success,
                                )
                            }
                        }
                    } else {
                        // Nothing attached yet. The job of this screen is to get
                        // people IN, so the invite code is the hero rather than a
                        // grey placeholder thumbnail and a green "Live" badge that
                        // claims something is playing when nothing is.
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(TwSpacing.md),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            TwBadge(
                                label = stringResource(R.string.badge_waiting_for_video),
                                variant = TwBadgeVariant.Warning,
                            )
                            Spacer(Modifier.height(TwSpacing.md))
                            Text(
                                text = stringResource(R.string.label_share_this_code),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.textMedium,
                            )
                            Spacer(Modifier.height(TwSpacing.xs))
                            Text(
                                text = activeState.inviteCode.ifBlank {
                                    stringResource(R.string.label_no_code_placeholder)
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = activeState.inviteCode.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(activeState.inviteCode))
                                        Toast
                                            .makeText(
                                                context,
                                                context.getString(R.string.toast_invite_code_copied),
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                    }
                                    .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs)
                                    .testTag("watchtogether-invite-code"),
                            )
                            Spacer(Modifier.height(TwSpacing.xxxs))
                            Text(
                                text = stringResource(R.string.label_tap_to_copy),
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textDisabled,
                            )
                        }
                    }

                    // Picking a video repoints the session server-side, which
                    // is host-only (POST .../video returns 403 for anyone
                    // else) — so only the host gets the button. Without this
                    // gate a participant could walk to the library, pick a
                    // video, and land in a player quietly out of sync with
                    // the room it was supposed to attach to.
                    if (activeState.isHost) {
                        TwButtonFull(
                            text = stringResource(
                                if (hasVideo) R.string.action_change_video else R.string.action_choose_something_to_watch,
                            ),
                            onClick = onChooseVideo,
                            leadingIcon = TwIcons.Play,
                            modifier = Modifier
                                .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm)
                                .testTag("watchtogether-choose-video-btn"),
                        )
                    } else if (!hasVideo) {
                        Text(
                            text = stringResource(R.string.label_waiting_for_host),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textMedium,
                            modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm),
                        )
                    }

                    if (activeState.inviteCode.isNotBlank()) {
                        val shareInviteLabel = stringResource(R.string.action_share_invite)
                        TwOutlinedButton(
                            text = shareInviteLabel,
                            onClick = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        context.getString(R.string.share_invite_text, activeState.inviteCode),
                                    )
                                }
                                context.startActivity(Intent.createChooser(share, shareInviteLabel))
                            },
                            leadingIcon = TwIcons.Share,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = TwSpacing.md)
                                .testTag("watchtogether-share-invite-btn"),
                        )
                    }

                    // Grouped under a header instead of floating between the
                    // actions and the participant list belonging to nothing.
                    if (activeState.isHost) {
                        Spacer(Modifier.height(TwSpacing.sm))
                        TwSectionHeader(title = stringResource(R.string.section_session_settings))
                        TwSwitch(
                            checked = activeState.hostOnlyControl,
                            onCheckedChange = viewModel::setSessionHostOnlyControl,
                            label = stringResource(R.string.toggle_host_only_control),
                            modifier = Modifier
                                .padding(horizontal = TwSpacing.md, vertical = TwSpacing.sm)
                                .testTag("watchtogether-host-only-toggle"),
                        )
                    }

                    TwSectionHeader(
                        title = stringResource(R.string.section_participants, activeState.participants.size),
                    )

                    activeState.participants.forEach { participant ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = TwSpacing.md, vertical = TwSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(TwSpacing.sm))
                            Text(
                                text = participant.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (participant.isHost) {
                                TwBadge(label = stringResource(R.string.badge_host), variant = TwBadgeVariant.Info)
                            }
                        }
                    }
                    Spacer(Modifier.height(TwSpacing.md))
                }
            } else {
            if (activeState.messages.isEmpty()) {
                // Otherwise this tab is a blank void above the composer.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(TwSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.empty_messages_title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = ext.textMedium,
                    )
                    Spacer(Modifier.height(TwSpacing.xxxs))
                    Text(
                        text = stringResource(R.string.empty_messages_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textDisabled,
                    )
                }
            } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = TwSpacing.md),
                verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
            ) {
                items(activeState.messages, key = { it.id }) { message ->
                    // Your own messages sit right with a tinted bubble, other
                    // people's sit left — matching feature/chat and every
                    // messaging app. Previously every message rendered
                    // identically, so you couldn't tell yours apart at a glance.
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (message.isMine) Alignment.End else Alignment.Start,
                    ) {
                        // Your own name adds nothing — you know it's you.
                        if (!message.isMine) {
                            Text(
                                text = message.senderName,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textMedium,
                            )
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 280.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (message.isMine) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                    )
                                    .padding(horizontal = TwSpacing.sm, vertical = TwSpacing.xs),
                            ) {
                                Text(
                                    text = message.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (message.isMine) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                            Spacer(Modifier.width(TwSpacing.xxxs))
                            Text(
                                text = message.timestamp,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textDisabled,
                            )
                        }
                    }
                }
            }

            }

            // Input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(TwSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TwTextField(
                    value = activeState.messageInput,
                    onValueChange = viewModel::updateMessageInput,
                    placeholder = stringResource(R.string.placeholder_type_message),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(TwSpacing.xs))
                IconButton(onClick = {
                    viewModel.sendMessage()
                    // Release focus and drop the IME, exactly as
                    // ChatConversationScreen does. Leaving the keyboard up
                    // keeps the Scaffold's IME inset applied, which squeezes
                    // the content above it (tracked bug #25 — elements measured
                    // to bounds [0,0][0,0] and became untappable/invisible).
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }) {
                    Icon(
                        imageVector = Icons.Filled.Send,
                        contentDescription = stringResource(R.string.action_send),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            }
        }
    }
}
