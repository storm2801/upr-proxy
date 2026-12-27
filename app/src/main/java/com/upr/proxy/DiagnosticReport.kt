package com.upr.proxy

import android.app.ActivityManager
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.LayoutInflater
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Recopila los datos de soporte y muestra/exporta el diagnóstico.
 *
 * Todo el texto se construye en [DiagnosticReportBuilder], que omite usuario,
 * contraseña, SSID, IP local, DNS y otros datos privados de la red, y sanitiza
 * el registro antes de mostrarlo, copiarlo o compartirlo como archivo.
 */
object DiagnosticReport {

    private const val TAG = "DiagnosticReport"

    private data class Report(val generatedAt: Long, val text: String)

    @JvmStatic
    fun generateAndShow(ctx: AppCompatActivity) {
        try {
            val report = build(ctx)
            showDialog(ctx, report)
        } catch (e: Exception) {
            L.e(TAG, "Error generando reporte", e)
            Toast.makeText(
                ctx,
                "No se pudo generar el diagnóstico. Revisa los logs.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun build(ctx: Context): Report {
        val generatedAt = System.currentTimeMillis()
        val prefs: SharedPreferences = SecurePrefs.get(ctx)
        val user = prefs.getString("user", "") ?: ""
        val pass = prefs.getString("password", "") ?: ""
        val server = prefs.getString("server", "—") ?: "—"
        val port = prefs.getString("port", "—") ?: "—"

        var versionName = "?"
        var versionCode = 0L
        var debugBuild = false
        var signaturePrefix: String? = null
        var apkSizeMb: Double? = null
        runCatching {
            val pm = ctx.packageManager
            val pi: PackageInfo = pm.getPackageInfo(ctx.packageName, 0)
            versionName = pi.versionName ?: "?"
            versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
            val ai: ApplicationInfo = pi.applicationInfo
                ?: error("applicationInfo ausente")
            debugBuild = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            apkSizeMb = File(ai.sourceDir).length() / (1024.0 * 1024.0)
            signaturePrefix = runCatching {
                @Suppress("DEPRECATION")
                val signatures: Array<Signature>? = pm.getPackageInfo(
                    ctx.packageName,
                    PackageManager.GET_SIGNATURES,
                ).signatures
                val signature = signatures?.firstOrNull() ?: return@runCatching null
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(signature.toByteArray())
                val hex = digest.joinToString("") { "%02x".format(it) }
                hex.take(16) + "..."
            }.getOrNull()
        }

        var ramTotalGb: Double? = null
        var ramAvailableGb: Double? = null
        var lowMemory: Boolean? = null
        runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val info = ActivityManager.MemoryInfo()
            if (am != null) {
                am.getMemoryInfo(info)
                ramTotalGb = info.totalMem / (1024.0 * 1024 * 1024)
                ramAvailableGb = info.availMem / (1024.0 * 1024 * 1024)
                lowMemory = info.lowMemory
            }
        }

        var storageFreeGb: Double? = null
        var storageTotalGb: Double? = null
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val blockSize = stat.blockSizeLong
            storageFreeGb = stat.availableBlocksLong * blockSize / (1024.0 * 1024 * 1024)
            storageTotalGb = stat.blockCountLong * blockSize / (1024.0 * 1024 * 1024)
        }

        var screenWidth: Int? = null
        var screenHeight: Int? = null
        var densityDpi: Int? = null
        runCatching {
            val metrics: DisplayMetrics = ctx.resources.displayMetrics
            screenWidth = metrics.widthPixels
            screenHeight = metrics.heightPixels
            densityDpi = metrics.densityDpi
        }

        val network = describeNetwork(ctx)
        val vpnRunning = ProxyStatus.vpnRunning.get()

        val input = DiagnosticReportBuilder.Input(
            generatedAt = generatedAt,
            appVersionName = versionName,
            appVersionCode = versionCode,
            packageName = ctx.packageName,
            manufacturer = Build.MANUFACTURER ?: "—",
            brand = Build.BRAND ?: "—",
            model = Build.MODEL ?: "—",
            product = Build.PRODUCT ?: "—",
            hardware = Build.HARDWARE ?: "—",
            androidRelease = Build.VERSION.RELEASE ?: "—",
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH ?: "",
            supportedAbis = Build.SUPPORTED_ABIS?.joinToString(", ") ?: "—",
            locale = Locale.getDefault().toString(),
            timeZone = TimeZone.getDefault().id,
            rooted = isRooted(),
            emulator = isEmulator(),
            ramTotalGb = ramTotalGb,
            ramAvailableGb = ramAvailableGb,
            lowMemory = lowMemory,
            storageFreeGb = storageFreeGb,
            storageTotalGb = storageTotalGb,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            densityDpi = densityDpi,
            debugBuild = debugBuild,
            signaturePrefix = signaturePrefix,
            apkSizeMb = apkSizeMb,
            server = server,
            port = port,
            credentialsConfigured = user.isNotBlank() && pass.isNotEmpty(),
            developerMode = prefs.getBoolean("developer_mode", false),
            vpnRunning = vpnRunning,
            activeServerHost = ProxyStatus.serverHost,
            activeServerPort = ProxyStatus.serverPort,
            startedAt = ProxyStatus.startedAt,
            activeConnections = ProxyStatus.activeConnections.get(),
            totalConnections = ProxyStatus.totalConnections.get(),
            bytesSent = ProxyStatus.bytesSent.get(),
            bytesReceived = ProxyStatus.bytesReceived.get(),
            speedUp = ProxyStatus.formatSpeedUp(),
            speedDown = ProxyStatus.formatSpeedDown(),
            networkType = network.first,
            hasInternet = network.second,
            logs = LogBuffer.snapshot().map { LogBuffer.formatEntry(it) },
            username = user.trim(),
            password = pass,
        )
        return Report(generatedAt, DiagnosticReportBuilder.build(input))
    }

    private fun describeNetwork(ctx: Context): Pair<String, Boolean> {
        var type = "Desconocido"
        var hasInternet = false
        runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork
            val caps: NetworkCapabilities? = if (active != null) {
                cm.getNetworkCapabilities(active)
            } else {
                null
            }
            if (caps != null) {
                type = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Móvil"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                    else -> "Desconocido"
                }
                hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }
        return type to hasInternet
    }

    private fun showDialog(ctx: AppCompatActivity, report: Report) {
        val d = Dialog(ctx)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_report, null)
        d.setContentView(view)

        d.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val params = WindowManager.LayoutParams().apply {
                copyFrom(window.attributes)
                width = (ctx.resources.displayMetrics.widthPixels * 0.95).toInt()
                height = WindowManager.LayoutParams.WRAP_CONTENT
            }
            window.attributes = params
        }

        view.findViewById<TextView>(R.id.txtReportContent).text = report.text

        view.findViewById<MaterialButton>(R.id.btnCopyReport).setOnClickListener {
            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("UPR Proxy — Diagnóstico", report.text),
                )
                Toast.makeText(
                    ctx,
                    "Diagnóstico sanitizado copiado al portapapeles.",
                    Toast.LENGTH_LONG,
                ).show()
                L.i(TAG, "Reporte copiado (${report.text.length} caracteres)")
            }
        }

        view.findViewById<MaterialButton>(R.id.btnShareReport).setOnClickListener {
            shareReport(ctx, report)
        }

        view.findViewById<MaterialButton>(R.id.btnCloseReport).setOnClickListener { d.dismiss() }
        d.setCancelable(true)
        d.show()

        L.i(TAG, "Reporte mostrado en diálogo (${report.text.length} caracteres)")
    }

    private fun shareReport(ctx: AppCompatActivity, report: Report) {
        runCatching {
            val directory = File(ctx.cacheDir, "diagnostics").apply { mkdirs() }
            directory.listFiles()?.forEach { old -> old.delete() }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date(report.generatedAt))
            val file = File(directory, "diagnostico-upr-proxy-$stamp.txt")
            file.writeText(report.text, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                ctx,
                "${ctx.packageName}.fileprovider",
                file,
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico UPR Proxy")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(send, "Compartir diagnóstico"))
            L.i(TAG, "Reporte preparado para compartir")
        }.onFailure { error ->
            L.w(TAG, "No se pudo compartir el reporte: ${error.javaClass.simpleName}")
            Toast.makeText(
                ctx,
                "No se pudo preparar el archivo de diagnóstico.",
                Toast.LENGTH_LONG,
            ).show()
        }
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
