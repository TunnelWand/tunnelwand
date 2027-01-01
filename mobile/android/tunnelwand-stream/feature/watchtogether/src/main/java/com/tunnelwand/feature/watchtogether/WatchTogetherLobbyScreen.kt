package com.tunnelwand.feature.watchtogether

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwAlertBanner
import com.tunnelwand.core.designsystem.component.TwAlertType
import com.tunnelwand.core.designsystem.component.TwButton
import com.tunnelwand.core.designsystem.component.TwButtonFull
import com.tunnelwand.core.designsystem.component.TwCard
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwListItem
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun WatchTogetherLobbyScreen(
    onBack: () -> Unit,
    onJoinSession: (String) -> Unit,
    viewModel: WatchTogetherViewModel = hiltViewModel(),
) {
    val lobbyState by viewModel.lobbyState.collectAsStateWithLifecycle()

    // Re-fetch "Active Sessions Nearby" every time this screen enters
    // composition — including when navigating back from the Active screen
    // after Leave. hiltViewModel() here is scoped to this route's surviving
    // NavBackStackEntry, so the same ViewModel instance is reused on
    // nav-back; without this, a session ended via Leave lingered in the list
    // and tapping it failed with "Session not found or not live" (tracked
    // bug #20). LaunchedEffect(Unit) fires on every fresh composition of
    // this composable, which Navigation-Compose triggers on each visit to
    // this destination even though the underlying ViewModel is unchanged.
    LaunchedEffect(Unit) {
        viewModel.refreshLobby()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is WatchTogetherEvent.NavigateToSession -> onJoinSession(event.sessionId)
            }
        }
    }

    Scaffold(
        modifier = Modifier.navigationBarsPadding(),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.watch_together),
                showBackButton = true,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TwSpacing.md),
        ) {
            Spacer(Modifier.height(TwSpacing.xl))

            lobbyState.errorMessage?.let { message ->
                TwAlertBanner(
                    message = message,
                    type = TwAlertType.Error,
                    onDismiss = viewModel::clearLobbyError,
                )
                Spacer(Modifier.height(TwSpacing.md))
            }

            // Create session card
            TwCard {
                Text(
                    text = stringResource(R.string.label_start_a_session),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(TwSpacing.xs))
                Text(
                    text = stringResource(R.string.desc_create_room),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TunnelWandTheme.extendedColors.textMedium,
                )
                Spacer(Modifier.height(TwSpacing.md))
                TwTextField(
                    value = lobbyState.sessionName,
                    onValueChange = viewModel::setSessionName,
                    placeholder = stringResource(R.string.placeholder_session_name),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watchtogether-session-name-input"),
                )
                // "Only I can control playback" used to live here — a
                // power-user decision asked before the host has any context.
                // It now sits on the session screen, where it can be changed
                // at any time.
                Spacer(Modifier.height(TwSpacing.md))
                TwButtonFull(
                    text = stringResource(R.string.action_start_watching_together),
                    onClick = viewModel::createSession,
                    enabled = !lobbyState.isLoading,
                    leadingIcon = TwIcons.Play,
                )
            }

            Spacer(Modifier.height(TwSpacing.xxxl))

            // OR divider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                TwDivider(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.divider_or),
                    style = MaterialTheme.typography.labelMedium,
                    color = TunnelWandTheme.extendedColors.textMedium,
                    modifier = Modifier.padding(horizontal = TwSpacing.md),
                )
                TwDivider(modifier = Modifier.weight(1f))
            }

            Spacer(Modifier.height(TwSpacing.xxxl))

            // Join section
            Text(
                text = stringResource(R.string.label_join_a_session),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(TwSpacing.sm))

            // Same-LAN room discovery: rooms already open on this paired
            // server are listed first, one tap away, ahead of the manual
            // code field below — reading a code off one device and typing it
            // into another used to be the only way in even though both are
            // usually on the same LAN already. A tap only completes
            // instantly for a session this device is already part of (one it
            // created, or previously joined): the server blanks
            // `invite_code` for every other row as a deliberate
            // authorization boundary (architecture.md's "Session membership
            // is an authorization boundary" — there is no join-by-session-id
            // endpoint), so `joinListedSession` falls back to pointing the
            // user at the code field instead of silently failing. Making a
            // stranger's room truly one-tap joinable needs a backend change
            // (e.g. a join-by-session-id or request-to-join endpoint) that
            // does not exist yet — tracked as a follow-up, not invented here.
            if (lobbyState.activeSessions.isNotEmpty()) {
                TwSectionHeader(title = stringResource(R.string.section_active_sessions_nearby))
                Spacer(Modifier.height(TwSpacing.xs))

                lobbyState.activeSessions.forEach { session ->
                    TwListItem(
                        title = session.title,
                        subtitle = stringResource(
                            R.string.label_session_participants,
                            session.subtitle,
                            session.participantCount,
                        ),
                        leadingIcon = Icons.Filled.People,
                        onClick = { viewModel.joinListedSession(session) },
                    )
                }
                Spacer(Modifier.height(TwSpacing.md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    TwDivider(modifier = Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.divider_or_enter_code),
                        style = MaterialTheme.typography.labelMedium,
                        color = TunnelWandTheme.extendedColors.textMedium,
                        modifier = Modifier.padding(horizontal = TwSpacing.md),
                    )
                    TwDivider(modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(TwSpacing.md))
            }

            // Manual code entry — the fallback for a room that either isn't
            // listed above (a different paired server, or not yet reflected
            // by the last refresh) or is someone else's and needs its code.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                TwTextField(
                    value = lobbyState.sessionCode,
                    onValueChange = viewModel::updateSessionCode,
                    placeholder = stringResource(R.string.placeholder_enter_session_code),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(TwSpacing.sm))
                TwButton(
                    text = stringResource(R.string.action_join),
                    onClick = { viewModel.joinSession() },
                    enabled = lobbyState.sessionCode.isNotBlank() && !lobbyState.isLoading,
                )
            }

            Spacer(Modifier.height(TwSpacing.xxxl))

            if (lobbyState.linkedDevices.isNotEmpty()) {
                Spacer(Modifier.height(TwSpacing.xxxl))
                TwSectionHeader(title = stringResource(R.string.section_online_now))
                Spacer(Modifier.height(TwSpacing.xs))

                lobbyState.linkedDevices.forEach { device ->
                    // Everything listed here is online and is not this device,
                    // so the status/"This device" labels carried no signal.
                    val network = device.ipAddress?.takeIf { it.isNotBlank() }
                    TwListItem(
                        title = device.name,
                        subtitle = network ?: stringResource(R.string.label_online),
                        leadingIcon = TwIcons.Wifi,
                        showChevron = false,
                        onClick = null,
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}
