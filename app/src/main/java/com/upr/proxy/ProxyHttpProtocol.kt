package com.upr.proxy

import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Construcción y lectura pura de peticiones CONNECT hacia el proxy HTTP.
 *
 * Se comparte entre el puente SOCKS5, la prueba de conexión y las pruebas JVM.
 */
object ProxyHttpProtocol {
    const val STATUS_OK = 200
    const val STATUS_FORBIDDEN = 403
    const val STATUS_PROXY_AUTH_REQUIRED = 407
    const val STATUS_SERVICE_UNAVAILABLE = 503

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    data class Status(val code: Int, val line: String)

    @JvmStatic
    fun basicAuthHeader(user: String?, pass: String?): String? {
        if (user.isNullOrEmpty()) return null
        val raw = "$user:${pass ?: ""}"
        return "Basic " + Base64.getEncoder().encodeToString(raw.toByteArray(StandardCharsets.UTF_8))
    }

    fun formatTarget(host: String, port: Int): String {
        val safeHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        return "$safeHost:$port"
    }

    fun buildConnectRequest(host: String, port: Int, authHeader: String? = null): ByteArray {
        val target = formatTarget(host, port)
        val request = buildString {
            append("CONNECT ").append(target).append(" HTTP/1.1\r\n")
            append("Host: ").append(target).append("\r\n")
            append("Proxy-Connection: keep-alive\r\n")
            append("Connection: keep-alive\r\n")
            append("User-Agent: ").append(USER_AGENT).append("\r\n")
            append("Accept: text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8\r\n")
            append("Accept-Language: es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7\r\n")
            if (authHeader != null) {
                append("Proxy-Authorization: ").append(authHeader).append("\r\n")
            }
            append("\r\n")
        }
        return request.toByteArray(StandardCharsets.UTF_8)
    }

    fun parseStatusLine(line: String?): Status? {
        val raw = line?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val parts = raw.split(Regex("\\s+"), limit = 3)
        if (parts.size < 2 || !parts[0].startsWith("HTTP/", ignoreCase = true)) return null
        val code = parts[1].toIntOrNull() ?: return null
        if (code !in 100..599) return null
        return Status(code, raw)
    }

    fun isSuccess(status: Status?): Boolean = status != null && status.code in 200..299

    fun isAuthRequired(status: Status?): Boolean = status?.code == STATUS_PROXY_AUTH_REQUIRED

    fun isTransientUnavailable(status: Status?): Boolean = status?.code == STATUS_SERVICE_UNAVAILABLE

    /** El proxy rechazó una IP literal con 403: puede querer el hostname. */
    fun shouldRetryAsHostname(status: Status?, targetIsIpLiteral: Boolean): Boolean =
        status?.code == STATUS_FORBIDDEN && targetIsIpLiteral
}
