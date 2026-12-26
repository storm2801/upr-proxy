package com.upr.proxy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportBuilderTest {

    private fun sampleInput(
        logs: List<String> = listOf("el proxy local está activo"),
        username: String = "alumno",
        password: String = "s3cr3t",
    ) = DiagnosticReportBuilder.Input(
        generatedAt = 1_700_000_000_000L,
        appVersionName = "2.2.1",
        appVersionCode = 77,
        packageName = "com.upr.proxy",
        manufacturer = "Google",
        brand = "google",
        model = "Pixel 8",
        product = "shiba",
        hardware = "shiba",
        androidRelease = "15",
        sdkInt = 35,
        securityPatch = "2026-11-05",
        supportedAbis = "arm64-v8a, armeabi-v7a",
        locale = "es_CU",
        timeZone = "America/Havana",
        rooted = false,
        emulator = false,
        ramTotalGb = 8.0,
        ramAvailableGb = 3.5,
        lowMemory = false,
        storageFreeGb = 42.0,
        storageTotalGb = 128.0,
        screenWidth = 1080,
        screenHeight = 2400,
        densityDpi = 420,
        debugBuild = false,
        signaturePrefix = "0123456789abcdef...",
        apkSizeMb = 12.5,
        server = "proxy.upr.edu.cu",
        port = "8080",
        credentialsConfigured = true,
        developerMode = false,
        vpnRunning = true,
        activeServerHost = "proxy.upr.edu.cu",
        activeServerPort = 8080,
        startedAt = 1_699_999_940_000L,
        activeConnections = 2,
        totalConnections = 12,
        bytesSent = 1_024,
        bytesReceived = 4_096,
        speedUp = "12.0 KB/s",
        speedDown = "40.0 KB/s",
        networkType = "WiFi",
        hasInternet = true,
        logs = logs,
        username = username,
        password = password,
    )

    @Test
    fun reporteOmiteSecretosYRedactaLogs() {
        val logs = listOf(
            "usuario=alumno contraseña=s3cr3t en http://alumno:s3cr3t@proxy.upr.edu.cu",
            "Authorization: Basic YWx1bW5vOnMzY3IzdA==",
            "fallo de sesión para alumno con s3cr3t",
            "el proxy local está activo",
        )
        val report = DiagnosticReportBuilder.build(sampleInput(logs = logs))

        for (secret in listOf("s3cr3t", "alumno", "YWx1bW5v")) {
            assertFalse("el reporte filtró $secret:\n$report", report.contains(secret))
        }
        assertTrue(report.contains("el proxy local está activo"))
        assertTrue(report.contains("UPR Proxy") || report.contains("UPR PROXY"))
        assertTrue(report.contains("Versión:           2.2.1 (77)"))
        assertTrue(report.contains("proxy.upr.edu.cu:8080"))
        assertTrue(report.contains(LogSanitizer.PLACEHOLDER))
        assertTrue(report.contains("Tipo de red:       WiFi"))
    }

    @Test
    fun reporteNoIncluyeUsuarioContrasenaSsidNiDatosLocales() {
        val report = DiagnosticReportBuilder.build(sampleInput())

        assertFalse(report.contains("Usuario:"))
        assertFalse(report.contains("Contraseña:"))
        assertFalse(report.contains("SSID:"))
        assertFalse(report.contains("IP local:"))
        assertFalse(report.contains("DNS del sistema:"))
        assertFalse(report.contains("Gateway:"))
        assertTrue(report.contains("Credenciales:      configuradas"))
        assertTrue(report.contains("Privacidad:"))
        assertTrue(report.contains("SSID, IP local, DNS y puerta de enlace omitidos."))
    }

    @Test
    fun soloIncluyeLosUltimosTrescientosLogs() {
        val logs = (0 until 350).map { "linea $it" }
        val report = DiagnosticReportBuilder.build(sampleInput(logs = logs))

        assertFalse(report.contains("linea 49\n"))
        assertTrue(report.contains("linea 50\n"))
        assertTrue(report.contains("linea 349\n"))
        assertTrue(report.contains("Total de logs en buffer: 350"))
    }

    @Test
    fun redaccionDelReporteEsIdempotente() {
        val logs = listOf("token=abc123 usuario=alumno cliente:s3cr3t@host")
        val input = sampleInput(logs = logs)
        val report = DiagnosticReportBuilder.build(input)
        val sanitizedAgain = LogSanitizer.sanitizeForCredentials(report, input.username, input.password)
        assertTrue(report == sanitizedAgain)
    }
}
