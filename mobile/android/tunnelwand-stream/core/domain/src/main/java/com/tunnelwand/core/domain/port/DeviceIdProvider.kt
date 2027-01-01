package com.tunnelwand.core.domain.port

/** This install's stable id, used to tell "this device" apart from others. */
interface DeviceIdProvider {
    val deviceId: String
}
