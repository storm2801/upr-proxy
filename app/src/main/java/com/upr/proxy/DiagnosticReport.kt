package com.upr.proxy

import android.app.ActivityManager
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.ProxyInfo
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DiagnosticReport {

    private const val TAG = "DiagnosticReport"

    @JvmStatic
    fun generateAndShow(ctx: AppCompatActivity) {
        try {
            val report = buildReport(ctx)
            showDialog(ctx, report)
        } catch (e: Exception) {
            L.e(TAG, "Error generando reporte", e)
            Toast.makeText(ctx, "Error generando reporte: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showDialog(ctx: AppCompatActivity, report: String) {
        val d = Dialog(ctx)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val v = LayoutInflater.from(ctx).inflate(R.layout.dialog_report, null)
        d.setContentView(v)

        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val lp = WindowManager.LayoutParams().apply {
                copyFrom(w.attributes)
                width = (ctx.resources.displayMetrics.widthPixels * 0.95).toInt()
                height = WindowManager.LayoutParams.WRAP_CONTENT
            }
            w.attributes = lp
        }

        v.findViewById<TextView>(R.id.txtReportContent).text = report

        // Botón copiar arriba a la derecha
        v.findViewById<MaterialButton>(R.id.btnCopyReport).setOnClickListener {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("UPR Proxy — Reporte de diagnóstico", report))
                Toast.makeText(ctx, "✅ Reporte copiado al portapapeles", Toast.LENGTH_LONG).show()
                L.i(TAG, "Reporte copiado (${report.length} caracteres)")
            }
        }

        // Botón cerrar
        v.findViewById<MaterialButton>(R.id.btnCloseReport).setOnClickListener { d.dismiss() }
        d.setCancelable(true)
        d.show()

        L.i(TAG, "Reporte mostrado en diálogo (${report.length} caracteres)")
    }

    private fun buildReport(ctx: Context): String {
        val sb = StringBuilder()
        val line = "═══════════════════════════════════════════════════════\n"

        // Cabecera
        sb.append(line)
        sb.append("  UPR PROXY — REPORTE DE DIAGNÓSTICO\n")
        sb.append("  ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())).append('\n')
        sb.append(line).append('\n')

        // 1. Dispositivo
        sb.append("═══ 1. DISPOSITIVO ═══\n")
        sb.append("Fabricante:        ").append(Build.MANUFACTURER).append('\n')
        sb.append("Marca:             ").append(Build.BRAND).append('\n')
        sb.append("Modelo:            ").append(Build.MODEL).append('\n')
        sb.append("Producto:          ").append(Build.PRODUCT).append('\n')
        sb.append("Hardware:          ").append(Build.HARDWARE).append('\n')
        sb.append("Android:           ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        if (Build.VERSION.SDK_INT >= 23) {
            sb.append("Security patch:    ").append(Build.VERSION.SECURITY_PATCH).append('\n')
        }
        sb.append("Arquitecturas:     ").append(Build.SUPPORTED_ABIS.joinToString(", ")).append('\n')
        sb.append("Idioma:            ").append(Locale.getDefault().toString()).append('\n')
        sb.append("Zona horaria:      ").append(TimeZone.getDefault().id).append('\n')
        sb.append("Rooted:            ").append(if (isRooted()) "Sí" else "No").append('\n')
        sb.append("Emulador:          ").append(if (isEmulator()) "Sí" else "No").append("\n\n")

        // 2. Memoria
        sb.append("═══ 2. MEMORIA ═══\n")
        runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val mi = ActivityManager.MemoryInfo()
            if (am != null) {
                am.getMemoryInfo(mi)
                sb.append(String.format(Locale.US, "RAM total:         %.2f GB\n", mi.totalMem / (1024.0 * 1024 * 1024)))
                sb.append(String.format(Locale.US, "RAM disponible:    %.2f GB\n", mi.availMem / (1024.0 * 1024 * 1024)))
                sb.append("Low memory:        ").append(if (mi.lowMemory) "Sí" else "No").append('\n')
            }
        }
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val blockSize = stat.blockSizeLong
            val total = stat.blockCountLong * blockSize
            val avail = stat.availableBlocksLong * blockSize
            sb.append(
                String.format(
                    Locale.US,
                    "Almacenamiento:    %.1f GB libres / %.1f GB\n",
                    avail / (1024.0 * 1024 * 1024),
                    total / (1024.0 * 1024 * 1024),
                ),
            )
        }
        sb.append('\n')

        // 3. Pantalla
        sb.append("═══ 3. PANTALLA ═══\n")
        runCatching {
            val dm: DisplayMetrics = ctx.resources.displayMetrics
            sb.append("Resolución:        ").append(dm.widthPixels).append(" x ").append(dm.heightPixels).append(" px\n")
            sb.append(String.format(Locale.US, "Densidad:          %d dpi\n", dm.densityDpi))
        }
        sb.append('\n')

        // 4. App
        sb.append("═══ 4. APP ═══\n")
        runCatching {
            val pm: PackageManager = ctx.packageManager
            val pi: PackageInfo = pm.getPackageInfo(ctx.packageName, 0)
            sb.append("Package:           ").append(pi.packageName).append('\n')
            @Suppress("DEPRECATION")
            sb.append("Versión:           ").append(pi.versionName).append(" (").append(pi.versionCode).append(")\n")
            sb.append("Primera instalación: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(pi.firstInstallTime))).append('\n')
            sb.append("Última actualización: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(pi.lastUpdateTime))).append('\n')

            val ai: ApplicationInfo = pi.applicationInfo
            val apk = File(ai.sourceDir)
            sb.append(String.format(Locale.US, "Tamaño APK:        %.2f MB\n", apk.length() / (1024.0 * 1024)))
            sb.append("Debug:             ").append(if ((ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) "Sí" else "No").append('\n')

            runCatching {
                @Suppress("DEPRECATION")
                val sigs: Array<Signature>? = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures
                if (!sigs.isNullOrEmpty()) {
                    val md = MessageDigest.getInstance("SHA-256")
                    val hash = md.digest(sigs[0].toByteArray())
                    val hex = StringBuilder()
                    for (b in hash) hex.append(String.format("%02x", b))
                    sb.append("Firma SHA-256:     ").append(hex.substring(0, Math.min(16, hex.length))).append("...\n")
                }
            }
        }.onFailure { e -> sb.append("Error: ").append(e.message).append('\n') }
        sb.append('\n')

        // 5. Configuración
        sb.append("═══ 5. CONFIGURACIÓN ═══\n")
        runCatching {
            val prefs: SharedPreferences = SecurePrefs.get(ctx)
            sb.append("Servidor:          ").append(prefs.getString("server", "—")).append('\n')
            sb.append("Puerto:            ").append(prefs.getString("port", "—")).append('\n')
            sb.append("Usuario:           ").append(prefs.getString("user", "—")).append('\n')
            val pass = prefs.getString("password", "") ?: ""
            sb.append("Contraseña:        ")
                .append(if (pass.isEmpty()) "(vacía)" else "(oculta, ${pass.length} caracteres)")
                .append('\n')
            sb.append("Modo dev:          ").append(if (prefs.getBoolean("developer_mode", false)) "Sí" else "No").append('\n')
        }.onFailure { e -> sb.append("Error: ").append(e.message).append('\n') }
        sb.append('\n')

        // 6. VPN
        sb.append("═══ 6. VPN ═══\n")
        sb.append("VPN activa:        ").append(if (ProxyStatus.vpnRunning.get()) "Sí" else "No").append('\n')
        sb.append("Servidor proxy:    ").append(ProxyStatus.serverHost).append(':').append(ProxyStatus.serverPort).append('\n')
        sb.append("Uptime:            ").append(ProxyStatus.formatUptime(ProxyStatus.startedAt)).append('\n')
        sb.append("Conexiones:        ").append(ProxyStatus.activeConnections.get()).append(" activas / ").append(ProxyStatus.totalConnections.get()).append(" totales\n")
        sb.append("Bytes enviados:    ").append(ProxyStatus.formatBytes(ProxyStatus.bytesSent.get())).append('\n')
        sb.append("Bytes recibidos:   ").append(ProxyStatus.formatBytes(ProxyStatus.bytesReceived.get())).append('\n')
        sb.append("Velocidad ↑:       ").append(ProxyStatus.formatSpeedUp()).append('\n')
        sb.append("Velocidad ↓:       ").append(ProxyStatus.formatSpeedDown()).append("\n\n")

        // 7. Red
        sb.append("═══ 7. RED ═══\n")
        runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                val active: Network? = cm.activeNetwork
                val caps: NetworkCapabilities? = if (active != null) cm.getNetworkCapabilities(active) else null
                val lp: LinkProperties? = if (active != null) cm.getLinkProperties(active) else null

                if (caps != null) {
                    var tipo = "Desconocido"
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) tipo = "WiFi"
                    else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) tipo = "Móvil"
                    else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) tipo = "Ethernet"
                    else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) tipo = "VPN"
                    sb.append("Tipo de red:       ").append(tipo).append('\n')
                    sb.append("Internet:          ").append(if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) "Sí" else "No").append('\n')
                }

                if (lp != null) {
                    if (lp.linkAddresses.isNotEmpty()) {
                        sb.append("IP local:          ").append(lp.linkAddresses[0].address.hostAddress).append('\n')
                    }
                    if (lp.routes.isNotEmpty() && lp.routes[0].gateway != null) {
                        sb.append("Gateway:           ").append(lp.routes[0].gateway?.hostAddress).append('\n')
                    }
                    sb.append("DNS del sistema:   ")
                    val dns = lp.dnsServers
                    for ((i, addr) in dns.withIndex()) {
                        if (i > 0) sb.append(", ")
                        sb.append(addr.hostAddress)
                    }
                    sb.append('\n')

                    val proxy: ProxyInfo? = lp.httpProxy
                    sb.append("Proxy del WiFi:    ")
                        .append(if (proxy != null) "${proxy.host}:${proxy.port}" else "Ninguno")
                        .append('\n')
                }
            }

            runCatching {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                if (wm != null) {
                    @Suppress("DEPRECATION")
                    val wi: WifiInfo? = wm.connectionInfo
                    if (wi != null) {
                        @Suppress("DEPRECATION")
                        var ssid = wi.ssid
                        if (ssid != null) ssid = ssid.replace("\"", "")
                        sb.append("SSID:              ").append(ssid ?: "—").append('\n')
                        @Suppress("DEPRECATION")
                        sb.append("RSSI:              ").append(wi.rssi).append(" dBm\n")
                        @Suppress("DEPRECATION")
                        sb.append("Velocidad link:    ").append(wi.linkSpeed).append(" Mbps\n")
                    }
                }
            }
        }.onFailure { e -> sb.append("Error: ").append(e.message).append('\n') }
        sb.append('\n')

        // 8. Logs
        sb.append("═══ 8. ÚLTIMOS LOGS (hasta 300 líneas) ═══\n")
        runCatching {
            val logs = LogBuffer.snapshot()
            val inicio = Math.max(0, logs.size - 300)
            for (i in inicio until logs.size) {
                sb.append(LogBuffer.formatEntry(logs[i])).append('\n')
            }
            sb.append("\nTotal de logs en buffer: ").append(logs.size).append('\n')
        }.onFailure { e -> sb.append("Error obteniendo logs: ").append(e.message).append('\n') }
        sb.append('\n')

        sb.append(line)
        sb.append("  FIN DEL REPORTE\n")
        sb.append(line)

        return sb.toString()
    }

    private fun isRooted(): Boolean {
        val paths = arrayOf(
            "/system/app/Superuser.apk", "/sbin/su", "/system/bin/su",
            "/system/xbin/su", "/data/local/xbin/su", "/data/local/bin/su",
            "/system/sd/xbin/su", "/system/bin/failsafe/su",
            "/data/local/su", "/su/bin/su",
        )
        return paths.any { File(it).exists() }
    }

    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.startsWith("unknown") ||
            "google_sdk" in Build.MODEL ||
            "Emulator" in Build.MODEL ||
            "Android SDK built for x86" in Build.MODEL ||
            "Genymotion" in Build.MANUFACTURER ||
            (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic")) ||
            "google_sdk" == Build.PRODUCT
}
