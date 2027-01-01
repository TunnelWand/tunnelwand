package com.tunnelwand.core.data.auth

import com.tunnelwand.core.common.DispatcherProvider
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.entity.ServerEntity
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.CertificatePinStore
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.TokenRefresh
import com.tunnelwand.core.network.api.RefreshApi
import com.tunnelwand.core.network.dto.RefreshTokenRequest
import com.tunnelwand.core.network.dto.RefreshTokenResponse
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class DesktopTokenRefresherTest {

    private val dispatchers = object : DispatcherProvider {
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
    }

    private val server = ServerEntity(
        id = "pc", name = "Desk", host = "192.168.1.5", port = 3030,
        isActive = true, refreshToken = "refresh", certSha256 = "ab".repeat(32),
    )

    private val calls = mutableListOf<String>()

    /** Only what the refresher touches answers; suspend calls return directly. */
    private fun dao(active: ServerEntity?) = Proxy.newProxyInstance(
        ServerDao::class.java.classLoader, arrayOf(ServerDao::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getActiveServer" -> active
            else -> {
                calls += "${method.name}:${args?.firstOrNull()}"
                Unit
            }
        }
    } as ServerDao

    private val tokenManager = TokenManager()

    private fun refresher(
        active: ServerEntity? = server,
        api: suspend () -> RefreshTokenResponse,
    ) = DesktopTokenRefresher(
        serverDao = dao(active),
        baseUrlProvider = BaseUrlProvider(CertificatePinStore()),
        tokenManager = tokenManager,
        refreshApi = object : RefreshApi {
            override suspend fun refresh(request: RefreshTokenRequest) = api()
        },
        dispatcherProvider = dispatchers,
    )

    private fun http(code: Int): Nothing =
        throw HttpException(Response.error<Unit>(code, "".toResponseBody()))

    @Test
    fun `a new pair of tokens is stored`() {
        val outcome = refresher { RefreshTokenResponse("new", "next", 60) }.refreshAccessToken()

        assertEquals(TokenRefresh.Refreshed("new"), outcome)
        assertEquals("new", tokenManager.getToken())
        assertEquals(listOf("updateTokens:pc"), calls)
    }

    @Test
    fun `a refused refresh token is rejected`() {
        assertEquals(TokenRefresh.Rejected, refresher { http(401) }.refreshAccessToken())
    }

    @Test
    fun `no stored refresh token is rejected`() {
        val refresher = refresher(server.copy(refreshToken = null)) { error("unused") }

        assertEquals(TokenRefresh.Rejected, refresher.refreshAccessToken())
    }

    @Test
    fun `an unreachable or struggling desktop is only unavailable`() {
        assertEquals(
            TokenRefresh.Unavailable,
            refresher { throw IOException("timeout") }.refreshAccessToken(),
        )
        for (code in listOf(429, 500, 503)) {
            assertEquals(TokenRefresh.Unavailable, refresher { http(code) }.refreshAccessToken())
        }
    }

    @Test
    fun `ending a rejected session clears the saved credentials`() {
        tokenManager.setToken("old")

        refresher { http(401) }.onRefreshFailed()

        assertEquals(listOf("clearAuthAndDeactivate:pc"), calls)
        assertEquals(null, tokenManager.getToken())
    }
}
