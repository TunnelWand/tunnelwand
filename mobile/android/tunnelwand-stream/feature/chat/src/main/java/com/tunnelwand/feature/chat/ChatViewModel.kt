package com.tunnelwand.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ChatRepository
import com.tunnelwand.core.model.ChatDevice
import com.tunnelwand.core.model.ChatMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatPreview(
    val id: String,
    val contactName: String,
    val lastMessage: String,
    val timestamp: String,
    val unreadCount: Int = 0,
)

/**
 * Delivery status of an outbound [Message]. Inbound messages (from the
 * remote device) are always [SENT]. Outbound messages start as [SENDING]
 * while the optimistic bubble is in flight, become [SENT] once the server
 * confirms it, or [FAILED] if the send errors out — in which case the
 * bubble stays visible (never silently removed) with a retry affordance.
 */
enum class MessageStatus {
    SENDING,
    SENT,
    FAILED,
}

data class Message(
    val id: String,
    val text: String,
    val isSent: Boolean,
    val timestamp: String,
    val status: MessageStatus = MessageStatus.SENT,
)

data class ChatListUiState(
    val isLoading: Boolean = false,
    val chats: List<ChatPreview> = emptyList(),
    val errorMessage: String? = null,
)

data class ChatConversationUiState(
    val chatId: String = "",
    val contactName: String = "",
    val messages: List<Message> = emptyList(),
    val inputText: String = "",
    val isSending: Boolean = false,
    val errorMessage: String? = null,
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ChatRepository,
) : ViewModel() {

    private val chatIdArg: String? = savedStateHandle["chatId"]

    private val _chatListState = MutableStateFlow(ChatListUiState())
    val chatListState: StateFlow<ChatListUiState> = _chatListState.asStateFlow()

    private val _conversationState = MutableStateFlow(
        ChatConversationUiState(chatId = chatIdArg.orEmpty()),
    )
    val conversationState: StateFlow<ChatConversationUiState> = _conversationState.asStateFlow()

    init {
        refreshDevices()
        chatIdArg?.let { loadMessages(it) }
    }

    fun refreshDevices() {
        _chatListState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.listDevices()) {
                is Result.Success -> _chatListState.update {
                    it.copy(
                        isLoading = false,
                        chats = result.data.map(::toPreview),
                        errorMessage = null,
                    )
                }
                is Result.Error -> _chatListState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = result.message ?: "Failed to load chats",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun loadMessages(chatId: String) {
        _conversationState.update { it.copy(chatId = chatId) }
        viewModelScope.launch {
            when (val result = repository.getMessages(chatId)) {
                is Result.Success -> {
                    val first = result.data.firstOrNull()
                    val contactName = first?.deviceName
                        ?: _chatListState.value.chats.find { it.id == chatId }?.contactName
                        ?: ""
                    _conversationState.update {
                        it.copy(
                            contactName = contactName,
                            messages = result.data.map(::toMessage),
                            errorMessage = null,
                        )
                    }
                }
                is Result.Error -> _conversationState.update {
                    it.copy(errorMessage = result.message ?: "Failed to load messages")
                }
                Result.Loading -> Unit
            }
        }
    }

    fun updateInput(text: String) {
        _conversationState.update { it.copy(inputText = text) }
    }

    fun sendMessage() {
        val state = _conversationState.value
        val text = state.inputText.trim()
        if (text.isBlank() || state.chatId.isBlank()) return

        val optimistic = Message(
            id = "tmp-${System.currentTimeMillis()}",
            text = text,
            isSent = true,
            timestamp = "Now",
            status = MessageStatus.SENDING,
        )
        _conversationState.update {
            it.copy(
                messages = it.messages + optimistic,
                inputText = "",
                isSending = true,
            )
        }
        dispatchSend(optimistic)
    }

    /**
     * Re-attempts sending a [message] that previously ended up [MessageStatus.FAILED].
     * The bubble is kept in place (same id) and flipped back to [MessageStatus.SENDING]
     * rather than creating a new optimistic entry, so it doesn't jump position in the list.
     */
    fun retrySendMessage(message: Message) {
        if (message.status != MessageStatus.FAILED) return
        _conversationState.update { current ->
            current.copy(
                isSending = true,
                messages = current.messages.map { m ->
                    if (m.id == message.id) m.copy(status = MessageStatus.SENDING) else m
                },
            )
        }
        dispatchSend(message)
    }

    /** Shared send/retry path: posts [message]'s text and reconciles the matching bubble. */
    private fun dispatchSend(message: Message) {
        val state = _conversationState.value
        viewModelScope.launch {
            val deviceName = state.contactName.ifBlank { state.chatId }
            when (val result = repository.sendMessage(state.chatId, deviceName, message.text)) {
                is Result.Success -> _conversationState.update { current ->
                    current.copy(
                        isSending = false,
                        messages = current.messages.map { m ->
                            if (m.id == message.id) toMessage(result.data) else m
                        },
                    )
                }
                is Result.Error -> _conversationState.update { current ->
                    current.copy(
                        isSending = false,
                        // Keep the bubble visible — mark it failed instead of removing it,
                        // so the user can see and retry the exact message that didn't send.
                        messages = current.messages.map { m ->
                            if (m.id == message.id) m.copy(status = MessageStatus.FAILED) else m
                        },
                        errorMessage = result.message ?: "Failed to send message",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun dismissError() {
        _conversationState.update { it.copy(errorMessage = null) }
        _chatListState.update { it.copy(errorMessage = null) }
    }

    private fun toPreview(d: ChatDevice): ChatPreview = ChatPreview(
        id = d.deviceId,
        contactName = d.deviceName,
        lastMessage = d.lastMessage.orEmpty(),
        timestamp = if (d.isOnline) "Online" else "",
        unreadCount = d.unreadCount.toInt(),
    )

    private fun toMessage(m: ChatMessage): Message = Message(
        id = m.id.toString(),
        text = m.content,
        isSent = m.direction.equals("outbound", ignoreCase = true),
        timestamp = m.createdAt,
    )
}
