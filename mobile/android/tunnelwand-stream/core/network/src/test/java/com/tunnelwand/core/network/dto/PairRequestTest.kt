package com.tunnelwand.core.network.dto

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test

class PairRequestTest {

    /** The desktop only lets a phone keep its id if the secret arrives under this name. */
    @Test
    fun `the install secret is sent with the pairing request`() {
        val json = Json.encodeToString(
            PairRequest(pairingCode = "ABCD-2345", deviceId = "app-1", deviceSecret = "s3cret"),
        )

        assertTrue(json.contains("\"device_secret\":\"s3cret\""))
    }
}
