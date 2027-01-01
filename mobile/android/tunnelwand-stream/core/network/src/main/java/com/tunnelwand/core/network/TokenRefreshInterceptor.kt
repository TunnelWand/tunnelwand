package com.tunnelwand.core.network

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TokenRefreshInterceptor @Inject constructor(
    private val baseUrlProvider: BaseUrlProvider,
    private val tokenManager: TokenManager,
    private val tokenRefresher: TokenRefresher,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (!shouldRefresh(request, response)) {
            return response
        }

        val failedToken = request.header(AUTHORIZATION)
            ?.removePrefix(BEARER_PREFIX)
            ?.takeIf { it.isNotBlank() }

        val freshToken = synchronized(refreshLock) {
            val currentToken = tokenManager.getToken()
            if (!currentToken.isNullOrBlank() && currentToken != failedToken) {
                currentToken
            } else {
                when (val refresh = tokenRefresher.refreshAccessToken()) {
                    is TokenRefresh.Refreshed -> refresh.token
                    // A timeout or a busy desktop must not unpair the phone.
                    TokenRefresh.Unavailable -> null
                    TokenRefresh.Rejected -> {
                        tokenRefresher.onRefreshFailed()
                        null
                    }
                }
            }
        }

        if (freshToken.isNullOrBlank()) return response

        response.close()
        return chain.proceed(request.withAccessToken(freshToken))
    }

    private fun shouldRefresh(request: Request, response: Response): Boolean {
        return response.code == 401 &&
            request.header(RETRY_HEADER) == null &&
            request.isActiveDesktopRequest() &&
            !request.url.encodedPath.startsWith(AUTH_PATH_PREFIX)
    }

    private fun Request.isActiveDesktopRequest(): Boolean {
        val activeBaseUrl = baseUrlProvider.getBaseUrl().trimEnd('/')
        val requestBaseUrl = "${url.scheme}://${url.host}:${url.port}"
        return activeBaseUrl == requestBaseUrl
    }

    private fun Request.withAccessToken(token: String): Request = newBuilder()
        .header(AUTHORIZATION, "$BEARER_PREFIX$token")
        .header(RETRY_HEADER, "true")
        .build()

    private companion object {
        const val AUTHORIZATION = "Authorization"
        const val BEARER_PREFIX = "Bearer "
        const val RETRY_HEADER = "X-TunnelWand-Auth-Retry"
        const val AUTH_PATH_PREFIX = "/api/v1/auth/"
        val refreshLock = Any()
    }
}
