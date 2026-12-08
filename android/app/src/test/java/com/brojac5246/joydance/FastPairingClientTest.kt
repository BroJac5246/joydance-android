package com.brojac5246.joydance

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FastPairingClientTest {
    @Test
    fun acceptsPrivateIpv4Addresses() {
        assertTrue(isPrivateIpv4Address("10.0.0.12"))
        assertTrue(isPrivateIpv4Address("192.168.1.20"))
        assertTrue(isPrivateIpv4Address("172.16.0.1"))
        assertTrue(isPrivateIpv4Address("172.31.255.254"))
    }

    @Test
    fun rejectsNonPrivateOrMalformedAddresses() {
        assertFalse(isPrivateIpv4Address("8.8.8.8"))
        assertFalse(isPrivateIpv4Address("172.32.0.1"))
        assertFalse(isPrivateIpv4Address("192.168.1.256"))
        assertFalse(isPrivateIpv4Address("192.168.01.20"))
        assertFalse(isPrivateIpv4Address("console.local"))
    }
}
