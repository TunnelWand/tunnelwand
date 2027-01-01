package com.tunnelwand.core.network

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

sealed class WebSocketEvent {
    data class Text(val text: String) : WebSocketEvent()
    data class Binary(val bytes: ByteString) : WebSocketEvent()
    data class Error(val throwable: Throwable) : WebSocketEvent()
    data class Closed(val code: Int, val reason: String) : WebSocketEvent()
    data object Connected : WebSocketEvent()
}

/**
 * Centralized WebSocket connection manager.
 * Manages OkHttp WebSocket connections with automatic access token injection.
 */
@Singleton
class WebSocketManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val baseUrlProvider: BaseUrlProvider,
    private val tokenManager: TokenManager,
) {

    // Several screens can hold a socket to the same path at once (each player
    // screen has its own), so a path maps to all of them, oldest first. Closing
    // one must not take away the ability to send through the others.
    private val activeSockets = ConcurrentHashMap<String, List<WebSocket>>()

    /**
     * Connect to a WebSocket endpoint and receive events as a Flow.
     *
     * @param path The WebSocket path (e.g., "terminal/ws", "syncplay/ws").
     *             The base URL is prepended and the access token is sent as a header.
     * @return A [Flow] of [WebSocketEvent] that emits connection lifecycle events
     *         and incoming messages. The connection is closed when the flow collector
     *         is cancelled.
     */
    fun connect(path: String): Flow<WebSocketEvent> = callbackFlow {
        val request = Request.Builder()
            .url(buildUrl(path))
            // A header, not a query parameter: URLs end up in logs.
            .apply { tokenManager.getToken()?.let { header("Authorization", "Bearer $it") } }
            .build()

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                register(path, webSocket)
                trySend(WebSocketEvent.Connected)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                trySend(WebSocketEvent.Text(text))
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                trySend(WebSocketEvent.Binary(bytes))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                trySend(WebSocketEvent.Error(t))
                unregister(path, webSocket)
                close()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                trySend(WebSocketEvent.Closed(code, reason))
                unregister(path, webSocket)
                close()
            }
        }

        val webSocket = okHttpClient.newWebSocket(request, listener)
        register(path, webSocket)

        awaitClose {
            webSocket.close(NORMAL_CLOSURE_CODE, "Flow cancelled")
            unregister(path, webSocket)
        }
    }

    /**
     * Send a text message to an active WebSocket connection.
     *
     * @param path The WebSocket path used when calling [connect].
     * @param message The text message to send.
     * @return true if the message was enqueued, false if the connection is not active.
     */
    fun send(path: String, message: String): Boolean {
        return activeSockets[path].orEmpty().asReversed().any { it.send(message) }
    }

    /**
     * Send binary data to an active WebSocket connection.
     *
     * @param path The WebSocket path used when calling [connect].
     * @param bytes The binary data to send.
     * @return true if the message was enqueued, false if the connection is not active.
     */
    fun send(path: String, bytes: ByteString): Boolean {
        return activeSockets[path].orEmpty().asReversed().any { it.send(bytes) }
    }

    /**
     * Disconnect every WebSocket connection to a path.
     *
     * @param path The WebSocket path used when calling [connect].
     */
    fun disconnect(path: String) {
        activeSockets.remove(path)?.forEach {
            it.close(NORMAL_CLOSURE_CODE, "Client disconnect")
        }
    }

    /**
     * Disconnect all active WebSocket connections.
     */
    fun disconnectAll() {
        activeSockets.keys.toList().forEach { disconnect(it) }
    }

    /**
     * Check if a WebSocket connection is active for the given path.
     */
    fun isConnected(path: String): Boolean = activeSockets.containsKey(path)

    private fun register(path: String, socket: WebSocket) {
        activeSockets.compute(path) { _, open ->
            val sockets = open.orEmpty()
            if (socket in sockets) sockets else sockets + socket
        }
    }

    private fun unregister(path: String, socket: WebSocket) {
        activeSockets.compute(path) { _, open -> (open.orEmpty() - socket).ifEmpty { null } }
    }

    private fun buildUrl(path: String): String {
        val baseUrl = baseUrlProvider.getBaseUrl()
            .replace("http://", "ws://")
            .replace("https://", "wss://")

        return "$baseUrl/$path"
    }

    companion object {
        private const val NORMAL_CLOSURE_CODE = 1000
    }
}
