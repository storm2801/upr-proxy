package com.upr.proxy

import android.content.Context
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Inicia sesión automáticamente en el portal cautivo de la UPR.
 *
 * El portal usa pfSense y acepta un POST con los campos auth_user/auth_pass.
 * Una vez autenticado, el dispositivo (por IP/MAC) obtiene acceso a internet
 * durante el resto del día, por lo que no hace falta repetirlo en cada
 * conexión. Solo se intenta cuando la WiFi parece ser la de la UPR y la red
 * todavía no está validada por Android.
 */
class PortalLogin private constructor() {

    fun interface Callback {
        fun onResult(result: Result)
    }

    class Result @JvmOverloads internal constructor(
        @JvmField val ok: Boolean,
        @JvmField val message: String,
        @JvmField val authRejected: Boolean = false,
    )

    private class PostResult @JvmOverloads constructor(
        val ok: Boolean,
        val detail: String,
        val authRejected: Boolean = false,
    )

    companion object {
        private const val TAG = "PortalLogin"
        private const val PORTAL_HOST = "upr-wifi.upr.edu.cu"
        private const val PORTAL_URL =
            "https://upr-wifi.upr.edu.cu:8003/index.php?zone=upr_wifi"
        private const val PORTAL_ZONE = "upr_wifi"
        private const val REDIR_URL = "http://intranet.upr.edu.cu/"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

        private const val POST_CONNECT_TIMEOUT_MS = 5000
        private const val POST_READ_TIMEOUT_MS = 6000
        private const val PROBE_TIMEOUT_MS = 2500

        private val pool = Executors.newSingleThreadExecutor()
        private val ui = Handler(Looper.getMainLooper())
        private val running = AtomicBoolean(false)

        @Volatile
        private var trustFactory: SSLSocketFactory? = null

        // ---------------------------------------------------------------- estado

        /** ¿La WiFi actual parece la red de la UPR? (direcciones/DNS 10.2.x.x). */
        @JvmStatic
        fun isOnUprNetwork(ctx: Context): Boolean = NetworkProbe.uprWifiNetwork(ctx) != null

        /** ¿Android ya validó la red (no hay portal pendiente)? */
        @JvmStatic
        fun isNetworkValidated(ctx: Context): Boolean =
            NetworkProbe.uprWifiSnapshot(ctx)?.validated == true

        /** Solo intentamos el login si estamos en la UPR y el portal sigue pendiente. */
        @JvmStatic
        fun canAttemptAutoLogin(ctx: Context): Boolean {
            val snapshot = NetworkProbe.uprWifiSnapshot(ctx) ?: return false
            return UprNetworkPolicy.canAttemptPortalLogin(snapshot)
        }

        @JvmStatic
        fun needsLogin(ctx: Context): Boolean {
            return canAttemptAutoLogin(ctx)
        }

        // ---------------------------------------------------------------- login

        /**
         * Intenta autenticar el portal. Bloquea el hilo actual, así que debe
         * llamarse desde un hilo de trabajo.
         *
         * @param verifyTimeoutMs cuánto esperar a que el portal confirme la sesión.
         */
        @JvmStatic
        @Synchronized
        fun ensureAccess(
            ctx: Context,
            host: String,
            port: Int,
            user: String?,
            pass: String?,
            verifyTimeoutMs: Long,
        ): Result {
            if (user.isNullOrBlank() || pass == null) {
                return Result(false, ConnectionMessages.MISSING_CREDENTIALS)
            }

            val cm = NetworkProbe.connectivity(ctx)
                ?: return Result(false, ConnectionMessages.PORTAL_NETWORK_ERROR)

            val wifi = NetworkProbe.uprWifiNetwork(ctx)
                ?: return Result(false, ConnectionMessages.PORTAL_NO_WIFI)
            val snapshot = NetworkProbe.snapshot(cm, wifi)
                ?: return Result(false, ConnectionMessages.PORTAL_NETWORK_ERROR)

            // Si el proxy ya responde, no hace falta tocar el portal. Esto evita
            // iniciar sesión de más cuando Android todavía no marcó la red como
            // validada pero el acceso ya está concedido.
            val pre = TestConnection.check(host, port, user, pass, PROBE_TIMEOUT_MS, wifi)
            if (pre.status == TestConnection.Status.AUTH_FAILED) {
                L.i(TAG, "El proxy rechazó las credenciales (407): ${pre.status}")
                return Result(false, ConnectionMessages.PORTAL_REJECTED, true)
            }
            if (pre.ok) {
                L.i(TAG, "El proxy ya responde; no se necesita login del portal")
                return Result(true, ConnectionMessages.PORTAL_ALREADY_ACTIVE)
            }
            if (snapshot.validated) {
                L.i(TAG, "Red validada pero el proxy no responde (${pre.status})")
                return Result(false, ConnectionMessages.PORTAL_NETWORK_NOT_ACCESSIBLE)
            }

            val post = postLogin(wifi, user, pass)
            if (!post.ok) {
                return Result(false, post.detail, post.authRejected)
            }

            val deadline = SystemClock.elapsedRealtime() + maxOf(3000L, verifyTimeoutMs)
            while (SystemClock.elapsedRealtime() < deadline) {
                val check = TestConnection.check(host, port, user, pass, PROBE_TIMEOUT_MS, wifi)
                if (check.status == TestConnection.Status.AUTH_FAILED) {
                    L.i(TAG, "Credenciales rechazadas por el proxy tras el login del portal")
                    return Result(false, ConnectionMessages.PORTAL_REJECTED, true)
                }
                if (check.ok) {
                    L.i(TAG, "Portal autenticado (proxy accesible)")
                    return Result(true, "Sesión de intranet iniciada.")
                }
                try {
                    Thread.sleep(700)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }

            return Result(false, ConnectionMessages.PORTAL_SESSION_PENDING)
        }

        /** Versión asíncrona: el callback siempre se entrega en el hilo principal. */
        @JvmStatic
        fun loginAsync(
            ctx: Context,
            host: String,
            port: Int,
            user: String?,
            pass: String?,
            cb: Callback,
        ) {
            if (!running.compareAndSet(false, true)) {
                ui.post { cb.onResult(Result(false, "Ya hay un inicio de sesión en curso.")) }
                return
            }

            val app = ctx.applicationContext
            pool.submit {
                var result: Result
                try {
                    result = ensureAccess(app, host, port, user, pass, 15000)
                } catch (t: Throwable) {
                    L.e(TAG, "Error en login del portal", t)
                    result = Result(false, ConnectionMessages.PORTAL_LOGIN_ERROR)
                } finally {
                    running.set(false)
                }

                val fResult = result
                ui.post { cb.onResult(fResult) }
            }
        }

        // ---------------------------------------------------------------- HTTP

        private fun postLogin(network: Network, user: String, pass: String): PostResult {
            var conn: HttpsURLConnection? = null
            try {
                val url = URL(PORTAL_URL)
                conn = network.openConnection(url) as HttpsURLConnection
                trustFactory()?.let { conn!!.sslSocketFactory = it }
                conn!!.hostnameVerifier = uprHostVerifier()

                conn!!.connectTimeout = POST_CONNECT_TIMEOUT_MS
                conn!!.readTimeout = POST_READ_TIMEOUT_MS
                conn!!.instanceFollowRedirects = false
                conn!!.useCaches = false
                conn!!.requestMethod = "POST"
                conn!!.doOutput = true
                conn!!.setRequestProperty("User-Agent", USER_AGENT)
                conn!!.setRequestProperty(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                )
                conn!!.setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                conn!!.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn!!.setRequestProperty("Referer", PORTAL_URL)
                conn!!.setRequestProperty("Connection", "close")

                val body = "auth_user=" + urlEncode(user) +
                    "&auth_pass=" + urlEncode(pass) +
                    "&zone=" + urlEncode(PORTAL_ZONE) +
                    "&redirurl=" + urlEncode(REDIR_URL) +
                    "&accept=Continue"
                val bodyBytes = body.toByteArray(Charsets.UTF_8)
                conn!!.setFixedLengthStreamingMode(bodyBytes.size)

                conn!!.outputStream.use { os: OutputStream ->
                    os.write(bodyBytes)
                    os.flush()
                }

                val code = conn!!.responseCode
                val response = readBody(if (code >= 400) conn!!.errorStream else conn!!.inputStream)
                L.i(TAG, "POST portal → HTTP $code" + if (response.isEmpty()) "" else " (${response.length} bytes)")

                if (code >= 400) {
                    return PostResult(false, ConnectionMessages.PORTAL_ERROR)
                }

                val lower = response.lowercase(Locale.US)
                val lowerUser = user.lowercase(Locale.US)
                val formAgain = lower.contains("name=\"auth_user\"") ||
                    lower.contains("name='auth_user'") ||
                    lower.contains("id=\"auth_user\"")
                val errorText = lower.contains("invalid") ||
                    lower.contains("incorrect") ||
                    lower.contains("denied") ||
                    lower.contains("authentication failed") ||
                    lower.contains("login failed") ||
                    lower.contains("usuario o contraseña") ||
                    lower.contains("usuario o contrasena") ||
                    lower.contains("autenticación fallida") ||
                    lower.contains("autenticacion fallida") ||
                    lower.contains("contraseña incorrecta") ||
                    lower.contains("contrasena incorrecta") ||
                    lower.contains("usuario incorrecto")
                if (formAgain && errorText) {
                    return PostResult(false, ConnectionMessages.PORTAL_REJECTED, true)
                }

                // Algunos portales devuelven la página de login al fallar sin un
                // texto claro. Si el formulario vuelve y no hubo redirección,
                // seguimos adelante: la verificación con el proxy decide.
                if (formAgain && code == HttpURLConnection.HTTP_OK && lower.contains(lowerUser)) {
                    L.w(TAG, "El portal devolvió el formulario; se verificará con el proxy")
                }

                return PostResult(true, "Petición de login enviada.")
            } catch (e: Exception) {
                L.w(TAG, "No se pudo enviar el login al portal: ${e.javaClass.simpleName}")
                return PostResult(false, ConnectionMessages.PORTAL_UNREACHABLE)
            } finally {
                if (conn != null) {
                    try {
                        conn.disconnect()
                    } catch (_: Exception) {
                    }
                }
            }
        }

        private fun readBody(input: InputStream?): String {
            if (input == null) return ""
            return try {
                input.use { ins ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val n = ins.read(buf)
                        if (n == -1 || total >= 65536) break
                        out.write(buf, 0, n)
                        total += n
                    }
                    String(out.toByteArray(), Charsets.UTF_8)
                }
            } catch (_: Exception) {
                ""
            }
        }

        private fun urlEncode(value: String?): String {
            return try {
                URLEncoder.encode(value ?: "", "UTF-8")
            } catch (_: Exception) {
                ""
            }
        }

        private fun trustFactory(): SSLSocketFactory? {
            val existing = trustFactory
            if (existing != null) return existing
            return try {
                val managers: Array<TrustManager> = arrayOf(object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
                })
                val context = SSLContext.getInstance("TLS")
                context.init(null, managers, SecureRandom())
                val f = context.socketFactory
                trustFactory = f
                f
            } catch (e: Exception) {
                L.w(TAG, "No se pudo preparar TLS: ${e.message}")
                null
            }
        }

        /**
         * El portal usa un certificado que Android no valida por defecto, igual
         * que el WebView. Aceptamos solo hosts del dominio upr.edu.cu.
         */
        private fun uprHostVerifier(): HostnameVerifier {
            return HostnameVerifier { hostname, _ ->
                if (hostname == null) return@HostnameVerifier false
                val h = hostname.lowercase(Locale.US)
                h == PORTAL_HOST || h.endsWith(".upr.edu.cu")
            }
        }

    }
}
