package com.upr.proxy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectRoutePolicyTest {
    @Test
    fun recognizesUprHostsAndSubdomains() {
        val policy = DirectRoutePolicy()
        assertTrue(policy.isDirect("upr.edu.cu"))
        assertTrue(policy.isDirect("intranet.upr.edu.cu"))
        assertTrue(policy.isDirect("proxy.upr.edu.cu"))
        assertTrue(policy.isDirect("A.B.UPR.EDU.CU"))
        assertTrue(policy.isDirect("  intranet.upr.edu.cu.  "))
        assertTrue(DirectRoutePolicy.isUprHostname("www.upr.edu.cu"))
    }

    @Test
    fun rejectsLookalikeAndForeignHosts() {
        val policy = DirectRoutePolicy()
        assertFalse(policy.isDirect(null))
        assertFalse(policy.isDirect(""))
        assertFalse(policy.isDirect("   "))
        assertFalse(policy.isDirect("."))
        assertFalse(policy.isDirect("upr.edu.cu.evil.com"))
        assertFalse(policy.isDirect("eviupr.edu.cu"))
        assertFalse(policy.isDirect("notupr.edu.cu"))
        assertFalse(policy.isDirect("intranet.upr.edu.cu.attacker.test"))
        assertFalse(policy.isDirect("example.com"))
        assertFalse(policy.isDirect("upr.edu.cu@evil.com"))
    }

    @Test
    fun routesAllPrivateIpv4RangesDirect() {
        val policy = DirectRoutePolicy()
        val direct = listOf(
            "10.0.0.0",
            "10.2.1.80",
            "10.255.255.255",
            "172.16.0.1",
            "172.31.255.255",
            "192.168.0.1",
            "192.168.255.254",
            "169.254.0.1",
            "169.254.255.255",
        )
        for (ip in direct) assertTrue("debe ser directa: $ip", policy.isDirect(ip))

        val proxied = listOf(
            "0.0.0.0",
            "8.8.8.8",
            "9.255.255.255",
            "11.0.0.0",
            "127.0.0.1",
            "100.64.0.1",
            "169.253.255.255",
            "169.255.0.0",
            "172.15.255.255",
            "172.32.0.0",
            "192.167.255.255",
            "192.169.0.0",
            "255.255.255.255",
        )
        for (ip in proxied) assertFalse("no debe ser directa: $ip", policy.isDirect(ip))
    }

    @Test
    fun parsesIpv4EdgesStrictly() {
        assertArrayEquals(intArrayOf(10, 2, 1, 80), DirectRoutePolicy.parseIpv4("10.2.1.80"))
        assertArrayEquals(intArrayOf(10, 2, 1, 80), DirectRoutePolicy.parseIpv4(" 10.2.1.80. "))
        val invalid = listOf(
            null,
            "",
            "1.2.3",
            "1.2.3.4.5",
            "256.1.1.1",
            "1.1.1.-1",
            "1.1.1.+1",
            "1.1.1.a",
            "1..3.4",
            "1.2.3. 4",
            "1.2.3.4 5",
            "1234.1.1.1",
            "::1",
            "10.2.1.80:80",
            "0x0a.1.1.1",
        )
        for (value in invalid) assertNull("inválido: $value", DirectRoutePolicy.parseIpv4(value))
    }

    @Test
    fun cachesResolvedUprIpWithTtl() {
        var clock = 1_000L
        val policy = DirectRoutePolicy(ttlMs = 600_000L, now = { clock })
        assertFalse(policy.isDirect("203.0.113.10"))
        assertNull(policy.cachedHost("203.0.113.10"))

        policy.rememberResolved("intranet.upr.edu.cu", "203.0.113.10")
        assertTrue(policy.isDirect("203.0.113.10"))
        assertEquals("intranet.upr.edu.cu", policy.cachedHost("203.0.113.10"))
        assertEquals(1, policy.cacheSize())

        clock += 599_999L
        assertTrue(policy.isDirect("203.0.113.10"))

        clock += 1L // justo en el borde de expiración
        assertFalse(policy.isDirect("203.0.113.10"))
        assertNull(policy.cachedHost("203.0.113.10"))
        assertEquals(0, policy.cacheSize())
    }

    @Test
    fun onlyCachesValidAddressesForUprHosts() {
        val policy = DirectRoutePolicy()
        policy.rememberResolved("example.com", "203.0.113.20")
        policy.rememberResolved("intranet.upr.edu.cu", "not-an-ip")
        policy.rememberResolved("intranet.upr.edu.cu", "2001:db8::1")
        policy.rememberResolved(null, "203.0.113.21")
        policy.rememberResolved("intranet.upr.edu.cu", null)
        assertFalse(policy.isDirect("203.0.113.20"))
        assertEquals(0, policy.cacheSize())
    }

    @Test
    fun addressSelectionPrefersIpv4AndDeduplicates() {
        val ordered = DirectRoutePolicy.orderAddresses(
            listOf(
                "2001:db8::2",
                "10.2.1.80",
                "203.0.113.5",
                "10.2.1.80",
                " 2001:DB8::2 ",
                "not-an-ip",
                "",
                "10.2.1.81.",
            )
        )
        assertEquals(
            listOf("10.2.1.80", "203.0.113.5", "10.2.1.81", "2001:db8::2"),
            ordered,
        )
    }

    @Test
    fun defaultTtlIsTenMinutes() {
        assertEquals(600_000L, DirectRoutePolicy.DEFAULT_TTL_MS)
    }
}
