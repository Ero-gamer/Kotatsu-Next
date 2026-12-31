package org.koitharu.kotatsu.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.core.network.OfflineInterceptor.Companion.isLocalHost
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException

class OfflineInterceptorRulesTest {

    @Test
    fun localHosts() {
        val local = listOf("localhost", "nas", "komga.lan", "a.home.arpa", "10.0.0.1", "100.64.0.1", "192.168.1.5")
        (local + "::1" + "fd7a::1").forEach { assertTrue(it, it.isLocalHost()) }
        listOf("example.com", "8.8.8.8", "100.128.0.1", "172.32.0.1", "2001:db8::1")
            .forEach { assertFalse(it, it.isLocalHost()) }
    }

    @Test
    fun tunnelStallsOnlyAfterTwoHostsAndExpires() {
        var now = 1_000L
        val tunnel = VpnTunnelHealth { now }
        tunnel.recordFailure("a.com")
        tunnel.recordFailure("a.com")
        assertFalse(tunnel.isStalled())
        tunnel.recordFailure("b.com")
        assertTrue(tunnel.isStalled())
        now += 15_000L
        assertFalse(tunnel.isStalled())
    }

    @Test
    fun successClearsFailures() {
        val tunnel = VpnTunnelHealth { 1_000L }
        tunnel.recordFailure("a.com")
        tunnel.recordSuccess()
        tunnel.recordFailure("b.com")
        assertFalse(tunnel.isStalled())
    }

    @Test
    fun connectionFailures() {
        assertTrue(IOException(ConnectException()).isConnectionFailure())
        assertTrue(SocketTimeoutException("connect timed out").isConnectionFailure())
        assertFalse(SocketTimeoutException("Read timed out").isConnectionFailure())
    }
}
