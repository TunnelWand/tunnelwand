package com.tunnelwand.feature.home

import kotlinx.coroutines.launch
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.model.Server
import com.tunnelwand.core.model.Video
import com.tunnelwand.core.domain.port.SessionTokens
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Home keeps an unreachable desktop paired and active and shows it offline,
 * so the next launch opens Home again instead of the Connect Hub.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelServerStatusTest {

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private val server = Server(
        id = "pc", name = "Desk", host = "192.168.1.5", port = 3030,
        isPaired = true, isActive = true, certSha256 = "ab".repeat(32),
    )

    private class Repo(active: Server?, var health: Result<Boolean>) : ServerRepository {
        val active = MutableStateFlow(active)
        val deactivated = mutableListOf<String>()
        var healthChecks = 0
        override fun getAllServers() = flowOf(listOfNotNull(active.value))
        override fun observeActiveServer() = active
        override suspend fun getServerById(id: String): Server? = null
        override suspend fun getActiveServer(): Server? = active.value
        override suspend fun hasPairedServer(): Boolean = active.value != null
        override suspend fun addServer(server: Server) {}
        override suspend fun updateServer(server: Server) {}
        override suspend fun deactivateServer(id: String) { deactivated += id }
        override suspend fun renameServer(id: String, name: String) {}
        override suspend fun deleteServer(id: String) {}
        override suspend fun setActiveServer(id: String) {}
        override suspend fun pairWithServer(
            host: String, port: Int, pairingCode: String, certSha256: String?,
        ): Result<Server> = Result.Error(IllegalStateException("unused"))
        override suspend fun checkServerHealth(server: Server): Result<Boolean> {
            healthChecks++
            return health
        }
    }

    // Only getFavorites is called during these tests.
    private val videos = Proxy.newProxyInstance(
        VideoRepository::class.java.classLoader, arrayOf(VideoRepository::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getFavorites" -> Result.Success(emptyList<Video>())
            "getWatchHistory", "getContinueWatching" -> flowOf(emptyList<Any>())
            else -> null
        }
    } as VideoRepository

    private fun vm(repo: Repo) = HomeViewModel(videos, repo, NoSessionTokens())

    @Test
    fun `a failed refresh keeps the favorites already shown`() = runTest {
        var favorites: Result<List<Video>> = Result.Success(listOf(Video(path = "/a.mp4", name = "a")))
        val videos = Proxy.newProxyInstance(
            VideoRepository::class.java.classLoader, arrayOf(VideoRepository::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getFavorites" -> favorites
                "getWatchHistory", "getContinueWatching" -> flowOf(emptyList<Any>())
                else -> null
            }
        } as VideoRepository
        val vm = HomeViewModel(videos, Repo(server, Result.Success(true)), NoSessionTokens())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.favorites.collect {} }

        favorites = Result.Error(java.io.IOException("offline"))
        vm.refresh()

        assertEquals(listOf("/a.mp4"), vm.favorites.value.map { it.path })
    }

    @Test
    fun `a failed health check marks the server offline and keeps it active`() = runTest {
        val repo = Repo(server, Result.Error(java.net.ConnectException("refused")))
        val vm = vm(repo)

        assertEquals(ServerStatus.Offline, vm.serverStatus.value)
        assertTrue(repo.deactivated.isEmpty())
        assertEquals(server, repo.active.value)
    }

    @Test
    fun `retry brings it back online`() = runTest {
        val repo = Repo(server, Result.Success(false))
        val vm = vm(repo)
        assertEquals(ServerStatus.Offline, vm.serverStatus.value)

        repo.health = Result.Success(true)
        vm.retryServer()

        assertEquals(ServerStatus.Online, vm.serverStatus.value)
        assertEquals(2, repo.healthChecks)
        assertTrue(repo.deactivated.isEmpty())
    }
}

private class NoSessionTokens : SessionTokens {
    override val token = MutableStateFlow<String?>(null)
    override val sessionExpired = MutableSharedFlow<Unit>()
    override fun getToken(): String? = token.value
}
