package com.upr.proxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import java.io.IOException
import java.net.InetAddress

class ProxyVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var vpnThread: Thread? = null
    private var forwarder: ProxyForwarder? = null
    private var proxyServer: String = "proxy.upr.edu.cu"
    private var proxyPort: String = "8080"
    private var proxyUser: String = ""
    private var proxyPassword: String = ""
    @Volatile private var stopping = false
    @Volatile private var preparingConnection = false
    @Volatile private var phase: String = "Preparando conexión…"
    @Volatile private var connectionToken = 0L
    @Volatile private var lastStartId = -1
    @Volatile private var lastPortalRetry = 0L
    private val ui = Handler(Looper.getMainLooper())
    private val lifecycleLock = Any()
    private var notifUpdater: Runnable? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var cm: ConnectivityManager? = null
    @Volatile private var boundNetwork: Network? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId

        if (intent != null && ACTION_STOP == intent.action) {
            L.i(TAG, "STOP solicitado por el usuario")
            ProxyStatus.desiredConnected.set(false)
            detenerTodo()
            return START_NOT_STICKY
        }

        var forceStart = false
        if (intent != null) {
            val s = intent.getStringExtra("server")
            val p = intent.getStringExtra("port")
            val u = intent.getStringExtra("user")
            val pw = intent.getStringExtra("password")
            if (s != null) proxyServer = s
            if (p != null) proxyPort = p
            if (u != null) proxyUser = u
            if (pw != null) proxyPassword = pw
            forceStart = intent.getBooleanExtra("force", false)
        }

        // Si Android reanuda el servicio con un intent nulo (START_STICKY)
        // recuperamos las credenciales guardadas; si no, la VPN arrancaría
        // sin usuario y el proxy devolvería 407.
        if (proxyUser.isEmpty()) {
            try {
                val prefs = SecurePrefs.get(this)
                val savedUser = prefs.getString("user", "") ?: ""
                if (savedUser.isNotEmpty()) {
                    proxyServer = prefs.getString("server", proxyServer) ?: proxyServer
                    proxyPort = prefs.getString("port", proxyPort) ?: proxyPort
                    proxyUser = savedUser
                    proxyPassword = prefs.getString("password", "") ?: ""
                    L.i(TAG, "Credenciales recuperadas de preferencias")
                }
            } catch (e: Exception) {
                L.w(TAG, "No se pudieron recuperar las credenciales: ${e.message}")
            }
        }

        if (vpnInterface != null && !stopping) {
            L.i(TAG, "Servicio ya en ejecución, ignorando start repetido.")
            ProxyStatus.desiredConnected.set(true)
            broadcastState()
            return START_STICKY
        }

        if (preparingConnection && !stopping) {
            L.i(TAG, "El servicio ya está preparando la conexión; start ignorado.")
            ProxyStatus.desiredConnected.set(true)
            broadcastState()
            return START_STICKY
        }

        // Un start nuevo siempre reinicia el estado de parada. El apagado
        // anterior es síncrono, así que el motor y el puerto ya están libres.
        stopping = false
        preparingConnection = true
        val token = ++connectionToken
        val host = proxyServer
        val portStr = proxyPort
        val user = proxyUser
        val pass = proxyPassword
        val force = forceStart
        ProxyStatus.desiredConnected.set(true)

        createNotificationChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        iniciarActualizadorNotif(token)
        prepararConexion(token, host, portStr, user, pass, force)
        return START_STICKY // Intentar que el sistema lo reviva
    }

    /**
     * Valida las credenciales y, si el portal cautivo de la UPR sigue
     * pendiente, inicia sesión automáticamente. Solo después de verificar
     * que el proxy acepta las credenciales se crea el túnel.
     */
    private fun prepararConexion(
        token: Long,
        host: String,
        portStr: String,
        user: String,
        pass: String,
        force: Boolean,
    ) {
        Thread(object : Runnable {
            override fun run() {
                var verified = false
                var failure: String? = null
                try {
                    if (user.trim().isEmpty() || pass.isEmpty()) {
                        failure = ConnectionMessages.MISSING_CREDENTIALS
                    } else {
                        var port = 8080
                        try { port = portStr.toInt() } catch (ignored: Exception) {}
                        if (token != connectionToken || stopping) return

                        val network = NetworkProbe.allowedWifiNetwork(this@ProxyVpnService, host)
                        if (network == null) {
                            L.w(TAG, "Conexión cancelada: no hay WiFi permitida para $host")
                            failure = ConnectionMessages.noNetworkFor(host)
                        } else {
                            val check = TestConnection.check(
                                host, port, user, pass, 8000, network,
                            )
                            if (token != connectionToken || stopping) return

                            if (check.status == TestConnection.Status.AUTH_FAILED) {
                                failure = check.message
                            } else if (check.ok) {
                                verified = true
                            } else if (force) {
                                // El usuario eligió conectar de todos modos tras un
                                // fallo que no fue de credenciales.
                                verified = true
                            } else if (PortalLogin.canAttemptAutoLogin(this@ProxyVpnService)) {
                                phase = "Iniciando sesión en la intranet…"
                                updateNotificationNow()
                                L.i(TAG, "Portal pendiente; iniciando sesión automática")
                                val result = PortalLogin.ensureAccess(
                                    this@ProxyVpnService, host, port, user, pass, 8000,
                                )
                                if (token != connectionToken || stopping) return
                                L.i(TAG, "Login automático del portal: ok=${result.ok} rechazo=${result.authRejected}")
                                if (result.ok) {
                                    verified = true
                                } else if (result.authRejected) {
                                    failure = ConnectionMessages.PORTAL_REJECTED
                                } else {
                                    failure = result.message
                                }
                            } else {
                                failure = check.message
                            }
                        }
                    }
                } catch (t: Throwable) {
                    L.w(TAG, "No se pudo preparar la conexión: ${t.javaClass.simpleName}")
                    failure = ConnectionMessages.VERIFY_ERROR
                }

                if (token != connectionToken || stopping) return
                if (!verified) {
                    if (NetworkProbe.allowedWifiNetwork(this@ProxyVpnService, host) == null) {
                        failure = ConnectionMessages.noNetworkFor(host)
                    }
                    val message = failure ?: ConnectionMessages.VERIFY_ERROR
                    ui.post {
                        if (token == connectionToken && !stopping) fallarConexion(message)
                    }
                    return
                }

                phase = "Preparando conexión…"
                updateNotificationNow()
                startVpn(token, host, portStr, user, pass)
            }
        }, "portal-preflight").start()
    }

    private fun updateNotificationNow() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification())
        } catch (ignored: Exception) {}
    }

    private fun parsePort(): Int {
        return try { proxyPort.toInt() } catch (ignored: Exception) { 8080 }
    }

    /**
     * Si la WiFi se reconecta o la sesión diaria del portal caduca, intenta
     * renovarla en segundo plano sin tocar el túnel que ya está funcionando.
     */
    private fun reauthPortalIfNeeded(reason: String) {
        val now = System.currentTimeMillis()
        if (now - lastPortalRetry < 30000) return
        lastPortalRetry = now

        Thread(object : Runnable {
            override fun run() {
                try {
                    if (stopping || vpnInterface == null) return
                    if (NetworkProbe.uprWifiNetwork(this@ProxyVpnService) == null) return
                    if (!PortalLogin.needsLogin(this@ProxyVpnService)) return

                    L.i(TAG, "Sesión del portal pendiente; renovando ($reason)")
                    val result = PortalLogin.ensureAccess(
                        this@ProxyVpnService, proxyServer, parsePort(),
                        proxyUser, proxyPassword, 8000,
                    )
                    L.i(TAG, "Renovación del portal: ok=${result.ok}")
                } catch (t: Throwable) {
                    L.w(TAG, "No se pudo renovar el portal: ${t.javaClass.simpleName}")
                }
            }
        }, "portal-reauth").start()
    }

    private fun startVpn(token: Long, host: String, portStr: String, user: String, pass: String) {
        if (token != connectionToken || stopping) return
        phase = "Preparando conexión…"

        val selectedNetwork = NetworkProbe.allowedWifiNetwork(this, host)
        if (selectedNetwork == null) {
            L.w(TAG, "No se inicia la VPN: no hay WiFi permitida para $host")
            failAsync(token, ConnectionMessages.noNetworkFor(host))
            return
        }

        try {
            val builder = Builder().apply {
                setSession("UPR Proxy")
                addAddress("10.0.0.2", 32)
                addRoute("0.0.0.0", 0)
                setMtu(1280)  // fix: MTU explícito (antes Android usaba default)
            }

            // NOTA: se omite intencionalmente IPv6. El proxy corporativo (squid)
            // devolvía 503 Service Unavailable para CONNECT a direcciones IPv6,
            // lo que rompía el tráfico de apps como Facebook/WhatsApp que usan
            // AAAA. Al solo dar IPv4 en el túnel, el kernel fuerza IPv4 y las
            // apps caen al registro A (happy eyeballs).

            // Excluir del túnel las IPs del proxy y DNS locales:
            // Usamos rutas con prefijos específicos para garantizar que el
            // tráfico al proxy de la UPR NO pase por la interfaz VPN,
            // evitando el bucle de enrutamiento.
            // Exclusiones manejadas por addDisallowedApplication

            // Configurar DNS del sistema de la UPR dentro del túnel.
            // Con addRoute("0.0.0.0", 0) el móvil solo usa los DNS que declara
            // el Builder; sin ellos las consultas DNS se pierden y los dominios
            // no se resuelven → timeout al conectar.
            // Se usa el mapdns interno de hev (10.0.0.1) para las Fake-IP y,
            // además, los DNS reales de la UPR (no el mapdns ficticio 198.18.0.2,
            // que no resolvía nada y causaba fallos de conexión).
            try {
                builder.addDnsServer(InetAddress.getByName("10.0.0.1"))
                L.i(TAG, "DNS fake-IP interno (mapdns): 10.0.0.1")
            } catch (e: Exception) {
                L.w(TAG, "No se pudo añadir el DNS interno: ${e.message}")
            }
            for (dns in arrayOf("10.2.144.1", "10.2.1.8")) {  // DNS de la UPR (modo uni)
                try {
                    builder.addDnsServer(InetAddress.getByName(dns))
                    L.i(TAG, "DNS del túnel: $dns")
                } catch (e: Exception) {
                    L.w(TAG, "No se pudo añadir DNS $dns: ${e.message}")
                }
            }

            runCatching { builder.addDisallowedApplication(packageName) }

            val pfd = builder.establish()
            if (pfd == null) {
                L.e(TAG, "establish() devolvió null — la VPN no pudo crearse")
                failAsync(token, ConnectionMessages.VPN_START_ERROR)
                return
            }

            val f = synchronized(lifecycleLock) {
                if (token != connectionToken || stopping || vpnInterface != null) {
                    try { pfd.close() } catch (ignored: IOException) {}
                    return
                }
                vpnInterface = pfd

                if (wakeLock == null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "UPRProxy::VpnWakeLock")
                }
                if (wakeLock?.isHeld == false) wakeLock?.acquire()

                if (cm == null) {
                    cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager?
                }
                val manager = cm
                if (networkCallback == null && manager != null) {
                    val callback = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            if (network != selectedNetwork) return
                            ui.post {
                                evaluarEventoRed(UprNetworkPolicy.Event.AVAILABLE, network, false)
                            }
                        }

                        override fun onLost(network: Network) {
                            if (network != selectedNetwork) return
                            ui.post {
                                evaluarEventoRed(UprNetworkPolicy.Event.LOST, network, true)
                            }
                        }

                        override fun onCapabilitiesChanged(
                            network: Network,
                            networkCapabilities: NetworkCapabilities,
                        ) {
                            if (network != selectedNetwork) return
                            ui.post {
                                evaluarEventoRed(
                                    UprNetworkPolicy.Event.CAPABILITIES_CHANGED,
                                    network,
                                    false,
                                )
                            }
                        }
                    }
                    boundNetwork = selectedNetwork
                    val request = NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .build()
                    try {
                        manager.registerNetworkCallback(request, callback)
                        networkCallback = callback
                    } catch (e: Exception) {
                        L.e(TAG, "No se pudo vigilar la red WiFi: ${e.javaClass.simpleName}")
                        boundNetwork = null
                        failAsync(token, ConnectionMessages.VPN_START_ERROR)
                        return
                    }
                }

                L.i(TAG, "✅ VPN establecida")

                val created = ProxyForwarder(
                    applicationContext, vpnInterface!!, host, portStr, user, pass,
                    listener = ProxyForwarder.Listener { message ->
                        L.w(TAG, "El túnel se detuvo: $message")
                        failAsync(token, ConnectionMessages.VPN_STOPPED)
                    },
                    boundNetwork = selectedNetwork,
                )
                forwarder = created
                val t = Thread(created, "upr-proxy-forwarder")
                vpnThread = t
                t.start()
                created
            }

            // No marcar la VPN como activa hasta que el puente local esté
            // escuchando. Si el puerto 1080 sigue ocupado por una sesión
            // anterior, esto falla de forma visible en vez de fingir conexión.
            if (!f.awaitStart(TUNNEL_START_TIMEOUT_MS)) {
                if (token != connectionToken || stopping) return
                val err = f.startupError
                L.e(TAG, "No se pudo iniciar el túnel: ${err ?: "sin detalle"}")
                failAsync(token, ConnectionMessages.VPN_TUNNEL_ERROR)
                return
            }
            synchronized(lifecycleLock) {
                if (token != connectionToken || stopping) return
                ProxyStatus.serverHost = host
                runCatching { ProxyStatus.serverPort = portStr.toInt() }
                ProxyStatus.vpnRunning.set(true)
                ProxyStatus.desiredConnected.set(true)

                updateNotificationNow()
                broadcastState()
                L.i(TAG, "VPN activa → $host:$portStr")
            }
        } catch (t: Throwable) {
            L.e(TAG, "Error al iniciar VPN: ${t.javaClass.simpleName}")
            if (token == connectionToken && !stopping) {
                failAsync(token, ConnectionMessages.VPN_START_ERROR)
            }
        }
    }

    /**
     * Aplica la política pura ante eventos de la WiFi atada. Si la red deja
     * de ser la UPR (o cambia), detiene la VPN antes de que el tráfico pueda
     * salir por datos móviles. Si sigue la WiFi UPR sin validar, renueva el
     * portal sin tocar el túnel.
     */
    private fun evaluarEventoRed(
        event: UprNetworkPolicy.Event,
        network: Network,
        boundLost: Boolean,
    ) {
        if (stopping || vpnInterface == null) return
        val manager = cm ?: getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val snapshot = if (event == UprNetworkPolicy.Event.LOST) {
            null
        } else {
            NetworkProbe.snapshot(manager, network)
        }
        val sameNetwork = network == boundNetwork
        val action = UprNetworkPolicy.evaluateNetworkEvent(
            event = event,
            snapshot = snapshot,
            sameNetwork = sameNetwork,
            serverHost = proxyServer,
            active = true,
            boundLost = boundLost,
        )
        when (action) {
            UprNetworkPolicy.Action.Keep, UprNetworkPolicy.Action.Ignore -> Unit
            UprNetworkPolicy.Action.Reauth -> {
                L.i(TAG, "WiFi UPR sin validar; revisando portal")
                reauthPortalIfNeeded("red UPR sin validar")
            }
            is UprNetworkPolicy.Action.Stop -> {
                L.w(TAG, "VPN detenida por cambio de red (${action.reason})")
                ProxyStatus.setError(
                    ConnectionMessages.networkStopMessage(action.reason, proxyServer),
                )
                detenerTodo()
            }
        }
    }

    private fun failAsync(token: Long, message: String) {
        ui.post {
            if (token == connectionToken && !stopping) fallarConexion(message)
        }
    }

    private fun fallarConexion(message: String) {
        if (stopping) return
        L.w(TAG, "Conexión cancelada: $message")
        ProxyStatus.setError(message)
        detenerTodo()
    }

    private fun iniciarActualizadorNotif(token: Long) {
        val updater = object : Runnable {
            override fun run() {
                if (stopping || token != connectionToken) return
                ProxyStatus.updateSpeed()
                try {
                    val nm = getSystemService(NotificationManager::class.java)
                    if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification())
                } catch (ignored: Exception) {}
                ui.postDelayed(this, 5000)
            }
        }
        notifUpdater = updater
        ui.postDelayed(updater, 2000)
    }

    private fun detenerTodo() {
        val f = synchronized(lifecycleLock) {
            if (stopping) return
            stopping = true
            connectionToken++
            preparingConnection = false
            phase = "Preparando conexión…"

            notifUpdater?.let {
                ui.removeCallbacks(it)
                notifUpdater = null
            }

            L.i(TAG, "Iniciando detención ordenada…")
            ProxyStatus.vpnRunning.set(false)
            ProxyStatus.desiredConnected.set(false)
            broadcastState()

            val wl = wakeLock
            if (wl != null && wl.isHeld) {
                wl.release()
                wakeLock = null
            }
            val manager = cm
            val callback = networkCallback
            if (manager != null && callback != null) {
                try { manager.unregisterNetworkCallback(callback) } catch (ignored: Exception) {}
                networkCallback = null
            }
            boundNetwork = null

            vpnInterface?.let {
                try { it.close() } catch (ignored: IOException) {}
                vpnInterface = null
            }
            vpnThread?.let {
                it.interrupt()
                vpnThread = null
            }

            val previous = forwarder
            forwarder = null
            previous
        }

        // Esperar a que el motor nativo y el puente local terminen antes de
        // dejar arrancar otra conexión. Así el puerto 1080 queda libre y un
        // stop viejo no puede tumbar un túnel nuevo.
        if (f != null) {
            f.shutdown()
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (ignored: Exception) {}

        val id = lastStartId
        if (id >= 0) stopSelf(id) else stopSelf()
        L.i(TAG, "Servicio detenido")
    }

    private fun broadcastState() {
        val i = Intent(ACTION_STATE_CHANGED)
        i.setPackage(packageName)
        sendBroadcast(i)
    }

    private fun buildNotification(): Notification {
        val ni = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, ni,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val disc = Intent(this, ProxyVpnService::class.java)
        disc.action = ACTION_STOP
        val piDisc = PendingIntent.getService(
            this, 1, disc,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = if (ProxyStatus.vpnRunning.get()) "UPR Proxy activo" else "UPR Proxy"
        val sub: String
        if (ProxyStatus.vpnRunning.get()) {
            sub = "↑ ${ProxyStatus.formatSpeedUp()}  ↓ ${ProxyStatus.formatSpeedDown()}" +
                "  •  ${ProxyStatus.activeConnections.get()} conexiones"
        } else {
            sub = phase
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(sub)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF00792B.toInt())
            .setContentIntent(pi)
            .addAction(0, "Desconectar", piDisc)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID, "UPR Proxy", NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            val mgr = getSystemService(NotificationManager::class.java)
            if (mgr != null) mgr.createNotificationChannel(ch)
        }
    }

    override fun onRevoke() {
        L.w(TAG, "VPN revocada por el sistema")
        detenerTodo()
        super.onRevoke()
    }

    override fun onDestroy() {
        L.i(TAG, "onDestroy — asegurando detención")
        if (!stopping) {
            // Evita que el motor nativo quede vivo si el sistema destruye el
            // servicio sin pasar por ACTION_STOP.
            ProxyStatus.setError(null)
            detenerTodo()
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ProxyVpnService"
        private const val CHANNEL_ID = "upr_proxy_channel"
        private const val NOTIFICATION_ID = 1
        private const val TUNNEL_START_TIMEOUT_MS = 5000L

        const val ACTION_STATE_CHANGED = "com.upr.proxy.STATE_CHANGED"
        const val ACTION_STOP = "com.upr.proxy.STOP"

        /** IPs que NO deben pasar por el túnel VPN (evita loops con el proxy local). */
        private val EXCLUDED_ROUTES = arrayOf(
            "10.2.1.80",      // proxy de la UPR (fallback directo)
            "10.2.144.1",     // DNS del sistema de la UPR
            "10.2.1.8",       // DNS alternativo de la UPR
        )
    }
}
