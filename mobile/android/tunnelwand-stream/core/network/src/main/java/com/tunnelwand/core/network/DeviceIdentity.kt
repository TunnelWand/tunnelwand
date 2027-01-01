package com.tunnelwand.core.network

import android.content.Context
import com.tunnelwand.core.domain.port.DeviceIdProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * This device's stable identity, shared by everything that needs to answer
 * "is this me?" — pairing, and telling own chat messages from other people's.
 *
 * The id logic previously lived privately inside `ServerRepositoryAdapter`, so
 * features that needed it (e.g. aligning your own chat bubbles) had no way to
 * ask.
 */
@Singleton
class DeviceIdentity @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeviceIdProvider {

    private val preferences by lazy {
        context.getSharedPreferences(DEVICE_ID_PREFS, Context.MODE_PRIVATE)
    }

    /** Random per-install id. It lives and dies together with [deviceSecret]. */
    override val deviceId: String by lazy { persisted(KEY_INSTALL_ID) { "app-${UUID.randomUUID()}" } }

    /**
     * Proves to a desktop that a re-pairing comes from the install that first
     * used [deviceId]; other phones can see the id but never this.
     */
    val deviceSecret: String by lazy {
        persisted(KEY_SECRET) { "${UUID.randomUUID()}${UUID.randomUUID()}" }
    }

    private fun persisted(key: String, create: () -> String): String =
        preferences.getString(key, null)?.takeIf { it.isNotBlank() }
            ?: create().also { preferences.edit().putString(key, it).apply() }

    private companion object {
        const val DEVICE_ID_PREFS = "device_identity"
        const val KEY_INSTALL_ID = "install_id"
        const val KEY_SECRET = "install_secret"
    }
}
