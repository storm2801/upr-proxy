package com.upr.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UprNetworkPolicyTest {

    private fun snapshot(
        isWifi: Boolean = true,
        hasInternet: Boolean = true,
        validated: Boolean = true,
        addresses: List<String> = listOf("10.2.1.50"),
        dnsServers: List<String> = listOf("10.2.144.1"),
    ) = UprNetworkPolicy.Snapshot(
        isWifi = isWifi,
        hasInternet = hasInternet,
        validated = validated,
        addresses = addresses,
        dnsServers = dnsServers,
    )

    @Test
    fun isUprIpv4OnlyAccepts10_2Range() {
        assertTrue(UprNetworkPolicy.isUprIpv4("10.2.1.80"))
        assertTrue(UprNetworkPolicy.isUprIpv4(" 10.2.144.1%wlan0 "))
        assertFalse(UprNetworkPolicy.isUprIpv4("10.3.1.80"))
        assertFalse(UprNetworkPolicy.isUprIpv4("192.168.1.10"))
        assertFalse(UprNetworkPolicy.isUprIpv4("10.2.1"))
        assertFalse(UprNetworkPolicy.isUprIpv4("10.2.1.999"))
        assertFalse(UprNetworkPolicy.isUprIpv4("no-es-ip"))
        assertFalse(UprNetworkPolicy.isUprIpv4(null))
    }

    @Test
    fun isUprWifiAcceptsAddressOrDns() {
        assertTrue(UprNetworkPolicy.isUprWifi(listOf("10.2.10.20"), emptyList()))
        assertTrue(UprNetworkPolicy.isUprWifi(emptyList(), listOf("10.2.144.1")))
        assertFalse(UprNetworkPolicy.isUprWifi(listOf("192.168.0.2"), listOf("8.8.8.8")))
        assertTrue(snapshot().isUpr)
        assertFalse(snapshot(isWifi = false).isUpr)
        assertFalse(
            snapshot(addresses = listOf("192.168.1.20"), dnsServers = listOf("8.8.8.8")).isUpr,
        )
    }

    @Test
    fun requiresUprWifiForDefaultAndCampusHosts() {
        assertTrue(UprNetworkPolicy.requiresUprWifi(null))
        assertTrue(UprNetworkPolicy.requiresUprWifi("proxy.upr.edu.cu"))
        assertTrue(UprNetworkPolicy.requiresUprWifi("PROXY.UPR.EDU.CU."))
        assertTrue(UprNetworkPolicy.requiresUprWifi("intranet.upr.edu.cu"))
        assertFalse(UprNetworkPolicy.requiresUprWifi("proxy.example.com"))
        assertFalse(UprNetworkPolicy.requiresUprWifi("10.2.1.80"))
    }

    @Test
    fun allowsVpnKeepsUprOnlyOnUprWifi() {
        val upr = snapshot()
        assertFalse(UprNetworkPolicy.allowsVpn(null, "proxy.upr.edu.cu"))
        assertFalse(UprNetworkPolicy.allowsVpn(snapshot(isWifi = false), "proxy.upr.edu.cu"))
        assertFalse(
            UprNetworkPolicy.allowsVpn(
                snapshot(addresses = listOf("192.168.1.20"), dnsServers = emptyList()),
                "proxy.upr.edu.cu",
            ),
        )
        assertTrue(UprNetworkPolicy.allowsVpn(upr, "proxy.upr.edu.cu"))
        assertTrue(
            UprNetworkPolicy.allowsVpn(
                snapshot(hasInternet = false, validated = false),
                "proxy.upr.edu.cu",
            ),
        )
        assertFalse(UprNetworkPolicy.allowsVpn(snapshot(isWifi = false), "proxy.example.com"))
        assertTrue(UprNetworkPolicy.allowsVpn(snapshot(validated = false), "proxy.example.com"))
        assertFalse(
            UprNetworkPolicy.allowsVpn(snapshot(hasInternet = false), "proxy.example.com"),
        )
    }

    @Test
    fun portalLoginOnlyWhenUprPendingValidation() {
        assertTrue(UprNetworkPolicy.canAttemptPortalLogin(snapshot(validated = false)))
        assertFalse(UprNetworkPolicy.canAttemptPortalLogin(snapshot(validated = true)))
        assertFalse(
            UprNetworkPolicy.canAttemptPortalLogin(
                snapshot(
                    validated = false,
                    addresses = listOf("192.168.1.20"),
                    dnsServers = emptyList(),
                ),
            ),
        )
        assertFalse(UprNetworkPolicy.canAttemptPortalLogin(null))
    }

    @Test
    fun evaluateStopsWhenInactiveOrBoundNetworkLost() {
        val upr = snapshot()
        assertEquals(
            UprNetworkPolicy.Action.Ignore,
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.LOST,
                upr,
                true,
                "proxy.upr.edu.cu",
                active = false,
                boundLost = true,
            ),
        )
        assertEquals(
            UprNetworkPolicy.Action.Stop(UprNetworkPolicy.StopReason.NO_UPR_WIFI),
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.LOST,
                upr,
                true,
                "proxy.upr.edu.cu",
                active = true,
                boundLost = true,
            ),
        )
    }

    @Test
    fun evaluateStopsOnNonUprOrChangedNetwork() {
        assertEquals(
            UprNetworkPolicy.Action.Stop(UprNetworkPolicy.StopReason.NO_UPR_WIFI),
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.AVAILABLE,
                snapshot(isWifi = false),
                true,
                "proxy.upr.edu.cu",
                active = true,
            ),
        )
        assertEquals(
            UprNetworkPolicy.Action.Stop(UprNetworkPolicy.StopReason.NO_UPR_WIFI),
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.AVAILABLE,
                null,
                true,
                "proxy.upr.edu.cu",
                active = true,
            ),
        )
        assertEquals(
            UprNetworkPolicy.Action.Stop(UprNetworkPolicy.StopReason.NETWORK_CHANGED),
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.CAPABILITIES_CHANGED,
                snapshot(),
                sameNetwork = false,
                serverHost = "proxy.upr.edu.cu",
                active = true,
            ),
        )
    }

    @Test
    fun evaluateReauthsPendingUprAndKeepsValidated() {
        assertEquals(
            UprNetworkPolicy.Action.Reauth,
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.AVAILABLE,
                snapshot(validated = false),
                true,
                "proxy.upr.edu.cu",
                active = true,
            ),
        )
        assertEquals(
            UprNetworkPolicy.Action.Keep,
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.CAPABILITIES_CHANGED,
                snapshot(validated = true),
                true,
                "proxy.upr.edu.cu",
                active = true,
            ),
        )
        assertEquals(
            UprNetworkPolicy.Action.Keep,
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.CAPABILITIES_CHANGED,
                snapshot(validated = false),
                true,
                "proxy.example.com",
                active = true,
            ),
        )
        assertEquals(
            UprNetworkPolicy.Action.Stop(UprNetworkPolicy.StopReason.NO_UPR_WIFI),
            UprNetworkPolicy.evaluateNetworkEvent(
                UprNetworkPolicy.Event.CAPABILITIES_CHANGED,
                snapshot(hasInternet = false, validated = false),
                true,
                "proxy.example.com",
                active = true,
            ),
        )
    }
}
