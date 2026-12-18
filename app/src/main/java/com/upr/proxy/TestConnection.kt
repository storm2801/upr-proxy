package com.upr.proxy

import android.os.Handler
import android.os.Looper
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hace una prueba de CONNECT contra el proxy HTTP sin activar la VPN.
 * Sirve para diagnosticar credenciales / accesibilidad antes de conectar.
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
        ERROR
    }

    class Result(
        @JvmField val ok: Boolean,
        @JvmField val status: Status,
        @JvmField val message: String,
    )

    fun interface Callback {
        fun onResult(result: Result)
    }

    @JvmStatic
    fun run(host: String, port: Int, user: String?, pass: String?, cb: Callback) {
        if (running.getAndSet(true)) {
            cb.onResult(Result(false, Status.ERROR, "Ya hay una prueba en curso"))
            return
        }

        pool.submit {
            val result = try {
                val ok = test(host, port, user, pass)
                if (ok) {
                    Result(true, Status.OK, "✅ El proxy responde y acepta tus credenciales")
                } else {
                    Result(false, Status.REJECTED, "❌ El proxy respondió pero rechazó la petición")
                }
            } catch (_: ProxyAuthException) {
                Result(false, Status.AUTH_FAILED, "❌ Usuario o contraseña incorrectos")
            } catch (_: java.net.SocketTimeoutException) {
                Result(false, Status.UNREACHABLE, "❌ Timeout: el proxy no responde (¿estás en la red de la UPR?)")
            } catch (_: java.net.UnknownHostException) {
                Result(false, Status.UNREACHABLE, "❌ No se pudo resolver $host (¿estás en la red de la UPR?)")
            } catch (_: java.net.ConnectException) {
                Result(false, Status.UNREACHABLE, "❌ No se pudo conectar a $host:$port")
            } catch (e: Exception) {
                Result(false, Status.ERROR, "❌ Error: ${e.javaClass.simpleName} — ${e.message}")
            } finally {
                running.set(false)
            }

            ui.post { cb.onResult(result) }
        }
    }

    /**
     * Comprueba el proxy y devuelve el motivo exacto del fallo.
     * No toca el flag [running] ni publica callbacks.
     */
    @JvmStatic
    fun check(
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: android.net.Network?,
    ): Result {
        return try {
            val ok = test(host, port, user, pass, timeoutMs, network)
            if (ok) {
                Result(true, Status.OK, "✅ El proxy responde y acepta tus credenciales")
            } else {
                Result(false, Status.REJECTED, "❌ El proxy respondió pero rechazó la petición")
            }
        } catch (_: ProxyAuthException) {
            Result(false, Status.AUTH_FAILED, "❌ Usuario o contraseña incorrectos")
        } catch (_: java.net.SocketTimeoutException) {
            Result(false, Status.UNREACHABLE, "❌ Timeout: el proxy no responde (¿estás en la red de la UPR?)")
        } catch (_: java.net.UnknownHostException) {
            Result(false, Status.UNREACHABLE, "❌ No se pudo resolver $host (¿estás en la red de la UPR?)")
        } catch (_: java.net.ConnectException) {
            Result(false, Status.UNREACHABLE, "❌ No se pudo conectar a $host:$port")
        } catch (e: Exception) {
            L.i(TAG, "Prueba falló: ${e.javaClass.simpleName}${if (e.message == null) "" else " — ${e.message}"}")
            Result(false, Status.ERROR, "❌ Error: ${e.javaClass.simpleName} — ${e.message}")
        }
    }

    /**
     * Prueba síncrona y rápida, pensada para el login automático del portal.
     */
    @JvmStatic
    fun probe(host: String, port: Int, user: String?, pass: String?, timeoutMs: Int): Boolean {
        return probe(host, port, user, pass, timeoutMs, null)
    }

    /**
     * Igual que [probe] con timeout, pero puede atar el socket a una red concreta
     * (por ejemplo, la WiFi de la UPR) para que la comprobación no se vaya por datos móviles.
     */
    @JvmStatic
    fun probe(
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: android.net.Network?,
    ): Boolean {
        return check(host, port, user, pass, timeoutMs, network).ok
    }

    @Throws(Exception::class)
    private fun test(host: String, port: Int, user: String?, pass: String?): Boolean {
        return test(host, port, user, pass, TIMEOUT_MS, null)
    }

    @Throws(Exception::class)
    private fun test(
        host: String,
        port: Int,
        user: String?,
        pass: String?,
        timeoutMs: Int,
        network: android.net.Network?,
    ): Boolean {
        // Si el host es el dominio, probar primero el dominio y luego la IP directa
        if ("proxy.upr.edu.cu" == host) {
            return try {
                testDirecto("proxy.upr.edu.cu", port, user, pass, timeoutMs, network)
            } catch (e: ProxyAuthException) {
                // El proxy respondió 407: las credenciales son incorrectas.
                // No reintentar por IP porque ocultaría el motivo real del fallo.
                throw e
            } catch (e: Exception) {
                L.i(TAG, "Dominio falló (${e.message}), probando IP directa 10.2.1.80")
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
        network: android.net.Network?,
    ): Boolean {
        L.i(TAG, "Probando contra $host:$port")

        val s = Socket()
        try {
            if (network != null) {
                try {
                    network.bindSocket(s)
                } catch (e: Exception) {
                    L.w(TAG, "No se pudo atar el socket a la red: ${e.message}")
                }
            }
            s.connect(InetSocketAddress(host, port), timeoutMs)
            s.soTimeout = timeoutMs

            val out: OutputStream = s.getOutputStream()
            val input: InputStream = s.getInputStream()

            val sb = StringBuilder()
            sb.append("CONNECT ").append(HOST_TEST).append(":").append(PORT_TEST).append(" HTTP/1.1\r\n")
            sb.append("Host: ").append(HOST_TEST).append(":").append(PORT_TEST).append("\r\n")
            if (user != null && user.isNotEmpty()) {
                val cred = "$user:${pass ?: ""}"
                val auth = "Basic " + android.util.Base64.encodeToString(cred.toByteArray(), android.util.Base64.NO_WRAP)
                sb.append("Proxy-Authorization: ").append(auth).append("\r\n")
            }
            sb.append("Proxy-Connection: Keep-Alive\r\n")
            sb.append("\r\n")
            out.write(sb.toString().toByteArray(Charsets.UTF_8))
            out.flush()

            val statusLine = readLine(input)
            L.i(TAG, "Respuesta del proxy: $statusLine")

            if (statusLine == null) return false

            if (statusLine.contains(" 200 ")) return true
            if (statusLine.contains(" 407 ")) throw ProxyAuthException()

            // Consumir cabeceras para no dejar colgado el socket
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
            }

            return false
        } finally {
            try { s.close() } catch (_: Exception) {}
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
            if (sb.length > 4096) break
        }
        return if (sb.isEmpty()) null else sb.toString()
    }

    private class ProxyAuthException : Exception("Credenciales rechazadas")
}
