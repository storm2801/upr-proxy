package com.upr.proxy

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object ProxyStatus {

    @JvmField val vpnRunning = AtomicBoolean(false)
    /** Estado que el usuario quiere: true = conectado, false = desconectado. */
    @JvmField val desiredConnected = AtomicBoolean(false)
    @JvmField @Volatile var serverHost: String = ""
    @JvmField @Volatile var serverPort: Int = 0
    @JvmField val activeConnections = AtomicInteger(0)
    @JvmField val bytesSent = AtomicLong(0)
    @JvmField val bytesReceived = AtomicLong(0)
    @JvmField val totalConnections = AtomicLong(0)
    @JvmField @Volatile var startedAt: Long = 0

    private val ERROR_LOCK = Any()
    @Volatile private var lastError: String? = null

    /** Guarda un error de conexión del servicio para mostrarlo una sola vez. */
    @JvmStatic
    fun setError(message: String?) {
        synchronized(ERROR_LOCK) {
            lastError = message
        }
    }

    @JvmStatic
    fun consumeError(): String? {
        synchronized(ERROR_LOCK) {
            val message = lastError
            lastError = null
            return message
        }
    }

    // Cálculo de velocidad
    private val lastBytes = AtomicLong(0)
    private val lastCheck = AtomicLong(0)
    @JvmField @Volatile var speedBps: Long = 0         // total (compatibilidad)
    @JvmField @Volatile var speedUpBps: Long = 0       // subida
    @JvmField @Volatile var speedDownBps: Long = 0     // bajada
    private val lastBytesRx = AtomicLong(0)

    @JvmStatic
    fun reset() {
        activeConnections.set(0)
        bytesSent.set(0)
        totalConnections.set(0)
        startedAt = 0
        lastBytes.set(0)
        lastBytesRx.set(0)
        lastCheck.set(0)
        speedBps = 0
        speedUpBps = 0
        speedDownBps = 0
        bytesReceived.set(0)
    }

    /** Llamar periódicamente (1 vez por segundo) para calcular la velocidad. */
    @JvmStatic
    fun updateSpeed() {
        val now = System.currentTimeMillis()
        val last = lastCheck.get()
        if (last == 0L) {
            lastCheck.set(now)
            lastBytes.set(bytesSent.get())
            return
        }
        val dt = now - last
        if (dt >= 800) {
            val currentTx = bytesSent.get()
            val currentRx = bytesReceived.get()
            var dTx = currentTx - lastBytes.get()
            var dRx = currentRx - lastBytesRx.get()
            if (dTx < 0) dTx = 0
            if (dRx < 0) dRx = 0
            speedUpBps = (dTx * 1000) / dt
            speedDownBps = (dRx * 1000) / dt
            speedBps = speedUpBps + speedDownBps
            lastBytes.set(currentTx)
            lastBytesRx.set(currentRx)
            lastCheck.set(now)
        }
    }

    @JvmStatic
    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0)
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024))
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
    }

    @JvmStatic
    fun formatSpeed(): String {
        val s = speedBps
        if (s < 1024) return "$s B/s"
        if (s < 1024 * 1024) return String.format("%.1f KB/s", s / 1024.0)
        return String.format("%.1f MB/s", s / (1024.0 * 1024))
    }

    @JvmStatic
    fun formatSpeedUp(): String {
        val s = speedUpBps
        if (s < 1024) return "$s B/s"
        if (s < 1024 * 1024) return String.format("%.1f KB/s", s / 1024.0)
        return String.format("%.1f MB/s", s / (1024.0 * 1024))
    }

    @JvmStatic
    fun formatSpeedDown(): String {
        val s = speedDownBps
        if (s < 1024) return "$s B/s"
        if (s < 1024 * 1024) return String.format("%.1f KB/s", s / 1024.0)
        return String.format("%.1f MB/s", s / (1024.0 * 1024))
    }

    @JvmStatic
    fun formatUptime(startedAtMs: Long): String {
        if (startedAtMs == 0L) return "—"
        val secs = (System.currentTimeMillis() - startedAtMs) / 1000
        if (secs < 60) return "$secs s"
        val mins = secs / 60
        val rem = secs % 60
        if (mins < 60) return "$mins min $rem s"
        val hours = mins / 60
        return "$hours h ${mins % 60} min"
    }
}
