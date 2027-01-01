package com.tunnelwand.core.data.adapter

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Whether this app's traffic goes through a VPN, to explain a desktop that can't be reached. */
class VpnStatus @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun isActive(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        // The default network is the one for this app, so a VPN that excludes it is not reported.
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    }
}
