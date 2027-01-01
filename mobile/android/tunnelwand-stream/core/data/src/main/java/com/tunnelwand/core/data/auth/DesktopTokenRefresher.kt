package com.tunnelwand.core.data.auth

import com.tunnelwand.core.common.runCatchingCancellable
import com.tunnelwand.core.network.TokenRefresh
import retrofit2.HttpException
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException
import com.tunnelwand.core.common.DispatcherProvider
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.TokenRefresher
import com.tunnelwand.core.network.api.RefreshApi
import com.tunnelwand.core.network.dto.RefreshTokenRequest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DesktopTokenRefresher @Inject constructor(
    private val serverDao: ServerDao,
    private val refreshApi: RefreshApi,
    private val tokenManager: TokenManager,
    private val baseUrlProvider: BaseUrlProvider,
    private val dispatcherProvider: DispatcherProvider,
) : TokenRefresher {

    // OkHttp's Authenticator interface is synchronous, so refreshing the
    // access token from inside it has to block the calling thread -- hence
    // runBlocking rather than a suspend function here. The timeout below
    // keeps a hung refresh call from hanging the HTTP client indefinitely.
    override fun refreshAccessToken(): TokenRefresh = synchronized(lock) {
        runBlocking {
            withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
                withContext(dispatcherProvider.io) { refresh() }
            } ?: TokenRefresh.Unavailable
        }
    }

    private suspend fun refresh(): TokenRefresh =
        try {
            val activeServer = serverDao.getActiveServer()
            val refreshToken = activeServer?.refreshToken?.takeIf { it.isNotBlank() }
            if (activeServer == null || refreshToken == null) {
                TokenRefresh.Rejected
            } else {
                baseUrlProvider.setActiveServer(
                    activeServer.normalizedHost(),
                    activeServer.port,
                    activeServer.certSha256,
                )
                val response = refreshApi.refresh(RefreshTokenRequest(refreshToken))

                tokenManager.setToken(response.token)
                serverDao.updateTokens(activeServer.id, response.token, response.refreshToken)

                TokenRefresh.Refreshed(response.token)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() in REJECTED_STATUSES) TokenRefresh.Rejected else TokenRefresh.Unavailable
        } catch (e: Exception) {
            Timber.w(e, "Could not refresh the access token")
            TokenRefresh.Unavailable
        }

    override fun onRefreshFailed() {
        runBlocking {
            withContext(dispatcherProvider.io) {
                // Runs on OkHttp's thread, where anything but an IOException
                // would take the app down.
                runCatchingCancellable {
                    val activeServer = serverDao.getActiveServer()
                    if (activeServer != null) {
                        serverDao.clearAuthAndDeactivate(activeServer.id)
                    } else {
                        serverDao.deactivateAllServers()
                    }
                }.onFailure { Timber.e(it, "Could not clear the rejected session") }
                tokenManager.expireSession()
            }
        }
    }

    private fun com.tunnelwand.core.database.entity.ServerEntity.normalizedHost(): String {
        return host.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .trimEnd('/')
    }

    private companion object {
        val lock = Any()
        const val REFRESH_TIMEOUT_MS = 5_000L
        val REJECTED_STATUSES = setOf(401, 403)
    }
}
