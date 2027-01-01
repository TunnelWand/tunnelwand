package com.tunnelwand.core.network

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSocketManagerTest {

    private class FakeSocket(private val request: Request) : WebSocket {
        val sent = mutableListOf<String>()
        var closed = false

        override fun send(text: String): Boolean = !closed && sent.add(text)
        override fun send(bytes: ByteString): Boolean = !closed
        override fun close(code: Int, reason: String?): Boolean {
            closed = true
            return true
        }
        override fun cancel() = Unit
        override fun queueSize(): Long = 0L
        override fun request(): Request = request
    }

    private val sockets = mutableListOf<FakeSocket>()

    private val client = object : OkHttpClient() {
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket =
            FakeSocket(request).also(sockets::add)
    }

    private val manager =
        WebSocketManager(client, BaseUrlProvider(CertificatePinStore()), TokenManager())

    @Test
    fun `closing one connection leaves another on the same path able to send`() = runBlocking {
        val first = launch(start = CoroutineStart.UNDISPATCHED) { manager.connect(PATH).collect() }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { manager.connect(PATH).collect() }

        second.cancelAndJoin()

        assertTrue(manager.send(PATH, "pause"))
        assertEquals(listOf("pause"), sockets[0].sent)

        first.cancelAndJoin()
        assertFalse(manager.isConnected(PATH))
        assertFalse(manager.send(PATH, "play"))
    }

    @Test
    fun `the token travels in a header and never in the URL`() = runBlocking {
        val tokens = TokenManager().apply { setToken("secret") }
        val socketManager = WebSocketManager(client, BaseUrlProvider(CertificatePinStore()), tokens)

        val job = launch(start = CoroutineStart.UNDISPATCHED) { socketManager.connect(PATH).collect() }

        yield()
        val request = sockets.single().request()
        assertEquals("Bearer secret", request.header("Authorization"))
        assertFalse(request.url.toString().contains("secret"))
        job.cancelAndJoin()
    }

    @Test
    fun `disconnect closes every connection to the path`() = runBlocking {
        val first = launch(start = CoroutineStart.UNDISPATCHED) { manager.connect(PATH).collect() }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { manager.connect(PATH).collect() }

        manager.disconnect(PATH)

        assertTrue(sockets.all { it.closed })
        assertFalse(manager.isConnected(PATH))
        first.cancelAndJoin()
        second.cancelAndJoin()
    }

    private companion object {
        const val PATH = "api/v1/syncplay/sessions/abc/ws"
    }
}
