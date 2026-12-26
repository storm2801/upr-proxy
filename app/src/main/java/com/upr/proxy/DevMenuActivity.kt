package com.upr.proxy

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.InetAddress
import java.util.concurrent.Executors

/**
 * Menú de desarrollador: estado en vivo, configuración del servidor de prueba,
 * diagnóstico de red y mantenimiento local. Sin actualizador ni reconexión
 * forzada: las actualizaciones viven en «Acerca de».
 */
class DevMenuActivity : AppCompatActivity() {

    private lateinit var txtDevVpnState: TextView
    private lateinit var dotDevVpn: View
    private lateinit var txtDevServerActive: TextView
    private lateinit var txtDevConns: TextView
    private lateinit var txtDevBytes: TextView
    private lateinit var txtDevSpeed: TextView
    private lateinit var txtDevUptime: TextView
    private lateinit var txtDevEnvironment: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val resolver = Executors.newSingleThreadExecutor()
    private val refresher = object : Runnable {
        override fun run() {
            refreshStatus()
            ui.postDelayed(this, REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dev_menu)

        txtDevVpnState = findViewById(R.id.txtDevVpnState)
        dotDevVpn = findViewById(R.id.dotDevVpn)
        txtDevServerActive = findViewById(R.id.txtDevServerActive)
        txtDevConns = findViewById(R.id.txtDevConns)
        txtDevBytes = findViewById(R.id.txtDevBytes)
        txtDevSpeed = findViewById(R.id.txtDevSpeed)
        txtDevUptime = findViewById(R.id.txtDevUptime)
        txtDevEnvironment = findViewById(R.id.txtDevEnvironment)

        findViewById<View>(R.id.btnBackDev).setOnClickListener { finish() }

        // Servidor proxy de prueba
        val editDevServer = findViewById<EditText>(R.id.editDevServer)
        val editDevPort = findViewById<EditText>(R.id.editDevPort)
        val devPrefs = SecurePrefs.get(this)
        editDevServer.setText(devPrefs.getString("server", "proxy.upr.edu.cu"))
        editDevPort.setText(devPrefs.getString("port", "8080"))

        findViewById<View>(R.id.btnSaveProxy).setOnClickListener {
            val host = editDevServer.text.toString().trim()
            val port = editDevPort.text.toString().trim().toIntOrNull()
            if (host.isEmpty() || host.any { it.isWhitespace() }) {
                Toast.makeText(this, "Servidor inválido", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (port == null || port !in 1..65535) {
                Toast.makeText(this, "Puerto inválido", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            devPrefs.edit()
                .putString("server", host)
                .putString("port", port.toString())
                .apply()
            Toast.makeText(this, "Servidor guardado", Toast.LENGTH_SHORT).show()
            L.i(TAG, "Servidor actualizado: $host:$port")
            refreshStatus()
        }

        // Diagnóstico
        findViewById<View>(R.id.rowTestConn).setOnClickListener {
            L.i(TAG, "→ Probar conexión")
            probarConexion()
        }
        findViewById<View>(R.id.rowDirectRoute).setOnClickListener {
            L.i(TAG, "→ Resolver ruta directa UPR")
            probarRutaDirecta()
        }
        findViewById<View>(R.id.rowLogs).setOnClickListener {
            L.i(TAG, "→ Abrir logs")
            runCatching {
                startActivity(Intent(this, LogsActivity::class.java))
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
            }.onFailure { e ->
                L.e(TAG, "Error abriendo logs", e)
                Toast.makeText(this, "No se pudieron abrir los logs", Toast.LENGTH_LONG).show()
            }
        }
        findViewById<View>(R.id.rowReport).setOnClickListener {
            L.i(TAG, "→ Generar reporte de diagnóstico")
            Toast.makeText(this, "Generando reporte…", Toast.LENGTH_SHORT).show()
            ui.postDelayed({ DiagnosticReport.generateAndShow(this) }, 200)
        }

        // Datos y mantenimiento
        findViewById<View>(R.id.rowOnboarding).setOnClickListener {
            SecurePrefs.get(this).edit().putBoolean("onboarding_done", false).apply()
            L.i(TAG, "Onboarding reactivado")
            Toast.makeText(this, "Onboarding reactivado", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.rowClearCreds).setOnClickListener {
            L.i(TAG, "→ Borrar credenciales")
            confirmarResetCredenciales()
        }
        findViewById<View>(R.id.btnExitDev).setOnClickListener {
            L.i(TAG, "→ Salir del modo desarrollador")
            confirmarSalida()
        }
    }

    override fun onResume() {
        super.onResume()
        actualizarEntorno()
        ui.post(refresher)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(refresher)
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        resolver.shutdownNow()
        super.onDestroy()
    }

    // ---------- Estado en vivo ----------

    private fun refreshStatus() {
        val vpn = ProxyStatus.vpnRunning.get()
        txtDevVpnState.text = if (vpn) "VPN activa" else "VPN inactiva"
        txtDevVpnState.setTextColor(getColor(if (vpn) R.color.accent_text else R.color.text_hint))
        dotDevVpn.setBackgroundResource(if (vpn) R.drawable.dot_green else R.drawable.dot_red)

        txtDevServerActive.text = if (vpn && ProxyStatus.serverHost.isNotEmpty()) {
            "Servidor activo: ${ProxyStatus.serverHost}:${ProxyStatus.serverPort}"
        } else {
            "Servidor activo: —"
        }

        txtDevConns.text = ProxyStatus.activeConnections.get().toString()
        val totalBytes = ProxyStatus.bytesSent.get() + ProxyStatus.bytesReceived.get()
        txtDevBytes.text = ProxyStatus.formatBytes(totalBytes)
        txtDevSpeed.text = ProxyStatus.formatSpeed()
        txtDevUptime.text = if (vpn) ProxyStatus.formatUptime(ProxyStatus.startedAt) else "—"
    }

    private fun actualizarEntorno() {
        txtDevEnvironment.text = runCatching {
            val pi = packageManager.getPackageInfo(packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
                "UPR Proxy ${pi.versionName} ($code) · ${Build.MANUFACTURER} ${Build.MODEL}"
        }.getOrDefault("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }

    // ---------- Diagnóstico ----------

    private fun probarConexion() {
        val prefs = SecurePrefs.get(this)
        val host = prefs.getString("server", "proxy.upr.edu.cu") ?: "proxy.upr.edu.cu"
        val port = prefs.getString("port", "8080")?.toIntOrNull()
        val user = prefs.getString("user", "") ?: ""
        val pass = prefs.getString("password", "") ?: ""

        if (host.isBlank() || port == null) {
            Toast.makeText(this, "Servidor o puerto inválido", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Probando conexión…", Toast.LENGTH_SHORT).show()
        TestConnection.run(this@DevMenuActivity, host, port, user, pass) { result ->
            ErrorDialog.show(
                this,
                if (result.ok) "Conexión correcta" else "Error de conexión",
                result.message,
                "Entendido",
                null,
                null,
                null,
            )
        }
    }

    private fun probarRutaDirecta() {
        val red = describirRed()
        Toast.makeText(this, "Resolviendo ruta directa…", Toast.LENGTH_SHORT).show()
        resolver.submit {
            val lines = ArrayList<String>()
            for (host in HOSTS_RUTA) {
                val salida = runCatching {
                    val addresses = InetAddress.getAllByName(host)
                        .mapNotNull { it.hostAddress }
                    val ordered = DirectRoutePolicy.orderAddresses(addresses)
                    if (ordered.isEmpty()) "sin direcciones" else ordered.joinToString(", ")
                }.getOrElse { e ->
                    "no se pudo resolver (${e.javaClass.simpleName})"
                }
                val ruta = if (DirectRoutePolicy.isUprHostname(host)) {
                    "directa por WiFi (regla UPR)"
                } else {
                    "por proxy"
                }
                lines += "$host → $salida\n   Salida: $ruta"
            }
            val message = "Red activa: $red\n\n" +
                lines.joinToString("\n\n") +
                "\n\nRegla: *.upr.edu.cu y rangos IPv4 privados salen directos; el resto pasa por el proxy."

            ui.post {
                if (isFinishing || isDestroyed) return@post
                ErrorDialog.show(this, "Ruta directa UPR", message, "Cerrar", null, null, null)
            }
        }
    }

    private fun describirRed(): String {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return "desconocida"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val tipo = when {
            caps == null -> "sin red activa"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "datos móviles"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "otra"
        }
        val wifiDisponible = cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        return "$tipo · WiFi ${if (wifiDisponible) "disponible" else "no disponible"}"
    }

    // ---------- Mantenimiento ----------

    private fun confirmarResetCredenciales() {
        AlertDialog.Builder(this)
            .setTitle("Borrar credenciales")
            .setMessage("Se borrarán el servidor, el puerto, el usuario y la contraseña guardados. La VPN se detendrá.")
            .setPositiveButton("Borrar") { _, _ ->
                SecurePrefs.get(this).edit()
                    .remove("server")
                    .remove("port")
                    .remove("user")
                    .remove("password")
                    .apply()

                val stop = Intent(this, ProxyVpnService::class.java).apply {
                    action = ProxyVpnService.ACTION_STOP
                }
                startService(stop)

                L.w(TAG, "Credenciales borradas")
                Toast.makeText(this, "Credenciales borradas", Toast.LENGTH_SHORT).show()
                refreshStatus()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun confirmarSalida() {
        AlertDialog.Builder(this)
            .setTitle("Salir del modo desarrollador")
            .setMessage("El menú de desarrollador se ocultará.\n\nPara reactivarlo: en «Acerca de», toca 7 veces la versión.")
            .setPositiveButton("Salir") { _, _ ->
                SecurePrefs.get(this).edit().putBoolean("developer_mode", false).apply()
                L.i(TAG, "Modo desarrollador desactivado")
                Toast.makeText(this, "Modo desarrollador desactivado", Toast.LENGTH_SHORT).show()
                ui.postDelayed({
                    finish()
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }, 300)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    companion object {
        private const val TAG = "DevMenu"
        private const val REFRESH_MS = 1000L
        private val HOSTS_RUTA = listOf("proxy.upr.edu.cu", "intranet.upr.edu.cu")
    }
}
