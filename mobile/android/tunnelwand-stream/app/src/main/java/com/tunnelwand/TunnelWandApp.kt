package com.tunnelwand

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class TunnelWandApp : Application(), SingletonImageLoader.Factory {

    /**
     * The app-wide client, carrying the pinned trust manager.
     */
    @Inject
    lateinit var okHttpClient: OkHttpClient

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }

    /**
     * Thumbnails come from the desktop over HTTPS with a self-signed
     * certificate, so Coil has to use our client rather than the default one
     * it would otherwise build — the default trusts the system CA store, which
     * cannot vouch for the desktop, and every thumbnail would fail to load.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .build()
    }
}
