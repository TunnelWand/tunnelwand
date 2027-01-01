package com.tunnelwand.feature.chat

import androidx.lifecycle.SavedStateHandle
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ChatRepository
import com.tunnelwand.core.model.ChatDevice
import com.tunnelwand.core.model.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before fun setup() { Dispatchers.setMain(testDispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `init loads device list on success`() = runTest {
        val devices = listOf(device("dev-1", "Phone", "hi"))
        val repo = FakeChatRepository(devicesResult = Result.Success(devices))
        val vm = ChatViewModel(SavedStateHandle(), repo)
        advanceUntilIdle()

        val state = vm.chatListState.value
        assertEquals(1, state.chats.size)
        assertEquals("dev-1", state.chats.first().id)
        assertEquals("Phone", state.chats.first().contactName)
        assertEquals("hi", state.chats.first().lastMessage)
    }

    @Test
    fun `init on devices error sets errorMessage`() = runTest {
        val repo = FakeChatRepository(
            devicesResult = Result.Error(RuntimeException("x"), "offline"),
        )
        val vm = ChatViewModel(SavedStateHandle(), repo)
        advanceUntilIdle()

        assertEquals("offline", vm.chatListState.value.errorMessage)
    }

    @Test
    fun `init with chatId arg loads messages too`() = runTest {
        val msgs = listOf(message(1, "dev-1", "hi", "inbound"))
        val repo = FakeChatRepository(messagesResult = Result.Success(msgs))
        val vm = ChatViewModel(SavedStateHandle(mapOf("chatId" to "dev-1")), repo)
        advanceUntilIdle()

        val state = vm.conversationState.value
        assertEquals("dev-1", state.chatId)
        assertEquals(1, state.messages.size)
        assertEquals("hi", state.messages.first().text)
        assertFalse(state.messages.first().isSent)
    }

    @Test
    fun `loadMessages sets contactName from device list when no messages yet`() = runTest {
        val repo = FakeChatRepository(
            devicesResult = Result.Success(listOf(device("dev-1", "Phone"))),
            messagesResult = Result.Success(emptyList()),
        )
        val vm = ChatViewModel(SavedStateHandle(), repo)
        advanceUntilIdle()

        vm.loadMessages("dev-1")
        advanceUntilIdle()

        assertEquals("Phone", vm.conversationState.value.contactName)
    }

    @Test
    fun `updateInput stores text in state`() = runTest {
        val repo = FakeChatRepository()
        val vm = ChatViewModel(SavedStateHandle(), repo)
        advanceUntilIdle()
        vm.updateInput("hello there")
        assertEquals("hello there", vm.conversationState.value.inputText)
    }

    @Test
    fun `sendMessage with blank text is a no-op`() = runTest {
        val repo = FakeChatRepository()
        val vm = ChatViewModel(SavedStateHandle(mapOf("chatId" to "dev-1")), repo)
        advanceUntilIdle()
        vm.updateInput("   ")
        vm.sendMessage()
        advanceUntilIdle()
        assertEquals(0, repo.sendCalls)
    }

    @Test
    fun `sendMessage without chatId is a no-op`() = runTest {
        val repo = FakeChatRepository()
        val vm = ChatViewModel(SavedStateHandle(), repo)
        advanceUntilIdle()
        vm.updateInput("hi")
        vm.sendMessage()
        advanceUntilIdle()
        assertEquals(0, repo.sendCalls)
    }

    @Test
    fun `sendMessage optimistic appends then replaces with server response`() = runTest {
        val sent = message(7, "dev-1", "yo")
        val repo = FakeChatRepository(
            devicesResult = Result.Success(emptyList()),
            messagesResult = Result.Success(emptyList()),
            sendResult = Result.Success(sent),
        )
        val vm = ChatViewModel(SavedStateHandle(mapOf("chatId" to "dev-1")), repo)
        advanceUntilIdle()

        vm.updateInput("yo")
        vm.sendMessage()
        advanceUntilIdle()

        val msgs = vm.conversationState.value.messages
        assertEquals(1, msgs.size)
        assertEquals("7", msgs.first().id)
        assertEquals("yo", msgs.first().text)
        assertFalse(vm.conversationState.value.isSending)
        assertEquals("", vm.conversationState.value.inputText)
    }

    @Test
    fun `sendMessage error marks optimistic entry failed and sets errorMessage`() = runTest {
        val repo = FakeChatRepository(
            devicesResult = Result.Success(emptyList()),
            messagesResult = Result.Success(emptyList()),
            sendResult = Result.Error(RuntimeException("x"), "send failed"),
        )
        val vm = ChatViewModel(SavedStateHandle(mapOf("chatId" to "dev-1")), repo)
        advanceUntilIdle()

        vm.updateInput("yo")
        vm.sendMessage()
        advanceUntilIdle()

        // The bubble is kept (not removed) so the user can retry it.
        val msgs = vm.conversationState.value.messages
        assertEquals(1, msgs.size)
        assertEquals(MessageStatus.FAILED, msgs.first().status)
        assertFalse(vm.conversationState.value.isSending)
        assertEquals("send failed", vm.conversationState.value.errorMessage)
    }

    @Test
    fun `dismissError clears errors in both states`() = runTest {
        val repo = FakeChatRepository(
            devicesResult = Result.Error(RuntimeException("x"), "boom"),
        )
        val vm = ChatViewModel(SavedStateHandle(), repo)
        advanceUntilIdle()
        assertNotNull(vm.chatListState.value.errorMessage)

        vm.dismissError()
        assertNull(vm.chatListState.value.errorMessage)
        assertNull(vm.conversationState.value.errorMessage)
    }

    private fun device(id: String, name: String, last: String? = null): ChatDevice =
        ChatDevice(deviceId = id, deviceName = name, lastMessage = last)

    private fun message(
        id: Long,
        deviceId: String,
        content: String,
        direction: String = "outbound",
    ): ChatMessage = ChatMessage(
        id = id,
        deviceId = deviceId,
        deviceName = "Phone",
        direction = direction,
        content = content,
        createdAt = "2026-05-17T00:00:00Z",
    )
}

private class FakeChatRepository(
    private val devicesResult: Result<List<ChatDevice>> = Result.Success(emptyList()),
    private val messagesResult: Result<List<ChatMessage>> = Result.Success(emptyList()),
    private val sendResult: Result<ChatMessage>? = null,
) : ChatRepository {
    var sendCalls = 0

    override suspend fun listDevices(): Result<List<ChatDevice>> = devicesResult
    override suspend fun getMessages(deviceId: String, limit: Int?): Result<List<ChatMessage>> =
        messagesResult
    override suspend fun sendMessage(
        deviceId: String,
        deviceName: String,
        content: String,
    ): Result<ChatMessage> {
        sendCalls++
        return sendResult ?: Result.Error(IllegalStateException("x"), "not configured")
    }
}
