package com.upr.proxy

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionMessagesTest {

    @Test
    fun noNetworkMessageDependsOnServerType() {
        assertEquals(
            ConnectionMessages.NO_UPR_WIFI,
            ConnectionMessages.noNetworkFor("proxy.upr.edu.cu"),
        )
        assertEquals(
            ConnectionMessages.NO_WIFI_CUSTOM,
            ConnectionMessages.noNetworkFor("proxy.example.com"),
        )
    }

    @Test
    fun networkStopMessageUsesReasonAndServerType() {
        assertEquals(
            ConnectionMessages.NETWORK_LOST,
            ConnectionMessages.networkStopMessage(
                UprNetworkPolicy.StopReason.NO_UPR_WIFI,
                "proxy.upr.edu.cu",
            ),
        )
        assertEquals(
            ConnectionMessages.NETWORK_CHANGED,
            ConnectionMessages.networkStopMessage(
                UprNetworkPolicy.StopReason.NETWORK_CHANGED,
                "proxy.upr.edu.cu",
            ),
        )
        assertEquals(
            ConnectionMessages.NETWORK_LOST_CUSTOM,
            ConnectionMessages.networkStopMessage(
                UprNetworkPolicy.StopReason.NO_UPR_WIFI,
                "proxy.example.com",
            ),
        )
        assertEquals(
            ConnectionMessages.NETWORK_CHANGED_CUSTOM,
            ConnectionMessages.networkStopMessage(
                UprNetworkPolicy.StopReason.NETWORK_CHANGED,
                "proxy.example.com",
            ),
        )
        assertEquals(
            ConnectionMessages.NETWORK_LOST,
            ConnectionMessages.networkStopMessage(null, "proxy.upr.edu.cu"),
        )
    }
}
