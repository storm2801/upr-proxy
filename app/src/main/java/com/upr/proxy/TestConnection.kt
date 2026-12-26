package com.upr.proxy

import android.content.Context
import android.net.Network
import android.os.Handler
import android.os.Looper
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hace una prueba de CONNECT contra el proxy HTTP sin activar la VPN.
 * Sirve para diagnosticar credenciales / accesibilidad antes de conectar.
 *
 * Los mensajes para el usuario son instructivos y en español; el detalle
 * técnico (código HTTP, excepción, host) se escribe solo en el registro.
 */
object TestConnection {

    private const val TAG = "TestConnection"
    private const val TIMEOUT_MS = 8000
    private const val HOST_TEST = "www.google.com"
    private const val PORT_TEST = 443

    private val pool = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    enum class Status {
        OK,
        AUTH_FAILED,
        UNREACHABLE,
        REJECTED,
        ERROR,
    }

    class Result(
        @JvmField val ok: Boolean,
        @JvmField val status: Status,
        @JvmField val message: String,
    )

    fun interface Callback {
        fun onResult(result: Result)
    }

    /**
     * Prueba asíncrona para la UI. Solo usa una WiFi permitida para [host];
     * nunca sale por datos móviles.
     */
    @JvmStatic
    fun run(
        ctx: Context,
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        cb: Callback,
    ) {
        if (running.getAndSet(true)) {
            cb.onResult(Result(false, Status.ERROR, ConnectionMessages.VERIFY_ERROR))
            return
        }

        val app = ctx.applicationContext
        pool.submit {
            val result = try {
                val network = NetworkProbe.allowedWifiNetwork(app, host)
                if (network == null) {
                    L.w(TAG, "Prueba sin WiFi permitida para $host")
                    Result(false, Status.UNREACHABLE, ConnectionMessages.noNetworkFor(host))
                } else {
                    check(host, port, user, pass, TIMEOUT_MS, network)
                }
            } catch (e: Exception) {
                L.w(TAG, "No se pudo ejecutar la prueba: ${e.javaClass.simpleName}")
                Result(false, Status.ERROR, ConnectionMessages.VERIFY_ERROR)
            } finally {
                running.set(false)
            }

            ui.post { cb.onResult(result) }
        }
    }

    /**
     * Comprueba el proxy y devuelve el motivo orientado al usuario.
     * No toca el flag [running] ni publica callbacks.
     */
    @JvmStatic
    fun check(
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: Network?,
    ): Result {
        if (user.isNullOrBlank()) {
            return Result(false, Status.AUTH_FAILED, ConnectionMessages.MISSING_CREDENTIALS)
        }
        if (network == null) {
            L.w(TAG, "Comprobación rechazada: no hay WiFi permitida para $host")
            return Result(false, Status.UNREACHABLE, ConnectionMessages.noNetworkFor(host))
        }
        return try {
            val ok = test(host, port, user, pass, timeoutMs, network)
            if (ok) {
                Result(true, Status.OK, ConnectionMessages.PROXY_VERIFIED)
            } else {
                Result(false, Status.REJECTED, ConnectionMessages.PROXY_REJECTED)
            }
        } catch (_: ProxyAuthException) {
            L.i(TAG, "El proxy rechazó las credenciales (407)")
            Result(false, Status.AUTH_FAILED, ConnectionMessages.AUTH_FAILED)
        } catch (e: SocketTimeoutException) {
            L.w(TAG, "Tiempo de espera agotado con $host:$port (${e.javaClass.simpleName})")
            Result(false, Status.UNREACHABLE, ConnectionMessages.PROXY_UNREACHABLE)
        } catch (e: UnknownHostException) {
            L.w(TAG, "No se pudo resolver $host (${e.javaClass.simpleName})")
            Result(false, Status.UNREACHABLE, ConnectionMessages.PROXY_UNREACHABLE)
        } catch (e: ConnectException) {
            L.w(TAG, "No se pudo conectar a $host:$port (${e.javaClass.simpleName})")
            Result(false, Status.UNREACHABLE, ConnectionMessages.PROXY_UNREACHABLE)
        } catch (e: IOException) {
            L.w(TAG, "Fallo de red al comprobar $host:$port (${e.javaClass.simpleName})")
            Result(false, Status.UNREACHABLE, ConnectionMessages.PROXY_UNREACHABLE)
        } catch (e: Exception) {
            L.w(TAG, "Prueba falló (${e.javaClass.simpleName})")
            Result(false, Status.ERROR, ConnectionMessages.VERIFY_ERROR)
        }
    }

    /**
     * Prueba síncrona y rápida, pensada para el login automático del portal.
     */
    @JvmStatic
    fun probe(
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: Network?,
    ): Boolean = check(host, port, user, pass, timeoutMs, network).ok

    @Throws(Exception::class)
    private fun test(
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: Network,
    ): Boolean {
        // Si el host es el dominio, probar primero el dominio y luego la IP directa
        if ("proxy.upr.edu.cu".equals(host, ignoreCase = true)) {
            return try {
                testDirecto("proxy.upr.edu.cu", port, user, pass, timeoutMs, network)
            } catch (e: ProxyAuthException) {
                // El proxy respondió 407: las credenciales son incorrectas.
                // No reintentar por IP porque ocultaría el motivo real del fallo.
                throw e
            } catch (e: Exception) {
                L.i(TAG, "Dominio falló (${e.javaClass.simpleName}), probando IP directa 10.2.1.80")
                testDirecto("10.2.1.80", port, user, pass, timeoutMs, network)
            }
        }
        return testDirecto(host, port, user, pass, timeoutMs, network)
    }

    @Throws(Exception::class)
    private fun testDirecto(
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: Network,
    ): Boolean {
        L.i(TAG, "Probando contra $host:$port")

        val addresses = resolve(host, network)
        if (addresses.isEmpty()) throw UnknownHostException(host)
        val ordered = addresses.sortedBy { if (it is Inet4Address) 0 else 1 }.take(3)

        var lastError: Exception? = null
        for (address in ordered) {
            try {
                return testAddress(address, port, user, pass, timeoutMs, network)
            } catch (e: ProxyAuthException) {
                throw e
            } catch (e: SocketTimeoutException) {
                lastError = e
                L.w(TAG, "Timeout con $host → ${address.hostAddress}:$port")
            } catch (e: Exception) {
                lastError = e
                L.w(TAG, "Fallo conectando $host → ${address.hostAddress}:$port (${e.javaClass.simpleName})")
            }
        }
        throw lastError ?: IOException("Sin respuesta del proxy")
    }

    @Throws(Exception::class)
    private fun resolve(host: String, network: Network): List<InetAddress> {
        if (DirectRoutePolicy.parseIpv4(host) != null) {
            return listOf(InetAddress.getByName(host))
        }
        return NetworkProbe.resolveOnNetwork(network, host).toList()
    }

    @Throws(Exception::class)
    private fun testAddress(
        address: InetAddress,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: Network,
    ): Boolean {
        val s = Socket()
        try {
            try {
                network.bindSocket(s)
            } catch (e: Exception) {
                throw IOException("No se pudo atar la prueba a la WiFi", e)
            }
            s.connect(InetSocketAddress(address, port), timeoutMs)
            s.soTimeout = timeoutMs

            val out = s.getOutputStream()
            val input: InputStream = s.getInputStream()

            val request = ProxyHttpProtocol.buildConnectRequest(
                HOST_TEST,
                PORT_TEST,
                ProxyHttpProtocol.basicAuthHeader(user, pass),
            )
            out.write(request)
            out.flush()

            val statusLine = readLine(input)
            val status = ProxyHttpProtocol.parseStatusLine(statusLine)
            L.i(TAG, "Respuesta del proxy: ${status?.line ?: "sin respuesta"}")

            if (status == null) throw IOException("Respuesta vacía del proxy")
            if (ProxyHttpProtocol.isAuthRequired(status)) throw ProxyAuthException()
            if (ProxyHttpProtocol.isSuccess(status)) return true

            // Consumir cabeceras para no dejar colgado el socket
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
            }
            return false
        } finally {
            try {
                s.close()
            } catch (_: Exception) {
            }
        }
    }

    @Throws(Exception::class)
    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == -1) break
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
            if (sb.length > 8192) break
        }
        return if (sb.isEmpty()) null else sb.toString()
    }

    private class ProxyAuthException : Exception("Credenciales rechazadas")
}
