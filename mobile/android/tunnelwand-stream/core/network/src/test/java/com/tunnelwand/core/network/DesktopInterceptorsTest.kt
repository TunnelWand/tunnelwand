package com.tunnelwand.core.network

import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Runs the interceptors in a real OkHttpClient. The last interceptor answers
 * the call itself, so nothing touches the network.
 */
class DesktopInterceptorsTest {

    private class Seen {
        var url: String? = null
    }

    private fun client(baseUrlProvider: BaseUrlProvider, seen: Seen = Seen()): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(DesktopBaseUrlInterceptor(baseUrlProvider))
            .addInterceptor(Interceptor { chain ->
                seen.url = chain.request().url.toString()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            })
            .connectTimeout(30, TimeUnit.SECONDS)
            .build()

    private fun provider(host: String, port: Int = 3030) =
        BaseUrlProvider(CertificatePinStore()).apply { setActiveServer(host, port, "ab".repeat(32)) }

    private fun placeholder(path: String) =
        Request.Builder().url(BaseUrlProvider.DEFAULT_BASE_URL + path).build()

    @Test
    fun `placeholder requests are sent to the active desktop`() {
        val seen = Seen()
        client(provider("192.168.1.5", 5697), seen)
            .newCall(placeholder("/api/v1/files?x=1")).execute().close()
        assertEquals("https://192.168.1.5:5697/api/v1/files?x=1", seen.url)
    }

    @Test
    fun `other hosts are not rewritten`() {
        val seen = Seen()
        client(provider("192.168.1.5"), seen)
            .newCall(Request.Builder().url("https://example.com/x").build()).execute().close()
        assertEquals("https://example.com/x", seen.url)
    }

    // The emulator crash: this host reached the URL builder and threw
    // IllegalArgumentException on OkHttp's dispatcher thread.
    @Test
    fun `an unusable host fails the call with an IOException`() {
        listOf("10.0.2.2[", "10.0.2.2]", "pc%", "a b", "::1", "").forEach { host ->
            val error = assertThrows(IOException::class.java) {
                client(provider(host)).newCall(placeholder("/api/v1/auth/pair")).execute()
            }
            assertTrue("host '$host'", error is InvalidServerAddressException)
        }
    }

    // Async calls are where a non-IO exception was fatal: OkHttp rethrows it
    // on the dispatcher thread after calling onFailure.
    @Test
    fun `an unusable host on an async call reaches onFailure and nothing is rethrown`() {
        val failure = AtomicReference<IOException?>()
        val rethrown = AtomicReference<Throwable?>()
        val done = CountDownLatch(1)
        val executor = object : ThreadPoolExecutor(0, 1, 1, TimeUnit.SECONDS, SynchronousQueue()) {
            override fun afterExecute(r: Runnable?, t: Throwable?) {
                if (t != null) rethrown.set(t)
            }
        }
        val http = client(provider("10.0.2.2[", 38444)).newBuilder()
            .dispatcher(Dispatcher(executor))
            .build()

        http.newCall(placeholder("/api/v1/auth/pair")).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                failure.set(e); done.countDown()
            }

            override fun onResponse(call: Call, response: Response) {
                response.close(); done.countDown()
            }
        })
        assertTrue(done.await(10, TimeUnit.SECONDS))
        executor.shutdown()
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))

        assertNull(rethrown.get())
        assertTrue(failure.get() is InvalidServerAddressException)
    }
}
