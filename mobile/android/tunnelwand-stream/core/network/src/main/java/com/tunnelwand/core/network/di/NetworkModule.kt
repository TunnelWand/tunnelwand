package com.tunnelwand.core.network.di

import com.tunnelwand.core.network.BaseUrlProvider
import com.tunnelwand.core.network.BuildConfig
import com.tunnelwand.core.network.CertificatePinStore
import com.tunnelwand.core.network.DesktopBaseUrlInterceptor
import com.tunnelwand.core.network.TokenManager
import com.tunnelwand.core.network.TokenRefreshInterceptor
import com.tunnelwand.core.network.WebSocketManager
import com.tunnelwand.core.network.createHttpLoggingInterceptor
import com.tunnelwand.core.network.debugPinMismatchLog
import com.tunnelwand.core.network.pinCertificate
import com.tunnelwand.core.network.api.AccountApi
import com.tunnelwand.core.network.api.AuditLogApi
import com.tunnelwand.core.network.api.AuthApi
import com.tunnelwand.core.network.api.ChatApi
import com.tunnelwand.core.network.api.ClipsApi
import com.tunnelwand.core.network.api.DocumentApi
import com.tunnelwand.core.network.api.FavoritesApi
import com.tunnelwand.core.network.api.FileApi
import com.tunnelwand.core.network.api.HistoryApi
import com.tunnelwand.core.network.api.NotificationsApi
import com.tunnelwand.core.network.api.RefreshApi
import com.tunnelwand.core.network.api.RecoveryApi
import com.tunnelwand.core.network.api.SyncPlayApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class NoAuth

/**
 * Marks the OkHttpClient used for `/health` reachability probes. Probes go
 * through `DirectDesktopClient`, which re-pins a copy of it per server.
 *
 * Deliberately a separate client from [NoAuth]'s (which also backs token
 * refresh, where the normal 30s/60s timeouts are appropriate): a health
 * check exists to answer "is it worth waiting on this server at all", so it
 * should fail fast rather than hang for anywhere near as long as a real
 * request is allowed to.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HealthCheck

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /** Also used by `DirectDesktopClient`, so pairing parses the same way. */
    internal val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun provideAuthInterceptor(tokenManager: TokenManager): Interceptor {
        return Interceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            if (!request.isPublicAuthRequest()) {
                tokenManager.getToken()?.takeIf { it.isNotBlank() }?.let { token ->
                    builder.header("Authorization", "Bearer $token")
                }
            }
            chain.proceed(builder.build())
        }
    }

    @Provides
    @Singleton
    fun provideLoggingInterceptor(): HttpLoggingInterceptor {
        return createHttpLoggingInterceptor(debug = BuildConfig.DEBUG)
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        baseUrlProvider: BaseUrlProvider,
        certificatePinStore: CertificatePinStore,
        authInterceptor: Interceptor,
        tokenRefreshInterceptor: TokenRefreshInterceptor,
        loggingInterceptor: HttpLoggingInterceptor,
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .applyCertificatePinning(certificatePinStore)
            .addInterceptor(DesktopBaseUrlInterceptor(baseUrlProvider))
            .addInterceptor(authInterceptor)
            .addInterceptor(tokenRefreshInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @NoAuth
    fun provideNoAuthOkHttpClient(
        baseUrlProvider: BaseUrlProvider,
        certificatePinStore: CertificatePinStore,
        loggingInterceptor: HttpLoggingInterceptor,
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .applyCertificatePinning(certificatePinStore)
            .addInterceptor(DesktopBaseUrlInterceptor(baseUrlProvider))
            .addInterceptor(loggingInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Short-timeout client for `/health` reachability probes only — see
     * [HealthCheck]. No auth header (pairing may not have a token yet, and
     * reachability shouldn't depend on one) and no dynamic base-URL rewrite:
     * `DirectDesktopClient` builds the request for the host it probes and
     * pins it to that server's own fingerprint.
     */
    @Provides
    @Singleton
    @HealthCheck
    fun provideHealthCheckOkHttpClient(
        certificatePinStore: CertificatePinStore,
        loggingInterceptor: HttpLoggingInterceptor,
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .applyCertificatePinning(certificatePinStore)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .writeTimeout(2, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        okHttpClient: OkHttpClient,
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BaseUrlProvider.DEFAULT_BASE_URL + "/")
            .client(okHttpClient)
            .addConverterFactory(ScalarsConverterFactory.create())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    @NoAuth
    fun provideNoAuthRetrofit(
        @NoAuth okHttpClient: OkHttpClient,
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BaseUrlProvider.DEFAULT_BASE_URL + "/")
            .client(okHttpClient)
            .addConverterFactory(ScalarsConverterFactory.create())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    fun provideWebSocketManager(
        okHttpClient: OkHttpClient,
        baseUrlProvider: BaseUrlProvider,
        tokenManager: TokenManager,
    ): WebSocketManager {
        return WebSocketManager(okHttpClient, baseUrlProvider, tokenManager)
    }

    // --- Existing APIs ---

    @Provides
    @Singleton
    fun provideAuthApi(retrofit: Retrofit): AuthApi {
        return retrofit.create(AuthApi::class.java)
    }

    /**
     * A client of its own: the shared ones attach the desktop pairing token
     * and trust only the desktop's pinned certificate.
     */
    @Provides
    @Singleton
    fun provideAccountApi(loggingInterceptor: HttpLoggingInterceptor): AccountApi {
        val client = OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .build()
        return Retrofit.Builder()
            .baseUrl(BaseUrlProvider.DEFAULT_BASE_URL + "/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AccountApi::class.java)
    }

    @Provides
    @Singleton
    fun provideRefreshApi(@NoAuth retrofit: Retrofit): RefreshApi {
        return retrofit.create(RefreshApi::class.java)
    }

    @Provides
    @Singleton
    fun provideFileApi(retrofit: Retrofit): FileApi {
        return retrofit.create(FileApi::class.java)
    }

    @Provides
    @Singleton
    fun provideChatApi(retrofit: Retrofit): ChatApi {
        return retrofit.create(ChatApi::class.java)
    }

    // --- New APIs ---

    @Provides
    @Singleton
    fun provideHistoryApi(retrofit: Retrofit): HistoryApi {
        return retrofit.create(HistoryApi::class.java)
    }

    @Provides
    @Singleton
    fun provideFavoritesApi(retrofit: Retrofit): FavoritesApi {
        return retrofit.create(FavoritesApi::class.java)
    }

    @Provides
    @Singleton
    fun provideAuditLogApi(retrofit: Retrofit): AuditLogApi {
        return retrofit.create(AuditLogApi::class.java)
    }

    @Provides
    @Singleton
    fun provideNotificationsApi(retrofit: Retrofit): NotificationsApi {
        return retrofit.create(NotificationsApi::class.java)
    }

    @Provides
    @Singleton
    fun provideClipsApi(retrofit: Retrofit): ClipsApi {
        return retrofit.create(ClipsApi::class.java)
    }

    @Provides
    @Singleton
    fun provideSyncPlayApi(retrofit: Retrofit): SyncPlayApi {
        return retrofit.create(SyncPlayApi::class.java)
    }

    @Provides
    @Singleton
    fun provideRecoveryApi(retrofit: Retrofit): RecoveryApi {
        return retrofit.create(RecoveryApi::class.java)
    }

    @Provides
    @Singleton
    fun provideDocumentApi(retrofit: Retrofit): DocumentApi {
        return retrofit.create(DocumentApi::class.java)
    }

    /** See [pinCertificate]. */
    private fun OkHttpClient.Builder.applyCertificatePinning(
        pinStore: CertificatePinStore,
    ): OkHttpClient.Builder = pinCertificate(pinStore, debugPinMismatchLog(pinStore))

    private fun okhttp3.Request.isPublicAuthRequest(): Boolean {
        return url.encodedPath in PUBLIC_AUTH_PATHS
    }

    private val PUBLIC_AUTH_PATHS = setOf(
        "/api/v1/auth/pair",
        "/api/v1/auth/refresh",
        "/api/v1/auth/revoke",
    )
}
