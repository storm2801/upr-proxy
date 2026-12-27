package com.upr.proxy

import android.content.Context
import android.net.Network
import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Cliente HTTP(S) mínimo que sale a través del proxy de la UPR.
 *
 * La app está excluida de su propia VPN, así que en la WiFi de la UPR no
 * puede llegar a GitHub directamente: necesita el proxy corporativo con
 * las mismas credenciales del usuario. Se usa solo para las actualizaciones.
 */
class CampusHttp private constructor() {

    class Response(
        @JvmField val stream: InputStream,
        @JvmField val contentLength: Long,
        @JvmField val statusCode: Int,
        @JvmField val statusLine: String?,
        @JvmField val redirectUrl: String?,
    ) : Closeable {
        override fun close() {
            try {
                stream.close()
            } catch (_: IOException) {
            }
        }
    }

    private class ProxyAuthException : Exception("Usuario o contraseña del proxy incorrectos")

    /** Decodifica transfer-encoding: chunked. */
    internal class ChunkedInputStream(private val input: InputStream) : InputStream() {
        private var remaining: Long = 0
        private var done = false
        private var needCrlf = false

        @Throws(IOException::class)
        private fun nextChunk() {
            if (done || remaining > 0) return
            if (needCrlf) {
                readLineAscii(input)
                needCrlf = false
            }
            var line = readLineAscii(input)
            if (line == null) {
                done = true
                return
            }
            val semi = line.indexOf(';')
            if (semi >= 0) line = line.substring(0, semi)
            line = line.trim()
            val size = try {
                line.toLong(16)
            } catch (e: Exception) {
                throw IOException("Chunk inválido: $line")
            }
            if (size == 0L) {
                while (true) {
                    val trailer = readLineAscii(input) ?: break
                    if (trailer.isEmpty()) break
                }
                done = true
                remaining = 0
                return
            }
            remaining = size
            needCrlf = true
        }

        @Throws(IOException::class)
        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n == -1) -1 else (one[0].toInt() and 0xFF)
        }

        @Throws(IOException::class)
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (done) return -1
            if (len == 0) return 0
            nextChunk()
            if (done) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = input.read(b, off, toRead)
            if (n == -1) throw IOException("Chunk truncado")
            remaining -= n.toLong()
            return n
        }

        @Throws(IOException::class)
        override fun close() {
            input.close()
        }
    }

    companion object {
        private const val TAG = "CampusHttp"
        private const val DEFAULT_PROXY = "proxy.upr.edu.cu"
        private const val FALLBACK_PROXY_IP = "10.2.1.80"
        private const val USER_AGENT = "UPRProxy-Android"

        @JvmStatic
        fun shouldUseProxy(ctx: Context): Boolean {
            return try {
                PortalLogin.isOnUprNetwork(ctx)
            } catch (_: Exception) {
                false
            }
        }

        @JvmStatic
        @Throws(IOException::class)
        fun readString(response: Response): String {
            response.stream.use { input ->
                ByteArrayOutputStream().use { out ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        out.write(buf, 0, n)
                    }
                    return String(out.toByteArray(), StandardCharsets.UTF_8)
                }
            }
        }

        @JvmStatic
        @JvmOverloads
        @Throws(Exception::class)
        fun open(
            ctx: Context,
            urlStr: String,
            accept: String,
            connectTimeoutMs: Int,
            readTimeoutMs: Int,
            rangeFrom: Long = -1L,
        ): Response {
            val prefs = SecurePrefs.get(ctx)
            var host = prefs.getString("server", DEFAULT_PROXY)
            if (host.isNullOrBlank()) host = DEFAULT_PROXY
            host = host.trim()
            val port = try {
                prefs.getString("port", "8080")?.toInt() ?: 8080
            } catch (_: Exception) {
                8080
            }
            val user = prefs.getString("user", "") ?: ""
            val pass = prefs.getString("password", "") ?: ""

            val candidates = if (DEFAULT_PROXY == host) {
                arrayOf(host, FALLBACK_PROXY_IP)
            } else {
                arrayOf(host)
            }

            val network = NetworkProbe.uprWifiNetwork(ctx)
                ?: throw IOException("No hay WiFi de la UPR para consultar las actualizaciones")

            var lastError: Exception? = null
            for (candidate in candidates) {
                try {
                    return openFollowing(
                        URL(urlStr),
                        accept,
                        connectTimeoutMs,
                        readTimeoutMs,
                        rangeFrom,
                        candidate,
                        port,
                        user,
                        pass,
                        network,
                    )
                } catch (e: ProxyAuthException) {
                    throw UpdateNetwork.NonRetryableException(e.message ?: "Credenciales del proxy incorrectas")
                } catch (e: Exception) {
                    lastError = e
                    L.w(TAG, "No se pudo salir por $candidate:$port: ${e.message}")
                }
            }
            throw lastError ?: IOException("No se pudo conectar al proxy de la UPR")
        }

        @Throws(Exception::class)
        private fun openFollowing(
            url: URL,
            accept: String,
            connectTimeoutMs: Int,
            readTimeoutMs: Int,
            rangeFrom: Long,
            proxyHost: String,
            proxyPort: Int,
            user: String,
            pass: String,
            network: Network,
        ): Response {
            if (!UpdateNetwork.isAllowedGithubUrl(url)) {
                throw UpdateNetwork.NonRetryableException("Host de actualización no permitido")
            }
            var current = url
            for (redirects in 0..10) {
                val response = requestOnce(
                    current,
                    accept,
                    connectTimeoutMs,
                    readTimeoutMs,
                    rangeFrom,
                    proxyHost,
                    proxyPort,
                    user,
                    pass,
                    network,
                )
                val redirectUrl = response.redirectUrl
                if (redirectUrl != null) {
                    val code = response.statusCode
                    response.close()
                    if (!UpdateNetwork.isRedirect(code)) {
                        throw UpdateNetwork.HttpStatusException(code, "HTTP $code")
                    }
                    val next = try {
                        URL(current, redirectUrl)
                    } catch (_: Exception) {
                        throw UpdateNetwork.NonRetryableException("Redirección inválida")
                    }
                    if (!UpdateNetwork.isAllowedGithubUrl(next)) {
                        throw UpdateNetwork.NonRetryableException("Redirección a un host no permitido")
                    }
                    current = next
                    continue
                }
                if (response.statusCode != 200 && response.statusCode != 206) {
                    val code = response.statusCode
                    val status = response.statusLine
                    response.close()
                    throw UpdateNetwork.HttpStatusException(
                        code,
                        "HTTP $code" + if (status != null) " ($status)" else "",
                    )
                }
                return response
            }
            throw UpdateNetwork.NonRetryableException("Demasiadas redirecciones")
        }

        @Throws(Exception::class)
        private fun requestOnce(
            url: URL,
            accept: String,
            connectTimeoutMs: Int,
            readTimeoutMs: Int,
            rangeFrom: Long,
            proxyHost: String,
            proxyPort: Int,
            user: String,
            pass: String,
            network: Network,
        ): Response {
            val tls = "https".equals(url.protocol, ignoreCase = true)
            val targetHost = url.host
            val targetPort = if (url.port != -1) url.port else url.defaultPort

            var socket: Socket = Socket()
            try {
                try {
                    network.bindSocket(socket)
                } catch (e: Exception) {
                    throw IOException("No se pudo atar la descarga a la WiFi de la UPR", e)
                }
                val proxyAddress = if (DirectRoutePolicy.parseIpv4(proxyHost) != null) {
                    InetAddress.getByName(proxyHost)
                } else {
                    NetworkProbe.resolveOnNetwork(network, proxyHost).firstOrNull()
                        ?: throw IOException("No se pudo resolver el proxy de la UPR")
                }
                socket.connect(InetSocketAddress(proxyAddress, proxyPort), connectTimeoutMs)
                socket.soTimeout = readTimeoutMs
                socket.tcpNoDelay = true

                if (tls) {
                    val out: OutputStream = socket.getOutputStream()
                    val tunnelIn: InputStream = socket.getInputStream()
                    val connect = StringBuilder()
                    connect.append("CONNECT ").append(targetHost).append(':')
                        .append(targetPort).append(" HTTP/1.1\r\n")
                    connect.append("Host: ").append(targetHost).append(':')
                        .append(targetPort).append("\r\n")
                    if (user.isNotEmpty()) {
                        val cred = "$user:$pass"
                        val auth = "Basic " + Base64.encodeToString(
                            cred.toByteArray(StandardCharsets.UTF_8),
                            Base64.NO_WRAP,
                        )
                        connect.append("Proxy-Authorization: ").append(auth).append("\r\n")
                    }
                    connect.append("Proxy-Connection: Keep-Alive\r\n\r\n")
                    out.write(connect.toString().toByteArray(StandardCharsets.UTF_8))
                    out.flush()

                    val status = readLineAscii(tunnelIn)
                    while (true) {
                        val line = readLineAscii(tunnelIn) ?: break
                        if (line.isEmpty()) break
                    }
                    if (status == null) throw IOException("El proxy cerró la conexión")
                    if (status.contains(" 407 ")) throw ProxyAuthException()
                    if (!status.contains(" 200 ")) {
                        throw IOException("El proxy rechazó el túnel: $status")
                    }

                    val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                        .createSocket(socket, targetHost, targetPort, true) as SSLSocket
                    val params: SSLParameters = ssl.sslParameters
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    ssl.sslParameters = params
                    ssl.soTimeout = readTimeoutMs
                    ssl.startHandshake()
                    socket = ssl
                }

                val out: OutputStream = socket.getOutputStream()
                val input: InputStream = BufferedInputStream(socket.getInputStream())
                val path = url.file?.takeIf { it.isNotEmpty() } ?: "/"
                val hostHeader = targetHost + if (url.port != -1) ":${url.port}" else ""
                val req = StringBuilder()
                req.append("GET ").append(path).append(" HTTP/1.1\r\n")
                req.append("Host: ").append(hostHeader).append("\r\n")
                req.append("User-Agent: ").append(USER_AGENT).append("\r\n")
                req.append("Accept: ").append(accept).append("\r\n")
                req.append("Accept-Encoding: identity\r\n")
                if (rangeFrom >= 0) {
                    req.append("Range: bytes=").append(rangeFrom).append("-\r\n")
                }
                req.append("Connection: close\r\n\r\n")
                out.write(req.toString().toByteArray(StandardCharsets.UTF_8))
                out.flush()

                val statusLine = readLineAscii(input)
                    ?: throw IOException("Respuesta vacía del servidor")
                val code = parseStatusCode(statusLine)
                var contentLength = -1L
                var chunked = false
                var location: String? = null
                while (true) {
                    val line = readLineAscii(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx <= 0) continue
                    val name = line.substring(0, idx).trim().lowercase(Locale.US)
                    val value = line.substring(idx + 1).trim()
                    when (name) {
                        "content-length" -> {
                            contentLength = try {
                                value.toLong()
                            } catch (_: Exception) {
                                contentLength
                            }
                        }
                        "transfer-encoding" -> {
                            if (value.lowercase(Locale.US).contains("chunked")) chunked = true
                        }
                        "location" -> location = value
                    }
                }

                if (code == 407) throw ProxyAuthException()
                val body: InputStream = if (chunked) ChunkedInputStream(input) else input
                return Response(body, if (chunked) -1L else contentLength, code, statusLine, location)
            } catch (e: Exception) {
                try {
                    socket.close()
                } catch (_: Exception) {
                }
                throw e
            }
        }

        private fun parseStatusCode(statusLine: String): Int {
            val parts = statusLine.split(" ")
            if (parts.size >= 2) {
                return try {
                    parts[1].toInt()
                } catch (_: Exception) {
                    -1
                }
            }
            return -1
        }

        @Throws(IOException::class)
        private fun readLineAscii(input: InputStream): String? {
            val buf = ByteArrayOutputStream()
            while (true) {
                val c = input.read()
                if (c == -1) break
                if (c == '\n'.code) break
                if (c != '\r'.code) buf.write(c)
                if (buf.size() > 8192) break
            }
            if (buf.size() == 0) return null
            return String(buf.toByteArray(), StandardCharsets.US_ASCII)
        }
    }
}
