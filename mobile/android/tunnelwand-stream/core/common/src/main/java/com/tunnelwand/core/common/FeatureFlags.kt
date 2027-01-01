package com.tunnelwand.core.common

/**
 * App-wide feature flags. A feature entry point (nav route, list row, app-bar
 * icon, etc.) should be gated on the corresponding flag here rather than
 * shown unconditionally, whenever the feature isn't fully wired to a real
 * backend yet.
 *
 * CHAT_ENABLED and NOTIFICATIONS_ENABLED are off for the first release: both
 * screens are wired to the desktop's API, but their entry points (Home app-bar
 * icons, the More tab rows) stay hidden until the features are ready to ship.
 */
object FeatureFlags {
    const val CHAT_ENABLED = false
    const val NOTIFICATIONS_ENABLED = false
}
