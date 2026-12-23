package com.upr.proxy

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import org.amnezia.awg.hevtunnel.TProxyService
import java.io.File
import java.io.FileWriter
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Orquestador del túnel. Arranca el puente SOCKS5→HTTP, escribe la
 * config YAML y llama a la librería nativa. El shutdown se ejecuta
 * en un hilo aparte con timeout para que NUNCA bloquee al servicio.
 */
class ProxyForwarder @JvmOverloads constructor(
    private val context: Context,
    private val vpnInterface: ParcelFileDescriptor,
    private val proxyHost: String,
    port: String?,
    private val proxyUser: String?,
    private val proxyPassword: String?,
    private val listener: Listener? = null,
) : Runnable {

    fun interface Listener {
        /** Se llama si el motor nativo se cae después de arrancar. */
        fun onRuntimeError(message: String)
    }

    @Volatile private var bridge: Socks5HttpBridge? = null
    private val startupDone = CountDownLatch(1)
    private val nativeCallDone = CountDownLatch(1)
    @Volatile private var started = false
    @Volatile private var nativeStartRequested = false
    @Volatile var startupError: String? = null
        private set
    @Volatile private var shutdownRequested = false

    private val proxyPort: Int = port?.toIntOrNull() ?: 8080

    /** Red WiFi física preferida para salir directo y llegar al proxy de la UPR. */
    @Suppress("DEPRECATION")
    private fun findWifiNetwork(): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        var fallback: Network? = null
        try {
            for (network in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return network
                if (fallback == null) fallback = network
            }
        } catch (e: Exception) {
            L.w(TAG, "No se pudieron listar redes WiFi: ${e.javaClass.simpleName}")
        }
        return fallback
    }

    private fun bindSocketToWifi(socket: Socket) {
        val network = findWifiNetwork() ?: return
        try {
            network.bindSocket(socket)
        } catch (e: Exception) {
            L.w(TAG, "No se pudo atar socket a WiFi: ${e.javaClass.simpleName}")
        }
    }

    private fun resolveHostOnWifi(host: String): Array<InetAddress> {
        val wifi = findWifiNetwork()
        if (wifi != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return wifi.getAllByName(host)
            } catch (e: Exception) {
                L.w(TAG, "DNS por WiFi falló para $host: ${e.javaClass.simpleName}")
            }
        }
        return InetAddress.getAllByName(host)
    }

    /**
     * Espera a que el puente local esté listo antes de considerar la VPN
     * conectada. Devuelve false si el puente no pudo arrancar.
     */
    fun awaitStart(timeoutMs: Long): Boolean {
        try {
            startupDone.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return false
        }
        return started && startupError == null && !shutdownRequested
    }

    override fun run() {
        var localBridge: Socks5HttpBridge? = null
        try {
            if (shutdownRequested) return

            // Resolver el proxy real: intentar dominio, luego IP directa
            var realHost = proxyHost
            try {
                java.net.InetAddress.getByName(proxyHost)
                L.i(TAG, "Dominio resuelve OK: $proxyHost")
            } catch (e: Exception) {
                L.w(TAG, "Dominio $proxyHost no resuelve, usando IP directa 10.2.1.80")
                realHost = "10.2.1.80"
            }

            if (shutdownRequested) return

            val b = Socks5HttpBridge(
                realHost,
                proxyPort,
                proxyUser,
                proxyPassword,
                bindToWifi = { socket -> bindSocketToWifi(socket) },
                resolveHost = { name -> resolveHostOnWifi(name) },
            )
            localBridge = b
            bridge = b
            b.start()
            L.i(TAG, "Puente SOCKS5→HTTP iniciado en 127.0.0.1:1080")

            if (shutdownRequested) return

            val cfg = File(context.cacheDir, "hev.yaml")
            FileWriter(cfg).use { w ->
                w.write("tunnel:\n")
                w.write("  mtu: 1280\n")  // Fix: igualado al TUN
                w.write("  ipv4: 10.0.0.2\n")
                // Solo IPv4: el proxy corporativo (squid) devolvía 503 para
                // CONNECT a direcciones IPv6, rompiendo apps como Facebook.
                w.write("socks5:\n")
                w.write("  port: 1080\n")
                w.write("  address: 127.0.0.1\n")
                w.write("  udp: false\n\n")
                // Fake-IP DNS: hev intercepta consultas DNS y responde con IPs
                // ficticias 198.18.0.x. Cuando llega un CONNECT a esa IP,
                // reescribe el destino al hostname real (SOCKS5 ATYP=domain).
                // Asi el proxy UPR recibe hostname:443 y no IP:443, que es
                // lo unico que acepta. Permite Google, YouTube, Chrome.
                w.write("mapdns:\n")
                w.write("  address: 10.0.0.1\n")
                w.write("  port: 53\n")
                w.write("  network: 198.18.0.0\n")
                w.write("  netmask: 255.255.0.0\n")
                w.write("  cache-size: 10000\n")
                w.write("misc:\n")
                w.write("  task-stack-size: 20480\n")
                w.write("  connect-timeout: 10000\n")
                w.write("  read-write-timeout: 60000\n")
                w.write("  log-file: stderr\n")
                w.write("  log-level: warn\n")
                w.write("  limit-nofile: 65535\n")
            }

            val tunFd = vpnInterface.fd
            synchronized(this) {
                if (shutdownRequested) return
                L.i(TAG, "Llamando TProxyStartService(fd=$tunFd)")
                nativeStartRequested = true
            }
            // TProxyStartService solo crea el hilo nativo y vuelve enseguida;
            // que retorne NO significa que el motor se haya detenido.
            TProxyService.TProxyStartService(cfg.absolutePath, tunFd)
            L.i(TAG, "TProxyStartService iniciado")

            synchronized(this) {
                if (!shutdownRequested) {
                    started = true
                    startupDone.countDown()
                }
            }
        } catch (t: Throwable) {
            L.e(TAG, "Error arrancando el túnel", t)
            if (!shutdownRequested) {
                startupError = t.message ?: t.javaClass.simpleName
                startupDone.countDown()
            }
        } finally {
            nativeCallDone.countDown()
            startupDone.countDown()
            val b = localBridge
            if (!started && b != null) {
                try { b.stop() } catch (ignored: Throwable) {}
                if (bridge == b) bridge = null
            }
        }
    }

    /**
     * Llamar al detener el servicio VPN.
     * Se ejecuta en un hilo aparte con timeout para no bloquear nunca.
     */
    fun shutdown() {
        val shouldStopNative = synchronized(this) {
            shutdownRequested = true
            nativeStartRequested
        }
        startupDone.countDown()

        // Cerrar primero el puente local para liberar el puerto 1080 antes
        // de que un nuevo intento de conexión pueda volver a usarlo.
        val b = bridge
        bridge = null
        if (b != null) {
            try { b.stop() } catch (e: Throwable) {
                L.w(TAG, "Error deteniendo el puente: ${e.message}")
            }
        }

        val t = Thread({
            try {
                if (shouldStopNative) {
                    // Esperar a que TProxyStartService haya creado el hilo
                    // nativo antes de pedirle que se detenga.
                    try { nativeCallDone.await(1000, TimeUnit.MILLISECONDS) }
                    catch (e: InterruptedException) { Thread.currentThread().interrupt() }
                    L.i(TAG, "Deteniendo motor nativo…")
                    TProxyService.TProxyStopService()
                    L.i(TAG, "TProxyStopService OK")
                }
            } catch (e: Throwable) {
                L.w(TAG, "TProxyStopService falló: ${e.message}")
            } finally {
                startupDone.countDown()
            }
        }, "forwarder-shutdown").apply { isDaemon = true }
        t.start()

        try {
            t.join(SHUTDOWN_TIMEOUT_MS.toLong())
            if (t.isAlive) {
                L.w(
                    TAG,
                    "Shutdown tardó más de $SHUTDOWN_TIMEOUT_MS ms, continuando sin esperar",
                )
            }
        } catch (ignored: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        startupDone.countDown()
    }

    companion object {
        private const val TAG = "ProxyForwarder"
        private const val SHUTDOWN_TIMEOUT_MS = 3000
    }
}
