package com.upr.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ProxyStatusTest {

    @Test
    fun formatBytesUsesBinaryUnits() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("0 B", ProxyStatus.formatBytes(0))
            assertEquals("512 B", ProxyStatus.formatBytes(512))
            assertEquals("1.0 KB", ProxyStatus.formatBytes(1024))
            assertEquals("1.5 MB", ProxyStatus.formatBytes(1024L * 1024 * 3 / 2))
            assertEquals("2.00 GB", ProxyStatus.formatBytes(1024L * 1024 * 1024 * 2))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun formatUptimeHandlesIdleAndDurations() {
        assertEquals("—", ProxyStatus.formatUptime(0))
        val started = System.currentTimeMillis() - 125_000
        val text = ProxyStatus.formatUptime(started)
        assertTrue("Formato inesperado: $text", text.contains("min"))
        assertTrue("Formato inesperado: $text", text.endsWith("s"))
    }

    @Test
    fun consumeErrorReturnsOnce() {
        ProxyStatus.setError("fallo de prueba")
        assertEquals("fallo de prueba", ProxyStatus.consumeError())
        assertEquals(null, ProxyStatus.consumeError())
    }

    @Test
    fun updateInfoKeepsReleaseData() {
        val info = UpdateInfo(
            versionName = "2.1",
            tagName = "v2.1",
            apkUrl = "https://example.invalid/UPRProxy-2.1.apk",
            changelog = "Cambios de ejemplo",
            mandatory = false,
            publishedAt = "2026-12-20",
        )
        assertEquals("2.1", info.versionName)
        assertEquals("v2.1", info.tagName)
        assertEquals("Cambios de ejemplo", info.changelog)
    }
}
