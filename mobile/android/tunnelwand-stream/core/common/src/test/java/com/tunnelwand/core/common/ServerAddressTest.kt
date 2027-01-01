package com.tunnelwand.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    @Test fun `host only uses default port`() =
        assertEquals(ServerAddress("192.168.1.5", 3030), ServerAddress.parse(" 192.168.1.5 "))

    @Test fun `host and port`() =
        assertEquals(ServerAddress("192.168.1.5", 5697), ServerAddress.parse("192.168.1.5:5697"))

    @Test fun `scheme and path are stripped`() =
        assertEquals(ServerAddress("pc.local", 3030), ServerAddress.parse("https://pc.local:3030/x?y=1"))

    @Test fun `host names are accepted`() {
        assertEquals(ServerAddress("localhost", 3030), ServerAddress.parse("localhost"))
        assertEquals(ServerAddress("my-pc", 5697), ServerAddress.parse("my-pc:5697"))
        assertEquals(ServerAddress("DESKTOP_01.lan", 3030), ServerAddress.parse("DESKTOP_01.lan"))
        assertEquals(ServerAddress("pc.local", 3030), ServerAddress.parse("pc.local."))
    }

    @Test fun `invalid inputs are rejected`() {
        assertNull(ServerAddress.parse(""))
        assertNull(ServerAddress.parse("host:abc"))
        assertNull(ServerAddress.parse("host:70000"))
        assertNull(ServerAddress.parse("host:0"))
        assertNull(ServerAddress.parse(":3030"))
        assertNull(ServerAddress.parse("a b"))
    }

    // These used to reach OkHttp's URL builder and crash the app.
    @Test fun `hosts with URL-breaking characters are rejected`() {
        assertNull(ServerAddress.parse("10.0.2.2[:38444"))
        assertNull(ServerAddress.parse("10.0.2.2]:38444"))
        assertNull(ServerAddress.parse("[10.0.2.2]:38444"))
        assertNull(ServerAddress.parse("10.0.2.2%:38444"))
        assertNull(ServerAddress.parse("pc%25.local"))
        assertNull(ServerAddress.parse("user@10.0.2.2"))
        assertNull(ServerAddress.parse("pc\\local"))
        assertNull(ServerAddress.parse("pc..local"))
        assertNull(ServerAddress.parse("-pc.local"))
        assertNull(ServerAddress.parse("pc-.local"))
        assertNull(ServerAddress.parse("pc.lo\u00e7al"))
    }

    @Test fun `IPv6 literals are rejected`() {
        assertNull(ServerAddress.parse("::1"))
        assertNull(ServerAddress.parse("[::1]:3030"))
        assertNull(ServerAddress.parse("[fe80::1%25wlan0]:3030"))
    }

    @Test fun `all-numeric hosts must be real IPv4 addresses`() {
        assertNull(ServerAddress.parse("999.1.1.1"))
        assertNull(ServerAddress.parse("10.0.2"))
        assertNull(ServerAddress.parse("10.0.2.2.5"))
        assertNull(ServerAddress.parse("1234.0.0.1"))
        assertEquals(ServerAddress("10.0.2.2", 38444), ServerAddress.parse("10.0.2.2:38444"))
        assertEquals(ServerAddress("255.255.255.255", 3030), ServerAddress.parse("255.255.255.255"))
    }

    @Test fun `isValidHost matches parse`() {
        assertTrue(ServerAddress.isValidHost("192.168.0.192"))
        assertTrue(ServerAddress.isValidHost("pc.local"))
        assertFalse(ServerAddress.isValidHost(""))
        assertFalse(ServerAddress.isValidHost("10.0.2.2["))
        assertFalse(ServerAddress.isValidHost("a".repeat(64)))
        assertFalse(ServerAddress.isValidHost("a." .repeat(127) + "a"))
    }
}
