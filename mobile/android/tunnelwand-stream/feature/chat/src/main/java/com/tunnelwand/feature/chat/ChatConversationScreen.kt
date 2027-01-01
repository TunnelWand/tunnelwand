package com.tunnelwand.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwTextField
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwSpacing

@Composable
fun ChatConversationScreen(
    onBack: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.conversationState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Sending keeps the conversation on-screen and clears the input, but the
    // text field previously kept keyboard focus. While the IME stayed open,
    // the outer nav Scaffold's safeDrawing content padding (which reserves
    // space for the IME) squeezed this screen's TopAppBar down to zero
    // height, making the Back button an unhittable no-op until the keyboard
    // was dismissed some other way. Explicitly releasing focus and hiding
    // the keyboard right when a send is dispatched keeps the app bar sized
    // normally so Back stays tappable immediately after Send.
    fun sendAndDismissKeyboard() {
        viewModel.sendMessage()
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = state.contactName,
                showBackButton = true,
                onBack = onBack,
                actions = {
                    // Small avatar in the app bar
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(TwSpacing.sm))
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            // Messages
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = TwSpacing.md),
                verticalArrangement = Arrangement.spacedBy(TwSpacing.xs),
                reverseLayout = false,
            ) {
                items(state.messages, key = { it.id }) { message ->
                    MessageBubble(
                        message = message,
                        onRetry = { viewModel.retrySendMessage(message) },
                    )
                }
            }

            // Input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = TwSpacing.sm, vertical = TwSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TwTextField(
                    value = state.inputText,
                    onValueChange = viewModel::updateInput,
                    placeholder = stringResource(R.string.placeholder_type_message),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { sendAndDismissKeyboard() }) {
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

@Composable
private fun MessageBubble(message: Message, onRetry: () -> Unit) {
    val ext = TunnelWandTheme.extendedColors
    val failed = message.status == MessageStatus.FAILED

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isSent) Alignment.End else Alignment.Start,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 12.dp,
                        topEnd = 12.dp,
                        bottomStart = if (message.isSent) 12.dp else 4.dp,
                        bottomEnd = if (message.isSent) 4.dp else 12.dp,
                    ),
                )
                .background(
                    when {
                        failed -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                        message.isSent -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surface
                    },
                )
                .padding(horizontal = TwSpacing.sm, vertical = TwSpacing.xs),
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (message.isSent && !failed) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        if (failed) {
            // Compact, tappable inline indicator — not a banner/snackbar — so the
            // failure and its retry affordance stay attached to the specific bubble.
            Row(
                modifier = Modifier
                    .clickable(onClick = onRetry)
                    .padding(horizontal = TwSpacing.xxxs, vertical = TwSpacing.xxxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TwSpacing.xxxs),
            ) {
                Icon(
                    imageVector = TwIcons.Error,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = stringResource(R.string.label_failed_to_send_tap_retry),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            Text(
                text = message.timestamp,
                style = MaterialTheme.typography.labelSmall,
                color = ext.textDisabled,
                modifier = Modifier.padding(horizontal = TwSpacing.xxxs, vertical = TwSpacing.xxxs),
            )
        }
    }
}
