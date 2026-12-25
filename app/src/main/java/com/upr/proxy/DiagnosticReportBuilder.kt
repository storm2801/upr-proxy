package com.upr.proxy

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Construye el reporte de diagnóstico como texto puro y sanitizado.
 *
 * No depende de clases Android: la actividad [DiagnosticReport] recopila los
 * datos y este objeto los formatea. El reporte no acepta usuario, contraseña,
 * SSID, IP local, DNS ni puerta de enlace; solo incluye datos de soporte y el
 * registro reciente pasado por [LogSanitizer].
 */
object DiagnosticReportBuilder {
    private const val MAX_LOG_LINES = 300
    private const val LINE = "═══════════════════════════════════════════════════════"

    data class Input(
        val generatedAt: Long,
        val appVersionName: String,
        val appVersionCode: Long,
        val packageName: String,
        val manufacturer: String,
        val brand: String,
        val model: String,
        val product: String,
        val hardware: String,
        val androidRelease: String,
        val sdkInt: Int,
        val securityPatch: String,
        val supportedAbis: String,
        val locale: String,
        val timeZone: String,
        val rooted: Boolean,
        val emulator: Boolean,
        val ramTotalGb: Double?,
        val ramAvailableGb: Double?,
        val lowMemory: Boolean?,
        val storageFreeGb: Double?,
        val storageTotalGb: Double?,
        val screenWidth: Int?,
        val screenHeight: Int?,
        val densityDpi: Int?,
        val debugBuild: Boolean,
        val signaturePrefix: String?,
        val apkSizeMb: Double?,
        val server: String,
        val port: String,
        val credentialsConfigured: Boolean,
        val developerMode: Boolean,
        val vpnRunning: Boolean,
        val activeServerHost: String,
        val activeServerPort: Int,
        val startedAt: Long,
        val activeConnections: Int,
        val totalConnections: Long,
        val bytesSent: Long,
        val bytesReceived: Long,
        val speedUp: String,
        val speedDown: String,
        val networkType: String,
        val hasInternet: Boolean,
        val logs: List<String>,
        val username: String = "",
        val password: String = "",
    )

    @JvmStatic
    fun build(input: Input): String {
        val report = StringBuilder(4096)
        val line = "$LINE\n"
        val utc = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        report.append(line)
        report.append("  UPR PROXY — REPORTE DE DIAGNÓSTICO\n")
        report.append("  Generado (UTC): ").append(utc.format(Date(input.generatedAt))).append('\n')
        report.append(line).append('\n')

        report.append("═══ 1. DISPOSITIVO ═══\n")
        report.append("Fabricante:        ").append(input.manufacturer).append('\n')
        report.append("Marca:             ").append(input.brand).append('\n')
        report.append("Modelo:            ").append(input.model).append('\n')
        report.append("Producto:          ").append(input.product).append('\n')
        report.append("Hardware:          ").append(input.hardware).append('\n')
        report.append("Android:           ").append(input.androidRelease)
            .append(" (API ").append(input.sdkInt).append(")\n")
        if (input.securityPatch.isNotBlank()) {
            report.append("Parche de seguridad: ").append(input.securityPatch).append('\n')
        }
        report.append("Arquitecturas:     ").append(input.supportedAbis).append('\n')
        report.append("Idioma:            ").append(input.locale).append('\n')
        report.append("Zona horaria:      ").append(input.timeZone).append('\n')
        report.append("Rooted:            ").append(siNo(input.rooted)).append('\n')
        report.append("Emulador:          ").append(siNo(input.emulator)).append("\n\n")

        report.append("═══ 2. MEMORIA ═══\n")
        if (input.ramTotalGb != null && input.ramAvailableGb != null) {
            report.append(String.format(Locale.US, "RAM total:         %.2f GB\n", input.ramTotalGb))
            report.append(String.format(Locale.US, "RAM disponible:    %.2f GB\n", input.ramAvailableGb))
            input.lowMemory?.let { report.append("Low memory:        ").append(siNo(it)).append('\n') }
        } else {
            report.append("RAM:               no disponible\n")
        }
        if (input.storageFreeGb != null && input.storageTotalGb != null) {
            report.append(
                String.format(
                    Locale.US,
                    "Almacenamiento:    %.1f GB libres / %.1f GB\n",
                    input.storageFreeGb,
                    input.storageTotalGb,
                ),
            )
        } else {
            report.append("Almacenamiento:    no disponible\n")
        }
        report.append('\n')

        report.append("═══ 3. PANTALLA ═══\n")
        if (input.screenWidth != null && input.screenHeight != null && input.densityDpi != null) {
            report.append("Resolución:        ").append(input.screenWidth).append(" x ")
                .append(input.screenHeight).append(" px\n")
            report.append("Densidad:          ").append(input.densityDpi).append(" dpi\n")
        } else {
            report.append("Pantalla:          no disponible\n")
        }
        report.append('\n')

        report.append("═══ 4. APP ═══\n")
        report.append("Package:           ").append(input.packageName).append('\n')
        report.append("Versión:           ").append(input.appVersionName)
            .append(" (").append(input.appVersionCode).append(")\n")
        report.append("Debug:             ").append(siNo(input.debugBuild)).append('\n')
        report.append("Firma SHA-256:     ").append(input.signaturePrefix ?: "—").append('\n')
        if (input.apkSizeMb != null) {
            report.append(String.format(Locale.US, "Tamaño APK:        %.2f MB\n", input.apkSizeMb))
        }
        report.append('\n')

        report.append("═══ 5. CONFIGURACIÓN ═══\n")
        report.append("Servidor:          ").append(input.server).append('\n')
        report.append("Puerto:            ").append(input.port).append('\n')
        report.append("Credenciales:      ")
            .append(if (input.credentialsConfigured) "configuradas" else "no configuradas")
            .append('\n')
        report.append("Modo dev:          ").append(siNo(input.developerMode)).append('\n')
        report.append("Privacidad:        usuario, contraseña y secretos omitidos.\n\n")

        report.append("═══ 6. VPN ═══\n")
        report.append("VPN activa:        ").append(siNo(input.vpnRunning)).append('\n')
        val activeServer = if (input.vpnRunning && input.activeServerHost.isNotEmpty()) {
            "${input.activeServerHost}:${input.activeServerPort}"
        } else {
            "—"
        }
        report.append("Servidor activo:   ").append(activeServer).append('\n')
        report.append("Uptime:            ").append(
            formatUptime(input.vpnRunning, input.startedAt, input.generatedAt),
        ).append('\n')
        report.append("Conexiones:        ").append(input.activeConnections)
            .append(" activas / ").append(input.totalConnections).append(" totales\n")
        report.append("Bytes enviados:    ").append(formatBytes(input.bytesSent)).append('\n')
        report.append("Bytes recibidos:   ").append(formatBytes(input.bytesReceived)).append('\n')
        report.append("Velocidad ↑:       ").append(input.speedUp).append('\n')
        report.append("Velocidad ↓:       ").append(input.speedDown).append("\n\n")

        report.append("═══ 7. RED ═══\n")
        report.append("Tipo de red:       ").append(input.networkType).append('\n')
        report.append("Internet:          ").append(siNo(input.hasInternet)).append('\n')
        report.append("Privacidad:        SSID, IP local, DNS y puerta de enlace omitidos.\n\n")

        report.append("═══ 8. ÚLTIMOS LOGS (hasta $MAX_LOG_LINES líneas, sanitizados) ═══\n")
        val shown = input.logs.takeLast(MAX_LOG_LINES)
        for (entry in shown) {
            report.append(LogSanitizer.sanitizeForCredentials(entry, input.username, input.password))
                .append('\n')
        }
        report.append("\nTotal de logs en buffer: ").append(input.logs.size).append('\n')
        report.append('\n')

        report.append(line)
        report.append("  FIN DEL REPORTE\n")
        report.append(line)

        return LogSanitizer.sanitizeForCredentials(
            report.toString(),
            input.username,
            input.password,
        )
    }

    private fun siNo(value: Boolean): String = if (value) "Sí" else "No"

    private fun formatUptime(running: Boolean, startedAt: Long, now: Long): String {
        if (!running || startedAt <= 0L) return "—"
        val seconds = ((now - startedAt) / 1000L).coerceAtLeast(0L)
        return when {
            seconds < 60 -> "$seconds s"
            seconds < 3600 -> "${seconds / 60} min ${seconds % 60} s"
            else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
    }
}
