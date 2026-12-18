package com.upr.proxy

import android.util.Base64
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Servidor SOCKS5 local que reenvía todas las conexiones al proxy HTTP
 * corporativo usando CONNECT + Proxy-Authorization.
 *
 * Actualiza ProxyStatus en tiempo real y cierra agresivamente todos los
 * sockets abiertos en stop() para que la desconexión sea inmediata.
 */
class Socks5HttpBridge(
    private val httpProxyHost: String?,
    private val httpProxyPort: Int,
    user: String?,
    pass: String?,
) {
    companion object {
        private const val TAG = "Socks5HttpBridge"
        private const val LISTEN_PORT = 1080
        private const val BUFFER_SIZE = 8192
        private const val CONNECT_TIMEOUT_MS = 8000
        /** Reintentos ante 503 Service Unavailable (transitorio por congestión del proxy). */
        private const val MAX_RETRIES_503 = 2
        private const val RETRY_BACKOFF_MS = 300L
    }

    private val authHeader: String? = if (!user.isNullOrEmpty()) {
        val cred = "$user:${pass ?: ""}"
        "Basic " + Base64.encodeToString(cred.toByteArray(), Base64.NO_WRAP)
    } else {
        null
    }

    /** IP directa por si el DNS del dominio de la UPR falla en tiempo de ejecución. */
    private val fallbackHost: String? = if (httpProxyHost != null && httpProxyHost.endsWith("upr.edu.cu")) "10.2.1.80" else null

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val workers = Executors.newCachedThreadPool()
    private val running = AtomicBoolean(false)
    private val openSockets: MutableSet<Socket> = Collections.synchronizedSet(HashSet())

    // ---- Reverse DNS: convierte IPs en hostnames para que el proxy acepte ----
    private val reverseDnsCache: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 512
        }
    )

    /** IPs de hosts UPR resueltos hoy, con caducidad para no fijarlos para siempre. */
    private val uprIpCache: MutableMap<String, Pair<String, Long>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Pair<String, Long>>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, Long>>?): Boolean = size > 256
        }
    )

    private fun isIpLiteral(s: String?): Boolean {
        if (s.isNullOrEmpty()) return false
        for (i in s.indices) {
            val c = s[i]
            if (!(Character.isDigit(c) || c == '.' || c == ':' || (c in 'a'..'f') || (c in 'A'..'F'))) {
                return false
            }
        }
        return true
    }

    private fun resolveHostname(ipOrHost: String): String {
        if (!isIpLiteral(ipOrHost)) return ipOrHost

        val cached = reverseDnsCache[ipOrHost]
        if (cached != null) return cached

        try {
            val addr = java.net.InetAddress.getByName(ipOrHost)
            val canon = addr.canonicalHostName
            if (canon != null && canon.isNotEmpty()
                && !isIpLiteral(canon)
                && canon != ipOrHost
                && canon.contains(".")
            ) {
                L.i(TAG, "Reverse DNS: $ipOrHost -> $canon")
                reverseDnsCache[ipOrHost] = canon
                return canon
            }
        } catch (e: Exception) {
            L.w(TAG, "Reverse DNS fallo para $ipOrHost: ${e.message}")
        }

        reverseDnsCache[ipOrHost] = ipOrHost
        return ipOrHost
    }

    private fun isUprHostname(host: String): Boolean {
        return host == "upr.edu.cu" || host.endsWith(".upr.edu.cu")
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0..3) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3) return null
            val value = part.toIntOrNull() ?: return null
            if (value < 0 || value > 255) return null
            octets[i] = value
        }
        return octets
    }

    /** Rangos privados/enlace local: nunca deben salir por el proxy corporativo. */
    private fun isPrivateIpv4(o: IntArray): Boolean {
        return o[0] == 10 ||
            (o[0] == 172 && o[1] in 16..31) ||
            (o[0] == 192 && o[1] == 168) ||
            (o[0] == 169 && o[1] == 254)
    }

    /**
     * Destinos de la red interna de la UPR salen directamente por la WiFi:
     * el proxy corporativo solo alcanza Internet, no la intranet.
     * La app está excluida de la VPN, así que este socket no entra en el túnel.
     */
    private fun isDirectUprTarget(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        val h = host.lowercase(Locale.US).trim().trimEnd('.')
        if (isUprHostname(h)) return true

        val octets = parseIpv4(h) ?: return false
        if (isPrivateIpv4(octets)) return true

        val entry = uprIpCache[h] ?: return false
        if (entry.second < System.currentTimeMillis()) {
            uprIpCache.remove(h)
            return false
        }
        return isUprHostname(entry.first)
    }

    /** Registra los primeros 1024 bytes de una dirección para diagnosticar fallos UPR. */
    private inner class FirstBytesLogger(
        private val label: String,
        private val delegate: InputStream,
    ) : InputStream() {
        private val buffer = ByteArray(1024)
        private var size = 0
        private var emitted = false

        override fun read(): Int {
            val b = delegate.read()
            if (b >= 0) capture(byteArrayOf(b.toByte()), 0, 1)
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = delegate.read(b, off, len)
            if (n > 0) capture(b, off, n)
            return n
        }

        override fun close() {
            emit()
            delegate.close()
        }

        private fun capture(src: ByteArray, off: Int, len: Int) {
            if (emitted) return
            val n = minOf(len, buffer.size - size)
            if (n > 0) {
                System.arraycopy(src, off, buffer, size, n)
                size += n
            }
            emit()
        }

        private fun emit() {
            if (emitted || size == 0) return
            emitted = true
            val raw = String(buffer, 0, size, StandardCharsets.ISO_8859_1)
            val redacted = Regex(
                "(?i)(set-cookie|authorization|proxy-authorization|cookie)\\s*:[^\\r\\n]*"
            ).replace(raw) { "${it.groupValues[1]}: <redacted>" }
            val text = redacted.replace("\r", "\\r").replace("\n", "\\n")
            L.i(TAG, "$label: $text")
        }
    }

    @Throws(IOException::class)
    fun start() {
        if (running.get()) return
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress("127.0.0.1", LISTEN_PORT))
        serverSocket = ss
        running.set(true)

        ProxyStatus.reset()
        ProxyStatus.serverHost = httpProxyHost ?: ""
        ProxyStatus.serverPort = httpProxyPort
        ProxyStatus.startedAt = System.currentTimeMillis()

        acceptThread = Thread({ acceptLoop() }, "socks5-accept").also { it.start() }
        L.i(TAG, "Puente SOCKS5→HTTP en 127.0.0.1:$LISTEN_PORT → $httpProxyHost:$httpProxyPort")
    }

    fun stop() {
        running.set(false)

        // 1. Cerrar server socket → desbloquea accept()
        try {
            val ss = serverSocket
            if (ss != null && !ss.isClosed) {
                ss.close()
            }
        } catch (e: IOException) {
            L.w(TAG, "Error cerrando serverSocket", e)
        }

        // 2. Cerrar TODOS los sockets abiertos
        synchronized(openSockets) {
            for (s in openSockets) {
                try { s.close() } catch (_: IOException) {}
            }
            openSockets.clear()
        }

        // 3. Interrumpir hilos
        workers.shutdownNow()
        acceptThread?.interrupt()

        ProxyStatus.activeConnections.set(0)
        L.i(TAG, "Puente SOCKS5→HTTP detenido")
    }

    private fun acceptLoop() {
        while (running.get()) {
            try {
                val client = serverSocket!!.accept()
                openSockets.add(client)
                workers.submit { handleClient(client) }
            } catch (e: IOException) {
                if (running.get()) {
                    L.w(TAG, "Error aceptando conexión", e)
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        var counted = false
        try {
            client.tcpNoDelay = true
            client.keepAlive = true
            client.sendBufferSize = 131072
            client.receiveBufferSize = 131072
            // Evita que un cliente a medio abrir bloquee un worker para siempre.
            client.soTimeout = 15000
            val input = client.getInputStream()
            val out = client.getOutputStream()

            // ---- Handshake SOCKS5 ----
            val hello = ByteArray(2)
            if (!readFully(input, hello)) return
            if ((hello[0].toInt() and 0xFF) != 0x05) return
            val nMethods = hello[1].toInt() and 0xFF
            val methods = ByteArray(nMethods)
            if (!readFully(input, methods)) return

            out.write(byteArrayOf(0x05, 0x00))
            out.flush()

            // ---- Petición ----
            val req = ByteArray(4)
            if (!readFully(input, req)) return
            if ((req[0].toInt() and 0xFF) != 0x05) return
            val cmd = req[1].toInt() and 0xFF
            val atyp = req[3].toInt() and 0xFF

            if (cmd != 0x01) {
                sendSocksReply(out, 0x07)
                return
            }

            var host = when (atyp) {
                0x01 -> {
                    val a = ByteArray(4)
                    if (!readFully(input, a)) return
                    "${a[0].toInt() and 0xFF}.${a[1].toInt() and 0xFF}.${a[2].toInt() and 0xFF}.${a[3].toInt() and 0xFF}"
                }
                0x03 -> {
                    val lenBuf = ByteArray(1)
                    if (!readFully(input, lenBuf)) return
                    val len = lenBuf[0].toInt() and 0xFF
                    val d = ByteArray(len)
                    if (!readFully(input, d)) return
                    String(d, StandardCharsets.UTF_8)
                }
                0x04 -> {
                    val a = ByteArray(16)
                    if (!readFully(input, a)) return
                    buildString {
                        for (i in 0 until 16 step 2) {
                            if (i > 0) append(':')
                            append(Integer.toHexString(((a[i].toInt() and 0xFF) shl 8) or (a[i + 1].toInt() and 0xFF)))
                        }
                    }
                }
                else -> {
                    sendSocksReply(out, 0x08)
                    return
                }
            }

            val portBuf = ByteArray(2)
            if (!readFully(input, portBuf)) return
            val destPort = ((portBuf[0].toInt() and 0xFF) shl 8) or (portBuf[1].toInt() and 0xFF)

            // Intranet UPR: el proxy corporativo no alcanza estas direcciones.
            if (isDirectUprTarget(host)) {
                val target = Socket()
                openSockets.add(target)
                try {
                    target.sendBufferSize = 131072
                    target.receiveBufferSize = 131072
                    target.tcpNoDelay = true
                    target.keepAlive = true
                    val addr = InetSocketAddress(host, destPort)
                    val resolvedIp = addr.address?.hostAddress
                    val allIps = runCatching {
                        InetAddress.getAllByName(host).joinToString(",") { it.hostAddress ?: "?" }
                    }.getOrNull()
                    L.i(
                        TAG,
                        "Salida directa UPR → $host:$destPort → " +
                            (allIps ?: resolvedIp ?: "sin resolver")
                    )
                    if (addr.isUnresolved) {
                        L.w(TAG, "DNS no resuelve $host; salida directa cancelada")
                        sendSocksReply(out, 0x05)
                        return
                    }
                    target.connect(addr, CONNECT_TIMEOUT_MS)
                    if (resolvedIp != null && parseIpv4(host.lowercase(Locale.US)) == null) {
                        uprIpCache[resolvedIp] = host to (System.currentTimeMillis() + 10 * 60 * 1000L)
                    }
                    sendSocksReply(out, 0x00)
                    counted = true
                    val targetIn = if (destPort == 80) {
                        FirstBytesLogger("Respuesta directa UPR de $host", target.getInputStream())
                    } else {
                        target.getInputStream()
                    }
                    val clientIn = if (destPort == 80) {
                        FirstBytesLogger("Petición directa UPR de $host", input)
                    } else {
                        input
                    }
                    relay(
                        client,
                        clientIn,
                        out,
                        target,
                        targetIn,
                        target.getOutputStream(),
                    )
                } catch (e: IOException) {
                    L.w(TAG, "Error conectando directo a $host:$destPort: ${e.message}")
                    try { sendSocksReply(out, 0x05) } catch (_: IOException) {}
                    return
                } finally {
                    openSockets.remove(target)
                    try { target.close() } catch (_: IOException) {}
                }
                return
            }

            // Reverse DNS se hace solo en retry 403 (ver abajo)

            // L.d(TAG, "CONNECT → " + host + ":" + destPort);

            // ---- Conectar al proxy HTTP (con reintentos ante 503) ----
            // El proxy de la UPR (squid) a veces devuelve 503 Service Unavailable
            // de forma transitoria bajo carga. Reintentar la conexión resuelve
            // la mayoría de los fallos sin afectar al usuario.
            var attempt = 0
            var conectado = false
            while (attempt <= MAX_RETRIES_503 && !conectado) {
                val proxy = Socket()
                openSockets.add(proxy)
                try {
                    proxy.sendBufferSize = 131072
                    proxy.receiveBufferSize = 131072
                    var proxyAddr = InetSocketAddress(httpProxyHost, httpProxyPort)
                    if (proxyAddr.isUnresolved && fallbackHost != null) {
                        L.w(TAG, "DNS no resuelve $httpProxyHost; usando $fallbackHost")
                        proxyAddr = InetSocketAddress(fallbackHost, httpProxyPort)
                    }
                    proxy.connect(proxyAddr, CONNECT_TIMEOUT_MS)
                    proxy.soTimeout = CONNECT_TIMEOUT_MS
                    proxy.tcpNoDelay = true
                    proxy.keepAlive = true

                    val pOut = proxy.getOutputStream()
                    val pIn = proxy.getInputStream()

                    var formattedHost = host
                    if (formattedHost.contains(":") && !formattedHost.startsWith("[")) {
                        formattedHost = "[$formattedHost]"
                    }

                    val sb = StringBuilder()
                    sb.append("CONNECT ").append(formattedHost).append(":").append(destPort).append(" HTTP/1.1\r\n")
                    sb.append("Host: ").append(formattedHost).append(":").append(destPort).append("\r\n")
                    sb.append("Proxy-Connection: keep-alive\r\n")
                    sb.append("Connection: keep-alive\r\n")
                    sb.append("User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36\r\n")
                    sb.append("Accept: text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8\r\n")
                    sb.append("Accept-Language: es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7\r\n")
                    if (authHeader != null) {
                        sb.append("Proxy-Authorization: ").append(authHeader).append("\r\n")
                    }
                    sb.append("\r\n")
                    val reqBytes = sb.toString().toByteArray(StandardCharsets.UTF_8)
                    pOut.write(reqBytes)
                    pOut.flush()
                    ProxyStatus.bytesSent.addAndGet(reqBytes.size.toLong())

                    val statusLine = readLine(pIn)
                    if (statusLine == null || !statusLine.contains(" 200 ")) {
                        // Consumir cabeceras para no dejar el socket colgado
                        while (true) {
                            val hdr = readLine(pIn) ?: break
                            if (hdr.isEmpty()) break
                        }

                        if (statusLine != null && statusLine.contains(" 503 ")
                            && attempt < MAX_RETRIES_503
                        ) {
                            L.w(
                                TAG,
                                "Proxy 503 para $host:$destPort (intento ${attempt + 1}/$MAX_RETRIES_503) → reintentando"
                            )
                            openSockets.remove(proxy)
                            try { proxy.close() } catch (_: IOException) {}
                            attempt++
                            try {
                                Thread.sleep(RETRY_BACKOFF_MS * attempt)
                            } catch (_: InterruptedException) {
                                Thread.currentThread().interrupt()
                            }
                            continue
                        }
                        // 403 puede significar que el proxy solo acepta hostnames.
                        // Intentar reverse DNS UNA SOLA VEZ si el destino era IP.
                        if (statusLine != null && statusLine.contains(" 403 ")
                            && isIpLiteral(host)
                        ) {
                            val hostname = resolveHostname(host)
                            if (hostname != host) {
                                L.i(TAG, "403 en IP, reintentando como $hostname")
                                host = hostname
                                openSockets.remove(proxy)
                                try { proxy.close() } catch (_: IOException) {}
                                attempt++  // cuenta como reintento
                                if (attempt <= MAX_RETRIES_503 + 1) {
                                    continue  // vuelve al while
                                }
                            }
                        }
                        L.w(TAG, "Proxy rechazó CONNECT: $statusLine")
                        sendSocksReply(out, 0x05)
                        return
                    }
                    while (true) {
                        val line = readLine(pIn) ?: break
                        if (line.isEmpty()) break
                    }

                    // L.i(TAG, "✅ Proxy aceptó CONNECT → " + host + ":" + destPort);
                    sendSocksReply(out, 0x00)
                    counted = true
                    relay(client, input, out, proxy, pIn, pOut)
                    conectado = true

                } catch (e: IOException) {
                    L.w(TAG, "Error conectando al proxy: ${e.message}")
                    try { sendSocksReply(out, 0x05) } catch (_: IOException) {}
                    openSockets.remove(proxy)
                    try { proxy.close() } catch (_: IOException) {}
                    return
                } finally {
                    // Cerrar SIEMPRE el socket del proxy. Antes se quedaba
                    // abierto tras cada conexión completada y se acumulaban
                    // descriptores hasta agotar los recursos del proceso.
                    openSockets.remove(proxy)
                    try { proxy.close() } catch (_: IOException) {}
                }
            }

        } catch (e: IOException) {
            L.w(TAG, "Error atendiendo cliente", e)
        } finally {
            openSockets.remove(client)
            try { client.close() } catch (_: IOException) {}
            if (counted) {
                ProxyStatus.activeConnections.decrementAndGet()
            }
        }
    }

    /** Tubería común para salida por proxy y salida directa UPR. */
    private fun relay(
        client: Socket,
        input: InputStream,
        out: OutputStream,
        target: Socket,
        targetIn: InputStream,
        targetOut: OutputStream,
    ) {
        ProxyStatus.activeConnections.incrementAndGet()
        ProxyStatus.totalConnections.incrementAndGet()

        // A partir de aquí la conexión puede estar idle mucho
        // tiempo (WebSockets, descargas): quitamos el timeout de
        // lectura para no cortar conexiones legítimas.
        runCatching { client.soTimeout = 0 }
        runCatching { target.soTimeout = 0 }

        // Tubería bidireccional EN PARALELO.
        // Los dos pipes DEBEN correr en hilos separados.
        val fClient = client
        val fTarget = target

        val upPipe = Thread({
            try {
                pipe(input, targetOut, false)
            } finally {
                try { fTarget.shutdownOutput() } catch (_: Exception) {}
            }
        }, "socks-up")

        val downPipe = Thread({
            try {
                pipe(targetIn, out, true)
            } finally {
                try { fClient.shutdownOutput() } catch (_: Exception) {}
            }
        }, "socks-down")

        upPipe.start()
        downPipe.start()
        try {
            upPipe.join()
            downPipe.join()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    @Throws(IOException::class)
    private fun sendSocksReply(out: OutputStream, rep: Int) {
        out.write(
            byteArrayOf(
                0x05, rep.toByte(), 0x00, 0x01,
                0x00, 0x00, 0x00, 0x00,
                0x00, 0x00
            )
        )
        out.flush()
    }

    @Throws(IOException::class)
    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) return false
            off += n
        }
        return true
    }

    @Throws(IOException::class)
    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        var c: Int
        while (input.read().also { c = it } != -1) {
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
            if (sb.length > 8192) break
        }
        if (c == -1 && sb.isEmpty()) return null
        return sb.toString()
    }

    /** Copia bytes hasta EOF. No cierra sockets: eso lo hace handleClient. */
    private fun pipe(src: InputStream, dst: OutputStream, isDownstream: Boolean) {
        // Buffer más grande y flush coalescido: no hacemos flush en cada write.
        // Se hace flush cada 20ms o cuando el buffer alcanza 16KB, lo primero.
        val buf = ByteArray(32768)
        try {
            var lastFlush = System.currentTimeMillis()
            var pending = 0
            while (true) {
                val n = src.read(buf)
                if (n == -1) break
                dst.write(buf, 0, n)
                pending += n
                val now = System.currentTimeMillis()
                if (now - lastFlush >= 20 || pending >= 16384) {
                    dst.flush()
                    lastFlush = now
                    pending = 0
                }
                if (isDownstream) {
                    ProxyStatus.bytesReceived.addAndGet(n.toLong())
                } else {
                    ProxyStatus.bytesSent.addAndGet(n.toLong())
                }
            }
            dst.flush()
        } catch (_: IOException) {
            // normal al cerrar la conexión
        }
    }
}
