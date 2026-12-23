package com.upr.proxy

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Acceso HTTPS al manifiesto y a los APK, con redirecciones restringidas. */
object UpdateNetwork {
    const val MAX_MANIFEST_BYTES = 64 * 1024
    const val MAX_SIGNATURE_BYTES = 4 * 1024
    private const val MAX_REDIRECTS = 10
    private const val USER_AGENT = "UPRProxy-Android"

    /** Error HTTP definitivo o transitorio; el descargador decide si reintenta. */
    class HttpStatusException(val statusCode: Int, message: String) : IOException(message)

    /** Fallo que no se arregla reintentando: host, redirección o validación. */
    class NonRetryableException(message: String) : IOException(message)

    class Response(
        val stream: InputStream,
        val statusCode: Int,
        val contentLength: Long,
        private val closer: () -> Unit,
    ) : Closeable {
        override fun close() {
            try {
                stream.close()
            } catch (_: Exception) {
            }
            try {
                closer()
            } catch (_: Exception) {
            }
        }
    }

    /** Solo `https://github.com` y subdominios de `githubusercontent.com`. */
    @JvmStatic
    fun isAllowedGithubUrl(url: URL): Boolean {
        if (!url.protocol.equals("https", ignoreCase = true)) return false
        if (url.userInfo != null) return false
        if (url.port != -1 && url.port != 443) return false
        val host = url.host.lowercase(Locale.US)
        return host == "github.com" ||
            (host.length > ".githubusercontent.com".length && host.endsWith(".githubusercontent.com"))
    }

    @JvmStatic
    fun isRedirect(code: Int): Boolean =
        code == 301 || code == 302 || code == 303 || code == 307 || code == 308

    @JvmStatic
    @Throws(IOException::class)
    fun fetchBytes(ctx: Context, urlStr: String, accept: String, limit: Int, timeoutMs: Int): ByteArray {
        open(ctx, urlStr, accept, timeoutMs, timeoutMs, -1).use { response ->
            return readLimited(response.stream, limit)
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > limit) throw NonRetryableException("La respuesta supera el tamaño permitido")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * Abre una conexión de lectura. `rangeFrom >= 0` pide `Range: bytes=N-`.
     * La respuesta solo puede ser 200 o 206 y todas las redirecciones deben
     * permanecer en hosts de GitHub.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun open(
        ctx: Context,
        urlStr: String,
        accept: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        rangeFrom: Long,
    ): Response {
        val initial = try {
            URL(urlStr)
        } catch (_: Exception) {
            throw NonRetryableException("URL de actualización inválida")
        }
        if (!isAllowedGithubUrl(initial)) {
            throw NonRetryableException("Host de actualización no permitido")
        }

        if (CampusHttp.shouldUseProxy(ctx)) {
            L.i("UpdateNetwork", "Consultando GitHub a través del proxy de la UPR")
            val response = CampusHttp.open(
                ctx,
                initial.toString(),
                accept,
                connectTimeoutMs,
                readTimeoutMs,
                rangeFrom,
            )
            if (response.statusCode != 200 && response.statusCode != 206) {
                val code = response.statusCode
                response.close()
                throw HttpStatusException(code, "HTTP $code")
            }
            return Response(response.stream, response.statusCode, response.contentLength) {
                response.close()
            }
        }

        var current = initial
        for (redirects in 0..MAX_REDIRECTS) {
            if (!isAllowedGithubUrl(current)) {
                throw NonRetryableException("Host de actualización no permitido")
            }
            val rawConnection = try {
                current.openConnection()
            } catch (_: Exception) {
                throw NonRetryableException("Conexión de actualización inválida")
            }
            val conn = rawConnection as? HttpURLConnection
                ?: throw NonRetryableException("Conexión de actualización inválida")
            try {
                conn.connectTimeout = connectTimeoutMs
                conn.readTimeout = readTimeoutMs
                conn.instanceFollowRedirects = false
                conn.requestMethod = "GET"
                conn.setRequestProperty("Accept", accept)
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.setRequestProperty("Accept-Encoding", "identity")
                if (rangeFrom >= 0) conn.setRequestProperty("Range", "bytes=$rangeFrom-")
                val code = conn.responseCode
                if (isRedirect(code)) {
                    val location = conn.getHeaderField("Location")
                    if (location.isNullOrBlank()) {
                        throw NonRetryableException("Redirección sin destino")
                    }
                    val next = try {
                        URL(current, location)
                    } catch (_: Exception) {
                        throw NonRetryableException("Redirección inválida")
                    }
                    if (!isAllowedGithubUrl(next)) {
                        throw NonRetryableException("Redirección a un host no permitido")
                    }
                    conn.disconnect()
                    current = next
                    continue
                }
                if (code != 200 && code != 206) {
                    throw HttpStatusException(code, "HTTP $code")
                }
                val stream = conn.inputStream
                return Response(stream, code, conn.contentLengthLong) { conn.disconnect() }
            } catch (error: Exception) {
                try {
                    conn.disconnect()
                } catch (_: Exception) {
                }
                if (error is IOException) throw error
                throw IOException(error.message ?: "Error de red", error)
            }
        }
        throw NonRetryableException("Demasiadas redirecciones")
    }
}
