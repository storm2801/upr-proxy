package com.upr.proxy

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.TransitionDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.VpnService
import android.net.LinkProperties
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var editUser: EditText
    private lateinit var editPassword: EditText
    private var serverHost: String = "proxy.upr.edu.cu"
    private var serverPort: String = "8080"
    private lateinit var btnToggle: MaterialButton
    private lateinit var btnTest: Button
    private var spinnerToggle: ProgressBar? = null
    private lateinit var txtStatusTitle: TextView
    private lateinit var txtStatusServer: TextView
    private lateinit var txtStatusConnections: TextView
    private lateinit var txtStatusBytes: TextView
    private lateinit var txtStatusSpeed: TextView
    private lateinit var txtStatusUptime: TextView
    private lateinit var txtVersion: TextView
    private lateinit var statusDot: View
    private var statusOrb: StatusOrbView? = null
    private var heroBackdrop: HeroBackdropView? = null
    private var busyBar: BusyBarView? = null
    private lateinit var statusPill: View
    private lateinit var heroSubtitle: TextView
    private var wasConnectedUi = false
    private var btnTintAnim: ValueAnimator? = null
    private var btnBgColor = 0
    private var btnFgColor = 0
    private var currentPillDrawable: Drawable? = null

    private lateinit var prefs: SharedPreferences
    private var isConnected = false

    /** Evita que varios toques seguidos lancen conexiones/desconexiones en paralelo. */
    private var transitionInProgress = false
    private var transitionTargetConnected = false
    /** True mientras se está autenticando el portal cautivo antes de la VPN. */
    private var intranetPhase = false
    private var transitionTimeout: Runnable? = null

    private var tapCount = 0
    private var firstTapTime = 0L

    // ---------- Estado del flujo de actualización ----------
    private var pendingUpdate: UpdateInfo? = null
    private var waitingInstallPermission = false
    private var hasResumedOnce = false
    /** True solo si el usuario eligió «Conectar de todos modos». */
    private var vpnStartForce = false

    // Toast rápido que se cancela solo para no encolarse
    private var currentToast: Toast? = null
    private val dismissToast = Runnable {
        currentToast?.cancel()
        currentToast = null
    }

    private fun quickToast(msg: String) {
        ui.removeCallbacks(dismissToast)
        currentToast?.cancel()
        val t = Toast.makeText(this, msg, Toast.LENGTH_SHORT)
        currentToast = t
        t.show()
        ui.postDelayed(dismissToast, 900)
    }

    private val ui = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshStatus()
            ui.postDelayed(this, UI_REFRESH_MS)
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            syncWithService()
        }
    }

    private var netCallback: ConnectivityManager.NetworkCallback? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            L.i("MainActivity", "Permiso notificaciones: $granted")
        }

    private val vpnLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                startVpnService(vpnStartForce)
            } else {
                vpnStartForce = false
                ProxyStatus.desiredConnected.set(false)
                cancelTransition()
                Toast.makeText(this, "Permiso VPN denegado", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // FLAG_SECURE eliminado: se permiten capturas de pantalla
        setContentView(R.layout.activity_main)

        editUser = findViewById(R.id.editUser)
        editPassword = findViewById(R.id.editPassword)
        btnToggle = findViewById(R.id.btnToggle)
        spinnerToggle = findViewById(R.id.spinnerToggle)
        btnTest = findViewById(R.id.btnTest)
        txtStatusTitle = findViewById(R.id.txtStatusTitle)
        txtStatusServer = findViewById(R.id.txtStatusServer)
        txtStatusConnections = findViewById(R.id.txtStatusConnections)
        txtStatusBytes = findViewById(R.id.txtStatusBytes)
        txtStatusSpeed = findViewById(R.id.txtStatusSpeed)
        txtStatusUptime = findViewById(R.id.txtStatusUptime)
        txtVersion = findViewById(R.id.txtVersion)
        statusDot = findViewById(R.id.statusDot)
        statusOrb = findViewById(R.id.statusOrb)
        heroBackdrop = findViewById(R.id.heroBackdrop)
        busyBar = findViewById(R.id.busyBar)
        statusPill = findViewById(R.id.statusPill)
        heroSubtitle = findViewById(R.id.heroSubtitle)
        btnBgColor = getColor(R.color.caribbean)
        btnFgColor = getColor(R.color.rich_black)
        currentPillDrawable = ContextCompat.getDrawable(this, R.drawable.bg_status_pill)

        configurarTema()

        prefs = SecurePrefs.get(this)
        SecurePrefs.migrateIfNeeded(this)

        // ¿Primera vez? Mostrar onboarding
        if (!prefs.getBoolean("onboarding_done", false)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
            return
        }

        mostrarVersion()
        configurarTapEnVersion()
        loadPrefs()

        btnToggle.setOnClickListener { toggleConnection() }
        btnTest.setOnClickListener { probarConexion() }

        // Abrir portal de autenticación UPR en el navegador externo
        findViewById<View>(R.id.btnOpenIntranet).setOnClickListener { abrirPortalUpr() }

        syncWithService()
        registrarMonitorRed()

        // Pedir permiso de notificaciones (Android 13+)
        pedirPermisoNotificaciones()

        // Chequeo de actualizaciones al abrir la app
        comprobarActualizacionAlAbrir()
    }

    // ---------- Permisos ----------

    private fun pedirPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    /**
     * Verifica si el WiFi actual tiene un proxy HTTP configurado.
     * Si lo tiene, activar la VPN crea un "doble proxy" que rompe todo.
     * @return true si hay proxy configurado en el WiFi.
     */
    private fun wifiTieneProxyConfigurado(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val active = cm.activeNetwork ?: return false
            val lp = cm.getLinkProperties(active) ?: return false
            lp.httpProxy != null
        } catch (e: Exception) {
            L.w("MainActivity", "Error comprobando proxy WiFi: ${e.message}")
            false
        }
    }

    // ---------- Chequeo de actualización al abrir la app ----------

    private fun comprobarActualizacionAlAbrir() {
        UpdateChecker.check(this, false) { hasUpdate, info, err ->
            // Si no hay error y hay nueva versión → diálogo bonito.
            // Si no hay update, hay error o está pospuesta → silencio total.
            if (err == null && hasUpdate && info != null) {
                UpdateDialog.showAvailable(
                    this@MainActivity,
                    info,
                    { lanzarActualizacion(info) },
                    { UpdateChecker.postpone(this@MainActivity, info) },
                )
            }
        }
    }

    /**
     * Flujo correcto: permiso → descarga → instalación.
     */
    private fun lanzarActualizacion(info: UpdateInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!packageManager.canRequestPackageInstalls()) {
                L.i("MainActivity", "Falta permiso de instalación, abriendo Ajustes")
                pendingUpdate = info
                waitingInstallPermission = true
                UpdateDialog.showPermissionRequired(this)
                return
            }
        }
        descargarEInstalar(info)
    }

    private fun descargarEInstalar(info: UpdateInfo) {
        if (info.apkUrl.isNullOrEmpty()) {
            Toast.makeText(this, "URL de descarga no disponible", Toast.LENGTH_LONG).show()
            return
        }

        val prog = UpdateDialog.showProgress(this, info.versionName)

        UpdateDownloader.download(this, info, object : UpdateDownloader.Callback {
            override fun onProgress(percent: Int, downloaded: Long, total: Long) {
                UpdateDialog.updateProgress(prog, percent, downloaded, total)
            }

            override fun onComplete(apkFile: java.io.File) {
                runCatching { prog.dismiss() }
                UpdateDialog.installApk(this@MainActivity, apkFile)
            }

            override fun onError(message: String?) {
                runCatching { prog.dismiss() }
                ErrorDialog.show(
                    this@MainActivity,
                    "Error al descargar",
                    message,
                    "Reintentar",
                    Runnable { descargarEInstalar(info) },
                    "Cancelar",
                    null,
                )
            }
        })
    }

    // ---------- Ciclo de vida ----------

    override fun onResume() {
        super.onResume()
        // Recargar servidor/puerto por si se cambiaron en el menú de desarrollador.
        cargarServidor()
        isConnected = ProxyStatus.vpnRunning.get()
        // Si el servicio quedó en medio de una conexión/desconexión, reflejarlo.
        val deseado = ProxyStatus.desiredConnected.get()
        if (deseado != isConnected) {
            transitionInProgress = true
            transitionTargetConnected = deseado
            scheduleTransitionTimeout()
        } else {
            transitionInProgress = false
            intranetPhase = false
            cancelTransitionTimeout()
        }
        actualizarBotonYEstado()
        val f = IntentFilter(ProxyVpnService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stateReceiver, f)
        }
        mostrarVersion()
        syncWithService()
        ui.removeCallbacks(refreshRunnable)
        ui.post(refreshRunnable)

        // Si venimos de conceder el permiso de instalación en Ajustes,
        // retomamos el flujo de actualización automáticamente.
        if (hasResumedOnce && waitingInstallPermission && pendingUpdate != null) {
            val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()
            if (granted) {
                L.i("MainActivity", "Permiso concedido, retomando descarga")
                waitingInstallPermission = false
                val info = pendingUpdate
                pendingUpdate = null
                if (info != null) descargarEInstalar(info)
            } else {
                L.w("MainActivity", "Permiso aún no concedido")
                waitingInstallPermission = false
                pendingUpdate = null
                Toast.makeText(this, "Permiso no concedido. Puedes intentarlo de nuevo más tarde.", Toast.LENGTH_LONG).show()
            }
        }
        hasResumedOnce = true
    }

    override fun onPause() {
        super.onPause()
        runCatching { unregisterReceiver(stateReceiver) }
        ui.removeCallbacks(refreshRunnable)
    }

    override fun onDestroy() {
        ui.removeCallbacks(refreshRunnable)
        cancelTransitionTimeout()
        netCallback?.let {
            runCatching {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(it)
            }
        }
        super.onDestroy()
    }

    // ---------- Conexión ----------

    private fun toggleConnection() {
        // Un segundo toque mientras hay una operación en curso se ignora.
        // Esto evita que se encolen varios START/STOP y que la UI y el
        // servicio terminen con estados distintos.
        if (transitionInProgress) {
            L.i("MainActivity", "Toque ignorado: operación en curso")
            return
        }
        if (isConnected || ProxyStatus.vpnRunning.get()) {
            desconectar()
            return
        }

        beginTransition(true)
        savePrefs()

        val host = serverHost
        val portStr = serverPort
        val user = editUser.text.toString().trim()
        val pass = editPassword.text.toString()

        if (host.isEmpty() || portStr.isEmpty()) {
            cancelTransition()
            Toast.makeText(this, "Servidor no configurado. Activa el modo desarrollador.", Toast.LENGTH_SHORT).show()
            return
        }
        val port = portStr.toIntOrNull()
        if (port == null) {
            cancelTransition()
            Toast.makeText(this, "Puerto inválido", Toast.LENGTH_SHORT).show()
            return
        }

        if (wifiTieneProxyConfigurado()) {
            Toast.makeText(this, "Aviso: el WiFi tiene un proxy manual. Ponlo en «Ninguno» para evitar conflictos.", Toast.LENGTH_LONG).show()
        }

        btnToggle.text = "Verificando proxy…"
        spinnerToggle?.visibility = View.VISIBLE
        btnToggle.animate().scaleX(0.97f).scaleY(0.97f).setDuration(120)
            .withEndAction { btnToggle.animate().scaleX(1f).scaleY(1f).setDuration(180).start() }
            .start()
        L.i("MainActivity", "Verificando proxy antes de conectar")

        TestConnection.run(host, port, user, pass) { result ->
            spinnerToggle?.visibility = View.GONE
            // Si la operación se canceló (permiso denegado, activity cerrada…)
            // no continuamos con un callback viejo.
            if (!transitionInProgress || !transitionTargetConnected) return@run

            if (result.ok) {
                solicitarPermisoVpnYConectar(false)
                return@run
            }

            // Si el proxy rechazó las credenciales (407), el portal no ayudará
            // y nunca se debe fingir una conexión correcta.
            if (result.status == TestConnection.Status.AUTH_FAILED) {
                mostrarDialogoCredencialesInvalidas()
                return@run
            }

            val msg = result.message
            if (PortalLogin.canAttemptAutoLogin(this@MainActivity)) {
                intranetPhase = true
                actualizarBotonYEstado()
                spinnerToggle?.visibility = View.VISIBLE
                L.i("MainActivity", "Proxy no responde; intentando login automático del portal")

                PortalLogin.loginAsync(this@MainActivity, host, port, user, pass) { portalResult ->
                    spinnerToggle?.visibility = View.GONE
                    if (!transitionInProgress || !transitionTargetConnected) return@loginAsync

                    if (portalResult.ok) {
                        quickToast(getString(R.string.intranet_login_ok))
                        L.i("MainActivity", "Login del portal OK; conectando VPN")
                        solicitarPermisoVpnYConectar(false)
                    } else if (portalResult.authRejected) {
                        mostrarDialogoCredencialesInvalidas()
                    } else {
                        mostrarDialogoFalloConexion(msg, portalResult.message)
                    }
                }
                return@run
            }

            mostrarDialogoFalloConexion(msg, null)
        }
    }

    private fun mostrarDialogoCredencialesInvalidas() {
        cancelTransition()
        L.w("MainActivity", "Credenciales rechazadas por el proxy (407)")
        AlertDialog.Builder(this@MainActivity)
            .setTitle(R.string.auth_failed_title)
            .setMessage(R.string.auth_failed_message)
            .setPositiveButton(R.string.error_close, null)
            .show()
    }

    private fun mostrarDialogoFalloConexion(proxyMsg: String?, portalMsg: String?) {
        cancelTransition()
        L.w("MainActivity", "Chequeo falló: $proxyMsg${portalMsg?.let { " — portal: $it" } ?: ""}")

        val texto = buildString {
            if (!proxyMsg.isNullOrEmpty()) append(proxyMsg)
            if (!portalMsg.isNullOrEmpty()) {
                if (isNotEmpty()) append("\n\n")
                append(portalMsg)
            }
            append("\n\n¿Quieres intentar conectar de todos modos?")
        }

        AlertDialog.Builder(this@MainActivity)
            .setTitle(R.string.connection_failed_title)
            .setMessage(texto)
            .setPositiveButton(R.string.connect_anyway) { _, _ ->
                if (transitionInProgress || ProxyStatus.vpnRunning.get()) return@setPositiveButton
                L.i("MainActivity", "Forzando conexión sin verificación previa")
                beginTransition(true)
                solicitarPermisoVpnYConectar(true)
            }
            .setNeutralButton(R.string.open_portal) { _, _ -> abrirPortalUpr() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun abrirPortalUpr() {
        runCatching {
            val url = "https://upr-wifi.upr.edu.cu:8003/index.php?zone=upr_wifi&redirurl=http%3A%2F%2Fintranet.upr.edu.cu%2F"
            val i = Intent(Intent.ACTION_VIEW).apply { data = Uri.parse(url) }
            startActivity(i)
        }.onFailure { e ->
            L.w("MainActivity", "No se pudo abrir el portal: ${e.message}")
            Toast.makeText(this, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show()
        }
    }

    private fun solicitarPermisoVpnYConectar(force: Boolean) {
        vpnStartForce = force
        val intent = VpnService.prepare(this@MainActivity)
        if (intent != null) {
            vpnLauncher.launch(intent)
        } else {
            vpnStartForce = false
            startVpnService(force)
        }
    }

    private fun beginTransition(targetConnected: Boolean) {
        transitionInProgress = true
        transitionTargetConnected = targetConnected
        intranetPhase = false
        ProxyStatus.desiredConnected.set(targetConnected)
        actualizarBotonYEstado()
    }

    /** La operación terminó (éxito o error): volver a habilitar el botón. */
    private fun cancelTransition() {
        transitionInProgress = false
        intranetPhase = false
        cancelTransitionTimeout()
        isConnected = ProxyStatus.vpnRunning.get()
        ProxyStatus.desiredConnected.set(isConnected)
        actualizarBotonYEstado()
    }

    /**
     * Termina la transición únicamente cuando el estado real del servicio
     * coincide con el estado que el usuario pidió. Nunca se fuerza el estado
     * desde la UI: la única fuente de verdad es ProxyVpnService.
     */
    private fun finishTransitionIfSettled() {
        if (!transitionInProgress) return
        val actual = ProxyStatus.vpnRunning.get()
        val deseado = ProxyStatus.desiredConnected.get()
        // Terminamos cuando se alcanzó el objetivo o cuando el servicio ya
        // declaró un estado final distinto (por ejemplo, fallo al conectar).
        if (actual == transitionTargetConnected || deseado == actual) {
            transitionInProgress = false
            intranetPhase = false
            cancelTransitionTimeout()
            isConnected = actual
            actualizarBotonYEstado()
        }
    }

    private fun scheduleTransitionTimeout() {
        cancelTransitionTimeout()
        val timeoutMs = if (transitionTargetConnected) TRANSITION_TIMEOUT_CONNECT_MS else TRANSITION_TIMEOUT_DISCONNECT_MS
        val r = Runnable {
            transitionTimeout = null
            if (!transitionInProgress) return@Runnable
            val actual = ProxyStatus.vpnRunning.get()
            if (actual == transitionTargetConnected) {
                finishTransitionIfSettled()
                return@Runnable
            }

            L.w("MainActivity", "Transición sin confirmar en ${timeoutMs / 1000} s (real=$actual, objetivo=$transitionTargetConnected)")

            if (!transitionTargetConnected && actual) {
                // El STOP no llegó a ejecutarse: intentamos cerrar el servicio
                // sin mentirle a la UI. Si sigue activo, el botón seguirá
                // mostrando «Desconectar» para poder reintentar.
                runCatching { stopService(Intent(this@MainActivity, ProxyVpnService::class.java)) }
                transitionInProgress = false
                intranetPhase = false
                ProxyStatus.desiredConnected.set(actual)
                isConnected = actual
                actualizarBotonYEstado()
                Toast.makeText(this@MainActivity, "No se pudo desconectar. Pulsa de nuevo para reintentar.", Toast.LENGTH_LONG).show()
            } else {
                ProxyStatus.desiredConnected.set(actual)
                transitionInProgress = false
                intranetPhase = false
                isConnected = actual
                actualizarBotonYEstado()
                Toast.makeText(this@MainActivity, "La VPN no respondió. Revisa los logs o reintenta.", Toast.LENGTH_LONG).show()
            }
        }
        transitionTimeout = r
        ui.postDelayed(r, timeoutMs)
    }

    private fun cancelTransitionTimeout() {
        transitionTimeout?.let { ui.removeCallbacks(it) }
        transitionTimeout = null
    }

    private fun startVpnService(force: Boolean) {
        ProxyStatus.desiredConnected.set(true)
        beginTransition(true)
        try {
            val intent = Intent(this, ProxyVpnService::class.java).apply {
                putExtra("server", serverHost)
                putExtra("port", serverPort)
                putExtra("user", editUser.text.toString().trim())
                putExtra("password", editPassword.text.toString())
                putExtra("force", force)
            }
            ContextCompat.startForegroundService(this, intent)
            scheduleTransitionTimeout()
            L.i("MainActivity", "VPN solicitada")
        } catch (e: Exception) {
            L.e("MainActivity", "No se pudo iniciar la VPN", e)
            ProxyStatus.desiredConnected.set(false)
            cancelTransition()
            Toast.makeText(this, "No se pudo iniciar la VPN: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun desconectar() {
        L.i("MainActivity", "Solicitando desconexión")
        ProxyStatus.desiredConnected.set(false)
        beginTransition(false)
        try {
            val i = Intent(this, ProxyVpnService::class.java).apply { action = ProxyVpnService.ACTION_STOP }
            startService(i)
            scheduleTransitionTimeout()
        } catch (e: Exception) {
            L.e("MainActivity", "No se pudo solicitar la desconexión", e)
            ProxyStatus.desiredConnected.set(ProxyStatus.vpnRunning.get())
            cancelTransition()
            Toast.makeText(this, "No se pudo desconectar: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Estado en vivo ----------

    private fun syncWithService() {
        val error = ProxyStatus.consumeError()
        if (!error.isNullOrEmpty()) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        }
        val activo = ProxyStatus.vpnRunning.get()
        if (activo != isConnected) {
            isConnected = activo
            actualizarBotonYEstado()
        }
        finishTransitionIfSettled()
    }

    private fun actualizarBotonYEstado() {
        if (!transitionInProgress) {
            btnToggle.animate().scaleX(1.05f).scaleY(1.05f).setDuration(140)
                .withEndAction { btnToggle.animate().scaleX(1f).scaleY(1f).setDuration(140).start() }
                .start()
        }

        if (transitionInProgress) {
            val label = if (intranetPhase) R.string.status_intranet
            else if (transitionTargetConnected) R.string.status_connecting else R.string.status_disconnecting
            btnToggle.isEnabled = false
            btnToggle.setText(label)
            styleToggleButton(
                bgColorRes = R.color.pine,
                finalBgList = ColorStateList.valueOf(getColor(R.color.pine)),
                fgColorRes = R.color.ink_text,
            )
            txtStatusTitle.setText(label)
            txtStatusTitle.setTextColor(getColor(R.color.text))
            heroSubtitle.setTextColor(getColor(R.color.text_hint))
            setPillBackground(R.drawable.bg_status_pill)
            pulsePill()
            statusDot.background = dotDrawable(R.drawable.dot_orange)
            statusOrb?.setState(StatusOrbView.State.BUSY)
            val wasLit = wasConnectedUi
            heroBackdrop?.setLit(false)
            heroBackdrop?.setFailed(false)
            if (wasLit) heroBackdrop?.playDisconnectWave()
            busyBar?.visibility = View.VISIBLE
            wasConnectedUi = false
            return
        }

        btnToggle.isEnabled = true
        busyBar?.visibility = View.GONE
        if (isConnected) {
            btnToggle.setText(R.string.disconnect)
            styleToggleButton(
                bgColorRes = R.color.danger_bg,
                finalBgList = getColorStateList(R.color.btn_danger_bg),
                fgColorRes = R.color.danger_text,
            )
            txtStatusTitle.setText(R.string.status_connected)
            txtStatusTitle.setTextColor(getColor(R.color.hero_lit_text))
            heroSubtitle.setTextColor(getColor(R.color.hero_lit_text_soft))
            setPillBackground(R.drawable.bg_status_pill_lit)
            pulsePill()
            statusDot.background = dotDrawable(R.drawable.dot_lit)
            statusOrb?.setState(StatusOrbView.State.CONNECTED)
            heroBackdrop?.setFailed(false)
            heroBackdrop?.setLit(true)
            if (!wasConnectedUi) {
                heroBackdrop?.playConnectWave()
                wasConnectedUi = true
            }
            statusDot.animate().scaleX(1.4f).scaleY(1.4f).setDuration(400)
                .withEndAction { statusDot.animate().scaleX(1f).scaleY(1f).setDuration(400).start() }
                .start()
        } else {
            btnToggle.setText(R.string.connect)
            styleToggleButton(
                bgColorRes = R.color.caribbean,
                finalBgList = ColorStateList.valueOf(getColor(R.color.caribbean)),
                fgColorRes = R.color.rich_black,
            )
            txtStatusTitle.setText(R.string.status_disconnected)
            txtStatusTitle.setTextColor(getColor(R.color.text))
            heroSubtitle.setTextColor(getColor(R.color.text_hint))
            setPillBackground(R.drawable.bg_status_pill)
            pulsePill()
            statusDot.background = dotDrawable(R.drawable.dot_red)
            statusOrb?.setState(StatusOrbView.State.IDLE)
            val wasLit = wasConnectedUi
            heroBackdrop?.setLit(false)
            heroBackdrop?.setFailed(false)
            if (wasLit) heroBackdrop?.playDisconnectWave()
            wasConnectedUi = false
            txtStatusServer.text = "—"
            txtStatusConnections.text = "0"
            txtStatusBytes.text = "0 B"
            txtStatusSpeed.text = "0 B/s"
            txtStatusUptime.text = "—"
        }
    }

    /** Funde el color del botón principal entre estados sin saltos bruscos. */
    private fun styleToggleButton(
        bgColorRes: Int,
        finalBgList: ColorStateList,
        fgColorRes: Int,
    ) {
        val targetBg = getColor(bgColorRes)
        val targetFg = getColor(fgColorRes)
        btnTintAnim?.let { anim ->
            btnTintAnim = null
            anim.cancel()
        }
        if (!ValueAnimator.areAnimatorsEnabled()) {
            btnToggle.backgroundTintList = finalBgList
            btnToggle.setTextColor(targetFg)
            btnToggle.iconTint = ColorStateList.valueOf(targetFg)
            spinnerToggle?.indeterminateTintList = ColorStateList.valueOf(targetFg)
            btnBgColor = targetBg
            btnFgColor = targetFg
            return
        }
        val fromBg = btnBgColor
        val fromFg = btnFgColor
        if (fromBg == targetBg && fromFg == targetFg) {
            btnToggle.backgroundTintList = finalBgList
            return
        }
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = DecelerateInterpolator(1.4f)
            addUpdateListener {
                val t = it.animatedValue as Float
                val bg = blendColor(fromBg, targetBg, t)
                val fg = blendColor(fromFg, targetFg, t)
                btnBgColor = bg
                btnFgColor = fg
                btnToggle.backgroundTintList = ColorStateList.valueOf(bg)
                btnToggle.setTextColor(fg)
                btnToggle.iconTint = ColorStateList.valueOf(fg)
                spinnerToggle?.indeterminateTintList = ColorStateList.valueOf(fg)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (btnTintAnim !== animation) return
                    btnTintAnim = null
                    btnToggle.backgroundTintList = finalBgList
                    btnToggle.setTextColor(targetFg)
                    btnToggle.iconTint = ColorStateList.valueOf(targetFg)
                    spinnerToggle?.indeterminateTintList = ColorStateList.valueOf(targetFg)
                    btnBgColor = targetBg
                    btnFgColor = targetFg
                }
            })
        }
        btnTintAnim = anim
        anim.start()
    }

    /** Funde el fondo de la píldora de estado entre el tema normal y el conectado. */
    private fun setPillBackground(res: Int) {
        val next = ContextCompat.getDrawable(this, res)?.mutate() ?: return
        val prev = currentPillDrawable
        currentPillDrawable = next
        if (prev == null || !ValueAnimator.areAnimatorsEnabled()) {
            statusPill.background = next
            return
        }
        val transition = TransitionDrawable(arrayOf(prev, next)).apply {
            isCrossFadeEnabled = true
        }
        statusPill.background = transition
        transition.startTransition(360)
        statusPill.postDelayed({
            if (currentPillDrawable === next) statusPill.background = next
        }, 380L)
    }

    /** Pequeño realce de la píldora al cambiar de estado. */
    private fun pulsePill() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        statusPill.animate().cancel()
        statusPill.scaleX = 0.94f
        statusPill.scaleY = 0.94f
        statusPill.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(280L)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
    }

    private fun blendColor(from: Int, to: Int, t: Float): Int {
        val tt = t.coerceIn(0f, 1f)
        val inv = 1f - tt
        val a = (((from ushr 24) and 0xFF) * inv + ((to ushr 24) and 0xFF) * tt).toInt().coerceIn(0, 255)
        val r = (((from ushr 16) and 0xFF) * inv + ((to ushr 16) and 0xFF) * tt).toInt().coerceIn(0, 255)
        val g = (((from ushr 8) and 0xFF) * inv + ((to ushr 8) and 0xFF) * tt).toInt().coerceIn(0, 255)
        val b = (((from and 0xFF) * inv) + ((to and 0xFF) * tt)).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    // ---------- Tema claro / oscuro ----------

    private fun configurarTema() {
        aplicarIconosTema(ThemeController.isLight(this), animate = false)
        val btn = findViewById<View>(R.id.btnTheme)
        btn.setOnClickListener { v ->
            val nextLight = !ThemeController.isLight(this)
            aplicarIconosTema(nextLight, animate = true)
            v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(120)
                .withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(180).start() }
                .start()
            // Dejamos terminar el giro del icono antes de recrear la actividad.
            v.postDelayed({ ThemeController.setLight(this, nextLight) }, 300L)
        }
    }

    private fun aplicarIconosTema(light: Boolean, animate: Boolean) {
        val btn = findViewById<View>(R.id.btnTheme)
        btn.contentDescription = getString(
            if (light) R.string.theme_toggle_dark else R.string.theme_toggle_light
        )
        val moon = findViewById<View>(R.id.iconMoon)
        val sun = findViewById<View>(R.id.iconSun)
        val moonAlpha = if (light) 0f else 1f
        val sunAlpha = if (light) 1f else 0f
        val moonRotation = if (light) -70f else 0f
        val sunRotation = if (light) 0f else 70f
        if (animate) {
            moon.animate().alpha(moonAlpha).rotation(moonRotation).setDuration(300).start()
            sun.animate().alpha(sunAlpha).rotation(sunRotation).setDuration(300).start()
        } else {
            moon.alpha = moonAlpha
            moon.rotation = moonRotation
            sun.alpha = sunAlpha
            sun.rotation = sunRotation
        }
    }

    private fun dotDrawable(res: Int): Drawable? = ContextCompat.getDrawable(this, res)

    private fun refreshStatus() {
        syncWithService()
        if (transitionInProgress) return
        val activo = ProxyStatus.vpnRunning.get()
        if (!activo) return

        txtStatusServer.text = "${ProxyStatus.serverHost}:${ProxyStatus.serverPort}"
        txtStatusConnections.text = ProxyStatus.activeConnections.get().toString()
        txtStatusBytes.text = ProxyStatus.formatBytes(ProxyStatus.bytesSent.get())
        ProxyStatus.updateSpeed()
        txtStatusSpeed.text = "↑ ${ProxyStatus.formatSpeedUp()}  ↓ ${ProxyStatus.formatSpeedDown()}"
        txtStatusUptime.text = ProxyStatus.formatUptime(ProxyStatus.startedAt)

        val conns = ProxyStatus.activeConnections.get()
        statusDot.background = dotDrawable(if (conns > 0) R.drawable.dot_green else R.drawable.dot_orange)
    }

    // ---------- Intranet UPR ----------

    private fun abrirLoginUPR() {
        L.i("MainActivity", "Abriendo login UPR embebido")
        startActivity(Intent(this, UprLoginActivity::class.java))
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    // ---------- Probar ----------

    private fun probarConexion() {
        savePrefs()
        val host = serverHost
        val portStr = serverPort
        val user = editUser.text.toString().trim()
        val pass = editPassword.text.toString()

        if (host.isEmpty() || portStr.isEmpty()) {
            Toast.makeText(this, "Servidor no configurado. Activa el modo desarrollador.", Toast.LENGTH_SHORT).show()
            return
        }
        val port = portStr.toIntOrNull()
        if (port == null) {
            Toast.makeText(this, "Puerto inválido", Toast.LENGTH_SHORT).show()
            return
        }

        btnTest.isEnabled = false
        btnTest.setText("Probando…")

        TestConnection.run(host, port, user, pass) { result ->
            btnTest.isEnabled = true
            btnTest.setText(R.string.test_connection)
            Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Auto-reconexión ----------

    private fun registrarMonitorRed() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                ui.post {
                    if (ProxyStatus.desiredConnected.get()
                        && !ProxyStatus.vpnRunning.get()
                        && !transitionInProgress
                    ) {
                        L.i("MainActivity", "Red disponible, reconectando VPN…")
                        startVpnService(false)
                    }
                }
            }
        }
        netCallback = cb
        runCatching { cm.registerNetworkCallback(req, cb) }
            .onFailure { e -> L.w("MainActivity", "NetCallback: ${e.message}") }
    }

    // ---------- Modo desarrollador ----------

    private fun mostrarVersion() {
        txtVersion.text = runCatching {
            val pi = packageManager.getPackageInfo(packageName, 0)
            var texto = "${getString(R.string.version_prefix)} ${pi.versionName}"
            if (prefs.getBoolean(KEY_DEV_MODE, false)) texto += "  •  modo dev"
            texto
        }.getOrDefault("${getString(R.string.version_prefix)} desconocida")
    }

    private fun configurarTapEnVersion() {
        txtVersion.setOnClickListener {
            val devMode = prefs.getBoolean(KEY_DEV_MODE, false)
            if (devMode) {
                startActivity(Intent(this@MainActivity, DevMenuActivity::class.java))
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                return@setOnClickListener
            }
            val now = System.currentTimeMillis()
            if (tapCount == 0 || (now - firstTapTime) > TAP_TIMEOUT_MS) {
                tapCount = 1
                firstTapTime = now
            } else {
                tapCount++
            }
            if (tapCount >= TAPS_TO_ENABLE) {
                prefs.edit().putBoolean(KEY_DEV_MODE, true).apply()
                quickToast("Modo desarrollador activado")
                runCatching {
                    val vb = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (vb?.hasVibrator() == true) {
                        if (Build.VERSION.SDK_INT >= 26) {
                            vb.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            vb.vibrate(80)
                        }
                    }
                }
                txtVersion.animate().scaleX(1.15f).scaleY(1.15f).setDuration(150)
                    .withEndAction { txtVersion.animate().scaleX(1f).scaleY(1f).setDuration(150).start() }
                    .start()
                mostrarVersion()
                tapCount = 0
            }
        }
    }

    // ---------- Prefs ----------

    private fun loadPrefs() {
        cargarServidor()
        editUser.setText(prefs.getString("user", ""))
        editPassword.setText(prefs.getString("password", ""))
    }

    /** El servidor y el puerto solo se configuran desde el menú de desarrollador. */
    private fun cargarServidor() {
        serverHost = prefs.getString("server", "proxy.upr.edu.cu") ?: "proxy.upr.edu.cu"
        serverPort = prefs.getString("port", "8080") ?: "8080"
    }

    private fun savePrefs() {
        prefs.edit()
            .putString("user", editUser.text.toString().trim())
            .putString("password", editPassword.text.toString())
            .apply()
    }

    companion object {
        private const val PREFS = "upr_proxy"
        private const val KEY_DEV_MODE = "developer_mode"
        private const val TAPS_TO_ENABLE = 7
        private const val TAP_TIMEOUT_MS = 5000L
        private const val UI_REFRESH_MS = 1000L
        /** Conectar incluye el login del portal cautivo, que puede tardar más. */
        private const val TRANSITION_TIMEOUT_CONNECT_MS = 40000L
        private const val TRANSITION_TIMEOUT_DISCONNECT_MS = 20000L
    }
}
