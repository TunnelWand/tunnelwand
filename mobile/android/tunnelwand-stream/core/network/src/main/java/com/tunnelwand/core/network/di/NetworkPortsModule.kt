package com.tunnelwand.core.network.di

import com.tunnelwand.core.domain.port.DeviceIdProvider
import com.tunnelwand.core.domain.port.PlaybackSync
import com.tunnelwand.core.domain.port.SessionTokens
import com.tunnelwand.core.network.DeviceIdentity
import com.tunnelwand.core.network.SyncPlaybackClient
import com.tunnelwand.core.network.TokenManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Domain ports implemented directly by HTTP adapter classes (all `@Singleton`). */
@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkPortsModule {

    @Binds
    abstract fun bindSessionTokens(adapter: TokenManager): SessionTokens

    @Binds
    abstract fun bindDeviceIdProvider(adapter: DeviceIdentity): DeviceIdProvider

    @Binds
    abstract fun bindPlaybackSync(adapter: SyncPlaybackClient): PlaybackSync
}
