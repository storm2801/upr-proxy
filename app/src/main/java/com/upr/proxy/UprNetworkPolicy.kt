package com.upr.proxy

/**
 * Política pura de red para decidir cuándo la VPN puede estar activa.
 *
 * La app solo debe mantener el túnel cuando la red activa es la WiFi de la UPR
 * (o una WiFi permitida para un servidor de desarrollo) y nunca sobre datos
 * móviles. Sin dependencias Android para probarla en la JVM.
 */
object UprNetworkPolicy {
    const val DEFAULT_PROXY_HOST = "proxy.upr.edu.cu"

    data class Snapshot(
        val isWifi: Boolean,
        val hasInternet: Boolean,
        val validated: Boolean,
        val addresses: List<String> = emptyList(),
        val dnsServers: List<String> = emptyList(),
    ) {
        /** WiFi con direcciones o DNS del rango 10.2.0.0/16 de la UPR. */
        val isUpr: Boolean
            get() = isWifi && isUprWifi(addresses, dnsServers)
    }

    enum class Event { AVAILABLE, LOST, CAPABILITIES_CHANGED }

    enum class StopReason { NO_UPR_WIFI, NETWORK_CHANGED }

    sealed class Action {
        data object Ignore : Action()
        data object Keep : Action()
        data object Reauth : Action()
        data class Stop(val reason: StopReason) : Action()
    }

    /** La red de la UPR usa 10.2.0.0/16 (proxy, DNS y clientes). */
    fun isUprIpv4(raw: String?): Boolean {
        val clean = raw?.trim()?.substringBefore('%') ?: return false
        val octets = DirectRoutePolicy.parseIpv4(clean) ?: return false
        return octets[0] == 10 && octets[1] == 2
    }

    fun isUprWifi(addresses: List<String>, dnsServers: List<String>): Boolean =
        addresses.any(::isUprIpv4) || dnsServers.any(::isUprIpv4)

    /** El servidor por defecto y los hosts UPR exigen la WiFi de la UPR. */
    fun requiresUprWifi(serverHost: String?): Boolean {
        val host = DirectRoutePolicy.normalizeHost(serverHost) ?: return true
        return host == DEFAULT_PROXY_HOST || host.endsWith(".upr.edu.cu")
    }

    /** ¿La red activa permite mantener la VPN para este servidor? */
    fun allowsVpn(snapshot: Snapshot?, serverHost: String?): Boolean {
        if (snapshot == null || !snapshot.isWifi) return false
        return if (requiresUprWifi(serverHost)) {
            snapshot.isUpr
        } else {
            snapshot.hasInternet
        }
    }

    /** ¿Conviene intentar login automático del portal cautivo? */
    fun canAttemptPortalLogin(snapshot: Snapshot?): Boolean {
        return snapshot != null && snapshot.isUpr && !snapshot.validated
    }

    /**
     * Decide qué hacer ante un evento del callback de red.
     *
     * - Si la red activa deja de ser WiFi/UPR: se detiene la VPN.
     * - Si cambia el identificador de red: se detiene para no seguir atado a la
     *   WiFi anterior.
     * - Si la red perdida es la propia red atada al túnel: se detiene aunque
     *   Android todavía no haya actualizado `activeNetwork`.
     * - Si sigue la misma WiFi UPR y el portal no está validado: se reintenta
     *   el login del portal sin tocar el túnel.
     */
    fun evaluateNetworkEvent(
        event: Event,
        snapshot: Snapshot?,
        sameNetwork: Boolean,
        serverHost: String?,
        active: Boolean,
        boundLost: Boolean = false,
    ): Action {
        if (!active) return Action.Ignore
        if (boundLost) return Action.Stop(StopReason.NO_UPR_WIFI)
        if (!allowsVpn(snapshot, serverHost)) {
            return Action.Stop(StopReason.NO_UPR_WIFI)
        }
        if (!sameNetwork) {
            return Action.Stop(StopReason.NETWORK_CHANGED)
        }
        val snap = snapshot ?: return Action.Stop(StopReason.NO_UPR_WIFI)
        if (event != Event.LOST && !snap.validated && requiresUprWifi(serverHost)) {
            return Action.Reauth
        }
        return Action.Keep
    }
}
