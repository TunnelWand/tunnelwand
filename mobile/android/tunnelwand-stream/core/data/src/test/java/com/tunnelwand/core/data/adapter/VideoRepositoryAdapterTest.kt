package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.dao.WatchHistoryDao
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.CertificatePinStore
import com.tunnelwand.core.network.TokenManager
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoRepositoryAdapterTest {

    private inline fun <reified T> fake(crossinline answer: (String) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            answer(method.name)
        } as T

    @Test
    fun `a broken history database does not fail the progress save`() = runBlocking {
        val calls = mutableListOf<String>()
        val adapter = VideoRepositoryAdapter(
            fileApi = fake { error(it) },
            historyApi = fake { error(it) },
            favoritesApi = fake { error(it) },
            watchHistoryDao = fake<WatchHistoryDao> {
                calls += it
                throw IllegalStateException("disk I/O error")
            },
            baseUrlProvider = BaseUrlProvider(CertificatePinStore()),
            serverDao = fake<ServerDao> {
                calls += it
                // No active server: the desktop half reports an error and is ignored.
                null
            },
            tokenManager = TokenManager(),
        )

        adapter.updatePlaybackProgress("/a.mp4", position = 1_000, duration = 2_000)

        assertEquals(listOf("getByVideoPath", "getActiveServer"), calls)
    }
}
