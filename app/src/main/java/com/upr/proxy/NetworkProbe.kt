package com.upr.proxy

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import java.net.InetAddress

/**
 * Envoltorio Android delgado de la política pura [UprNetworkPolicy]: lee el
 * estado de las redes y elige solo redes WiFi permitidas para este servidor.
 */
object NetworkProbe {
    private const val TAG = "NetworkProbe"

    fun connectivity(ctx: Context): ConnectivityManager? =
        ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun snapshot(
        cm: ConnectivityManager?,
        network: Network?,
    ): UprNetworkPolicy.Snapshot? {
        if (cm == null || network == null) return null
        return try {
            val caps = cm.getNetworkCapabilities(network) ?: return null
            val lp = cm.getLinkProperties(network)
            UprNetworkPolicy.Snapshot(
                isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                addresses = lp?.linkAddresses?.mapNotNull { it.address?.hostAddress }.orEmpty(),
                dnsServers = lp?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty(),
            )
        } catch (e: Exception) {
            L.w(TAG, "No se pudo leer la red activa: ${e.javaClass.simpleName}")
            null
        }
    }

    fun activeSnapshot(ctx: Context): UprNetworkPolicy.Snapshot? {
        val cm = connectivity(ctx) ?: return null
        return snapshot(cm, cm.activeNetwork)
    }

    fun activeSnapshot(cm: ConnectivityManager?): UprNetworkPolicy.Snapshot? =
        snapshot(cm, cm?.activeNetwork)

    /**
     * Mejor WiFi que cumple la política para [serverHost]. Nunca devuelve una
     * red móvil ni una WiFi que no sea la de la UPR cuando el servidor es UPR.
     */
    fun allowedWifiNetwork(ctx: Context, serverHost: String?): Network? {
        val cm = connectivity(ctx) ?: return null
        return allowedWifiNetwork(cm, serverHost)
    }

    fun allowedWifiNetwork(cm: ConnectivityManager?, serverHost: String?): Network? {
        if (cm == null) return null
        var best: Network? = null
        var bestScore = -1
        try {
            for (network in cm.allNetworks) {
                val snap = snapshot(cm, network) ?: continue
                if (!UprNetworkPolicy.allowsVpn(snap, serverHost)) continue
                val score = (if (snap.validated) 4 else 0) +
                    (if (snap.hasInternet) 2 else 0) +
                    (if (snap.isUpr) 1 else 0)
                if (score > bestScore) {
                    best = network
                    bestScore = score
                }
            }
        } catch (e: Exception) {
            L.w(TAG, "No se pudieron listar las redes: ${e.javaClass.simpleName}")
        }
        return best
    }

    /** WiFi de la UPR (10.2.0.0/16 en direcciones o DNS), si está conectada. */
    fun uprWifiNetwork(ctx: Context): Network? {
        val cm = connectivity(ctx) ?: return null
        var best: Network? = null
        var bestScore = -1
        try {
            for (network in cm.allNetworks) {
                val snap = snapshot(cm, network) ?: continue
                if (!snap.isUpr) continue
                val score = (if (snap.validated) 4 else 0) + (if (snap.hasInternet) 2 else 0)
                if (score > bestScore) {
                    best = network
                    bestScore = score
                }
            }
        } catch (e: Exception) {
            L.w(TAG, "No se pudieron listar las redes: ${e.javaClass.simpleName}")
        }
        return best
    }

    fun uprWifiSnapshot(ctx: Context): UprNetworkPolicy.Snapshot? {
        val cm = connectivity(ctx) ?: return null
        val network = uprWifiNetwork(ctx) ?: return null
        return snapshot(cm, network)
    }

    /**
     * Devuelve la red activa solo si cumple la política para [serverHost].
     * Si es móvil o una WiFi no permitida, devuelve null.
     */
    fun activeNetworkAllowed(ctx: Context, serverHost: String?): Network? {
        val cm = connectivity(ctx) ?: return null
        val active = cm.activeNetwork ?: return null
        val snap = snapshot(cm, active) ?: return null
        return if (UprNetworkPolicy.allowsVpn(snap, serverHost)) active else null
    }

    /**
     * Resuelve nombres usando la red indicada desde Android 10. En versiones
     * anteriores usa el resolver del sistema, pero solo tras validar la WiFi.
     */
    fun resolveOnNetwork(network: Network?, host: String): Array<InetAddress> {
        if (network == null) throw java.io.IOException("No hay una red WiFi permitida")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return network.getAllByName(host)
        }
        return InetAddress.getAllByName(host)
    }
}
