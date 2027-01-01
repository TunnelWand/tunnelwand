package com.tunnelwand.core.domain.port

import com.tunnelwand.core.model.PairingQrPayload

/** Reads the pairing QR code the desktop shows. */
fun interface PairingQrDecoder {

    /** Null when [rawValue] is not a usable TunnelWand pairing code. */
    fun parse(rawValue: String): PairingQrPayload?
}
