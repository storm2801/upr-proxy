package com.upr.proxy

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class DevMenuActivity : AppCompatActivity() {

    private lateinit var txtDevVpnState: TextView
    private lateinit var txtDevConns: TextView
    private lateinit var txtDevBytes: TextView
    private lateinit var txtDevVersion: TextView
    private lateinit var txtDevDevice: TextView

    private var pendingUpdateForVpn: UpdateInfo? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            L.i("DevMenu", "Permiso VPN concedido, arrancando…")
            arrancarVpnAhora()
        } else {
            L.w("DevMenu", "Permiso VPN denegado")
            quickToast("Permiso VPN denegado")
        }
    }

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
    private val refresher = object : Runnable {
        override fun run() {
            refreshStatus()
            ui.postDelayed(this, REFRESH_MS)
        }
    }

    // ---------- Estado del flujo de actualización ----------
    private var pendingUpdate: UpdateInfo? = null
    private var waitingInstallPermission = false
    private var hasResumedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FLAG_SECURE eliminado: se permiten capturas de pantalla
        setContentView(R.layout.activity_dev_menu)

        txtDevVpnState = findViewById(R.id.txtDevVpnState)
        txtDevConns = findViewById(R.id.txtDevConns)
        txtDevBytes = findViewById(R.id.txtDevBytes)
        txtDevVersion = findViewById(R.id.txtDevVersion)
        txtDevDevice = findViewById(R.id.txtDevDevice)

        findViewById<android.view.View>(R.id.btnBackDev).setOnClickListener { finish() }

        // SERVIDOR PROXY (configurable solo desde el modo desarrollador)
        val editDevServer = findViewById<EditText>(R.id.editDevServer)
        val editDevPort = findViewById<EditText>(R.id.editDevPort)
        val devPrefs = SecurePrefs.get(this)
        editDevServer.setText(devPrefs.getString("server", "proxy.upr.edu.cu"))
        editDevPort.setText(devPrefs.getString("port", "8080"))

        findViewById<android.view.View>(R.id.btnSaveProxy).setOnClickListener {
            val host = editDevServer.text.toString().trim()
            val portStr = editDevPort.text.toString().trim()
            val port = portStr.toIntOrNull()
            if (port == null) {
                Toast.makeText(this, "Puerto inválido", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (host.isEmpty() || port < 1 || port > 65535) {
                Toast.makeText(this, "Servidor o puerto inválido", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            devPrefs.edit()
                .putString("server", host)
                .putString("port", port.toString())
                .apply()
            quickToast("Servidor guardado")
            L.i("DevMenu", "Servidor actualizado: $host:$port")
        }

        // ACTUALIZACIÓN
        findViewById<android.view.View>(R.id.btnCheckUpdates).setOnClickListener {
            L.i("DevMenu", "→ Buscar actualizaciones")
            Toast.makeText(this, "Buscando actualizaciones…", Toast.LENGTH_SHORT).show()
            buscarActualizacion(true)
        }

        // DIAGNÓSTICO
        findViewById<android.view.View>(R.id.btnGenerateReport).setOnClickListener {
            L.i("DevMenu", "→ Generar reporte de diagnóstico")
            quickToast("Generando reporte…")
            ui.postDelayed({ DiagnosticReport.generateAndShow(this@DevMenuActivity) }, 300)
        }

        findViewById<android.view.View>(R.id.btnViewLogs).setOnClickListener {
            L.i("DevMenu", "→ Abrir logs")
            runCatching {
                startActivity(Intent(this, LogsActivity::class.java))
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
            }.onFailure { e ->
                L.e("DevMenu", "Error abriendo logs", e)
                Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        findViewById<android.view.View>(R.id.btnTestConn).setOnClickListener {
            L.i("DevMenu", "→ Probar conexión")
            probarConexion()
        }

        // VPN
        findViewById<android.view.View>(R.id.btnForceReconnect).setOnClickListener {
            L.i("DevMenu", "→ Forzar reconexión")
            forzarReconexion()
        }

        // DATOS
        findViewById<android.view.View>(R.id.btnResetOnboarding).setOnClickListener {
            SecurePrefs.get(this).edit().putBoolean("onboarding_done", false).apply()
            L.i("DevMenu", "Onboarding reactivado")
            quickToast("Onboarding reactivado")
        }

        findViewById<android.view.View>(R.id.btnResetPrefs).setOnClickListener {
            L.i("DevMenu", "→ Borrar credenciales")
            confirmarResetPrefs()
        }

        // SALIR
        findViewById<android.view.View>(R.id.btnExitDev).setOnClickListener {
            L.i("DevMenu", "→ Salir modo dev")
            confirmarSalida()
        }
    }

    override fun onResume() {
        super.onResume()
        ui.post(refresher)

        // Si estábamos esperando a que el usuario concediera el permiso de
        // instalación (volviendo de Ajustes), comprobamos si ya lo concedió.
        if (hasResumedOnce && waitingInstallPermission && pendingUpdate != null) {
            val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()
            if (granted) {
                L.i("DevMenu", "Permiso de instalación concedido, retomando descarga")
                waitingInstallPermission = false
                val info = pendingUpdate
                pendingUpdate = null
                if (info != null) descargarEInstalar(info)
            } else {
                L.w("DevMenu", "Permiso de instalación aún no concedido")
                waitingInstallPermission = false
                pendingUpdate = null
                Toast.makeText(this, "Permiso no concedido. Pulsa otra vez para reintentar.", Toast.LENGTH_LONG).show()
            }
        }
        hasResumedOnce = true
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(refresher)
    }

    override fun onDestroy() {
        ui.removeCallbacks(dismissToast)
        currentToast?.cancel()
        super.onDestroy()
    }

    // ---------- Estado en vivo ----------

    private fun refreshStatus() {
        val vpn = ProxyStatus.vpnRunning.get()
        txtDevVpnState.text = "VPN: ${if (vpn) "🟢 activa" else "🔴 inactiva"}"
        txtDevConns.text = "Conexiones: ${ProxyStatus.activeConnections.get()}"

        val total = ProxyStatus.bytesSent.get() + ProxyStatus.bytesReceived.get()
        txtDevBytes.text = "Datos: ${ProxyStatus.formatBytes(total)}  ↑${ProxyStatus.formatBytes(ProxyStatus.bytesSent.get())}  ↓${ProxyStatus.formatBytes(ProxyStatus.bytesReceived.get())}"

        txtDevVersion.text = runCatching {
            val pi = packageManager.getPackageInfo(packageName, 0)
            @Suppress("DEPRECATION")
            "Versión: ${pi.versionName} (${pi.versionCode})"
        }.getOrDefault("Versión: —")

        txtDevDevice.text = "Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} · API ${Build.VERSION.SDK_INT}"
    }

    // ---------- Actualización ----------

    private fun buscarActualizacion(mostrarSiAlDia: Boolean) {
        UpdateChecker.check(this, true) { hasUpdate, info, err ->
            when {
                err != null -> ErrorDialog.show(
                    this@DevMenuActivity,
                    "No se pudo comprobar",
                    err,
                    "Entendido",
                    null,
                    null,
                    null,
                )
                hasUpdate && info != null -> UpdateDialog.showAvailable(
                    this@DevMenuActivity,
                    info,
                    { lanzarActualizacion(info) },
                    { UpdateChecker.postpone(this@DevMenuActivity, info) },
                )
                mostrarSiAlDia -> Toast.makeText(this, "✅ Ya tienes la última versión", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Punto de entrada cuando el usuario acepta actualizar.
     * ORDEN CORRECTO:  permiso → descarga → instalación.
     */
    private fun lanzarActualizacion(info: UpdateInfo) {
        // 1. Comprobar permiso de instalación ANTES de descargar nada
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            L.i("DevMenu", "Falta permiso de instalación, abriendo Ajustes")
            pendingUpdate = info
            waitingInstallPermission = true
            UpdateDialog.showPermissionRequired(this)
            return
        }
        // 2. Permiso OK → descargar directamente
        descargarEInstalar(info)
    }

    private fun descargarEInstalar(info: UpdateInfo) {
        if (info.apkUrl.isNullOrEmpty()) {
            Toast.makeText(this, "URL de descarga no disponible", Toast.LENGTH_LONG).show()
            return
        }

        val prog: Dialog = UpdateDialog.showProgress(this, info.versionName)

        UpdateDownloader.download(this, info, object : UpdateDownloader.Callback {
            override fun onProgress(percent: Int, downloaded: Long, total: Long) {
                UpdateDialog.updateProgress(prog, percent, downloaded, total)
            }

            override fun onComplete(apkFile: java.io.File) {
                runCatching { prog.dismiss() }
                Toast.makeText(this@DevMenuActivity, "Descarga completa. Abriendo instalador…", Toast.LENGTH_SHORT).show()
                // Permiso ya garantizado → instalar directamente
                UpdateDialog.installApk(this@DevMenuActivity, apkFile)
            }

            override fun onError(message: String?) {
                runCatching { prog.dismiss() }
                ErrorDialog.show(
                    this@DevMenuActivity,
                    "Error al descargar",
                    "No se pudo descargar el APK:\n\n$message",
                    "Reintentar",
                    Runnable { descargarEInstalar(info) },
                    "Cancelar",
                    null,
                )
            }
        })
    }

    // ---------- Diagnóstico ----------

    private fun copiarLogs() {
        val txt = LogBuffer.fullText()
        if (txt.isEmpty()) {
            Toast.makeText(this, "No hay logs para copiar", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("UPR Proxy logs", txt))
        Toast.makeText(this, "Logs copiados (${txt.length} caracteres)", Toast.LENGTH_SHORT).show()

        ui.postDelayed({
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cm.clearPrimaryClip()
                else cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }, 60000)
    }

    private fun probarConexion() {
        val prefs = SecurePrefs.get(this)
        val host = prefs.getString("server", "proxy.upr.edu.cu") ?: "proxy.upr.edu.cu"
        val portStr = prefs.getString("port", "8080") ?: "8080"
        val user = prefs.getString("user", "") ?: ""
        val pass = prefs.getString("password", "") ?: ""

        val port = portStr.toIntOrNull()
        if (port == null) {
            Toast.makeText(this, "Puerto inválido guardado", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Probando…", Toast.LENGTH_SHORT).show()
        TestConnection.run(host, port, user, pass) { result ->
            ErrorDialog.show(this@DevMenuActivity, if (result.ok) "✅ Conexión OK" else "❌ Error de conexión", result.message, "Entendido", null, null, null)
        }
    }

    private fun mostrarSystemInfo() {
        val sb = StringBuilder()
        sb.append("Modelo: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append('\n')
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("Arquitectura: ").append(Build.SUPPORTED_ABIS.joinToString(", ")).append("\n\n")
        runCatching {
            val pi = packageManager.getPackageInfo(packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            sb.append("App: ").append(pi.packageName).append('\n')
            sb.append("Versión: ").append(pi.versionName).append(" (").append(code).append(")\n")
        }.onFailure { sb.append("App: —\n") }
        val p = SecurePrefs.get(this)
        sb.append("\nServidor: ").append(p.getString("server", "—")).append(':').append(p.getString("port", "—")).append('\n')
        sb.append("Usuario: ").append(p.getString("user", "—")).append("\n\n")
        sb.append("VPN: ").append(if (ProxyStatus.vpnRunning.get()) "activa" else "inactiva").append('\n')
        sb.append("Conexiones (sesión): ").append(ProxyStatus.totalConnections.get())

        AlertDialog.Builder(this)
            .setTitle("Información del sistema")
            .setMessage(sb.toString())
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun forzarReconexion() {
        AlertDialog.Builder(this)
            .setTitle("Forzar reconexión")
            .setMessage("¿Detener y volver a iniciar la VPN?")
            .setPositiveButton("Reconectar") { _, _ ->
                // 1. Detener servicio actual
                val stop = Intent(this, ProxyVpnService::class.java).apply { action = ProxyVpnService.ACTION_STOP }
                startService(stop)
                L.i("DevMenu", "Forzando reconexión VPN")
                quickToast("Reconectando…")

                // 2. Esperar 2s, luego pedir permiso VPN si hace falta
                ui.postDelayed({
                    val prepare = VpnService.prepare(this)
                    if (prepare != null) {
                        L.i("DevMenu", "Solicitando permiso VPN al sistema…")
                        vpnPermissionLauncher.launch(prepare)
                    } else {
                        // Ya tiene permiso
                        L.i("DevMenu", "Permiso VPN ya concedido, arrancando…")
                        arrancarVpnAhora()
                    }
                }, 2000)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun arrancarVpnAhora() {
        val p = SecurePrefs.get(this)
        val start = Intent(this, ProxyVpnService::class.java).apply {
            putExtra("server", p.getString("server", "proxy.upr.edu.cu"))
            putExtra("port", p.getString("port", "8080"))
            putExtra("user", p.getString("user", ""))
            putExtra("password", p.getString("password", ""))
        }
        ContextCompat.startForegroundService(this, start)
        quickToast("VPN arrancando…")
    }

    // ---------- Mantenimiento ----------

    private fun confirmarResetPrefs() {
        AlertDialog.Builder(this)
            .setTitle("Borrar credenciales")
            .setMessage("Se borrarán servidor, puerto, usuario y contraseña.")
            .setPositiveButton("Borrar") { _, _ ->
                SecurePrefs.get(this).edit().clear().apply()

                val stop = Intent(this, ProxyVpnService::class.java).apply { action = ProxyVpnService.ACTION_STOP }
                startService(stop)

                L.w("DevMenu", "Credenciales borradas")
                quickToast("Credenciales borradas")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun confirmarSalida() {
        AlertDialog.Builder(this)
            .setTitle("Salir del modo desarrollador")
            .setMessage("Se desactivará el menú dev.\n\nPara reactivarlo: toca 7 veces el texto de la versión.")
            .setPositiveButton("Salir") { _, _ ->
                SecurePrefs.get(this).edit().putBoolean("developer_mode", false).apply()
                L.i("DevMenu", "Modo desarrollador desactivado")
                quickToast("Modo dev desactivado")
                ui.postDelayed({
                    finish()
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }, 400)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    companion object {
        private const val REFRESH_MS = 1000L
    }
}
