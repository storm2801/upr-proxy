package com.upr.proxy

import java.util.Locale

/**
 * Política de rutas directas del puente SOCKS5.
 *
 * Los destinos de la red interna de la UPR salen directamente por la WiFi
 * (el proxy corporativo solo alcanza Internet) y el resto pasa por el proxy.
 * Las reglas son puras para poder probarlas en la JVM.
 */
class DirectRoutePolicy(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class CachedRoute(val host: String, val expiresAt: Long)

    private val cache = object : LinkedHashMap<String, CachedRoute>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedRoute>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    /**
     * ¿El destino debe salir directo por la red local?
     *
     * - Cualquier host de `upr.edu.cu` o uno de sus subdominios.
     * - Cualquier IPv4 de los rangos privados/enlace local que también
     *   evade el proxy en la app de escritorio.
     * - Una IP ya resuelta para un host de la UPR mientras su entrada siga
     *   vigente (útil si el navegador reutiliza la IP literal).
     */
    @Synchronized
    fun isDirect(host: String?): Boolean {
        val h = normalizeHost(host) ?: return false
        if (isUprHostname(h)) return true
        val octets = parseIpv4(h)
        if (octets != null && isPrivateIpv4(octets)) return true
        return cachedHost(h) != null
    }

    /** Guarda una IP resuelta para un host UPR durante [ttlMs]. */
    @Synchronized
    fun rememberResolved(host: String?, address: String?) {
        val h = normalizeHost(host) ?: return
        if (!isUprHostname(h)) return
        val ip = normalizeHost(address) ?: return
        if (parseIpv4(ip) == null) return
        cache[ip] = CachedRoute(h, now() + ttlMs)
    }

    /** Host UPR asociado a una IP cacheada, o null si no existe o expiró. */
    @Synchronized
    fun cachedHost(address: String?): String? {
        val ip = normalizeHost(address) ?: return null
        val entry = cache[ip] ?: return null
        if (entry.expiresAt <= now()) {
            cache.remove(ip)
            return null
        }
        return entry.host
    }

    @Synchronized
    fun cacheSize(): Int = cache.size

    companion object {
        const val DEFAULT_TTL_MS = 10 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 256

        /** Minúsculas, sin espacios exteriores ni punto final de FQDN. */
        @JvmStatic
        fun normalizeHost(host: String?): String? {
            if (host == null) return null
            val normalized = host.trim().lowercase(Locale.US).trimEnd('.')
            return normalized.ifEmpty { null }
        }

        /** `upr.edu.cu` o cualquier subdominio real suyo. */
        @JvmStatic
        fun isUprHostname(host: String?): Boolean {
            val h = normalizeHost(host) ?: return false
            return h == "upr.edu.cu" || h.endsWith(".upr.edu.cu")
        }

        /** Convierte un IPv4 literal en sus 4 octetos; null si no es válido. */
        @JvmStatic
        fun parseIpv4(host: String?): IntArray? {
            val h = normalizeHost(host) ?: return null
            val parts = h.split('.')
            if (parts.size != 4) return null
            val octets = IntArray(4)
            for (i in 0 until 4) {
                val part = parts[i]
                if (part.isEmpty() || part.length > 3) return null
                for (c in part) {
                    if (c !in '0'..'9') return null
                }
                val value = part.toIntOrNull() ?: return null
                if (value !in 0..255) return null
                octets[i] = value
            }
            return octets
        }

        /** Rangos privados y enlace local, iguales a `BYPASS_NETWORKS` de escritorio. */
        @JvmStatic
        fun isPrivateIpv4(octets: IntArray): Boolean {
            if (octets.size != 4) return false
            return when (octets[0]) {
                10 -> true
                172 -> octets[1] in 16..31
                192 -> octets[1] == 168
                169 -> octets[1] == 254
                else -> false
            }
        }

        /**
         * Ordena y limpia direcciones resueltas: IPv4 primero (el túnel y el
         * proxy de la UPR son IPv4), luego IPv6; sin duplicados ni entradas
         * que no sean literales IP.
         */
        @JvmStatic
        fun orderAddresses(addresses: List<String>): List<String> {
            val seen = HashSet<String>()
            val ipv4 = ArrayList<String>()
            val ipv6 = ArrayList<String>()
            for (raw in addresses) {
                val h = normalizeHost(raw) ?: continue
                if (!seen.add(h)) continue
                if (parseIpv4(h) != null) {
                    ipv4 += h
                } else if (isIpv6Literal(h)) {
                    ipv6 += h
                }
            }
            return ipv4 + ipv6
        }

        private fun isIpv6Literal(host: String): Boolean {
            if (!host.contains(':')) return false
            for (c in host) {
                val ok = c in '0'..'9' || c in 'a'..'f' || c == ':' || c == '.' || c == '%'
                if (!ok) return false
            }
            return true
        }
    }
}
