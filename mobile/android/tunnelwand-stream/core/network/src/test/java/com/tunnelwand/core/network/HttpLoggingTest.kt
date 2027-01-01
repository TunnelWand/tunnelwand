package com.tunnelwand.core.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpLoggingTest {

    private val lines = mutableListOf<String>()
    private var bodyReads = 0

    /** A media-like body that records whether anything read from it. */
    private fun untouchableBody(): ResponseBody {
        val source = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                bodyReads++
                return -1L
            }

            override fun timeout(): Timeout = Timeout.NONE
            override fun close() = Unit
        }.buffer()
        return object : ResponseBody() {
            override fun contentType() = "video/mp4".toMediaType()
            override fun contentLength() = 4_000_000_000L
            override fun source() = source
        }
    }

    private fun call(debug: Boolean) {
        val client = OkHttpClient.Builder()
            .addInterceptor(createHttpLoggingInterceptor(debug) { lines += it })
            // Answers in place of the network.
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Set-Cookie", "session=cookie-secret")
                    .body(untouchableBody())
                    .build()
            }
            .build()
        val request = Request.Builder()
            .url("https://desktop.test/api/v1/chat/ws?token=url-secret&code=123456")
            .header("Authorization", "Bearer header-secret")
            .build()
        client.newCall(request).execute().close()
    }

    @Test
    fun `release logs nothing`() {
        call(debug = false)

        assertEquals(emptyList<String>(), lines)
        assertEquals(0, bodyReads)
    }

    @Test
    fun `debug logs the request without any secret`() {
        call(debug = true)

        val log = lines.joinToString("\n")
        assertTrue(log, log.contains("/api/v1/chat/ws?token=██&code=██"))
        assertTrue(log, log.contains("Authorization: ██"))
        listOf("header-secret", "url-secret", "123456", "cookie-secret").forEach { secret ->
            assertFalse("$secret leaked: $log", log.contains(secret))
        }
    }

    @Test
    fun `debug never reads the response body`() {
        call(debug = true)

        assertEquals(0, bodyReads)
    }
}
