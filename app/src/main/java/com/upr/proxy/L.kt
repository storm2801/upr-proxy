package com.upr.proxy

import android.util.Log

/**
 * Wrapper de android.util.Log que sanitiza los mensajes antes de enviarlos a
 * Logcat y a LogBuffer. La pantalla de Logs, la copia y el diagnóstico leen
 * siempre texto redactado.
 */
object L {
    private fun clean(message: String): String = LogSanitizer.redactSensitive(message)

    private fun cleanThrowable(t: Throwable?): String? =
        t?.message?.takeIf { it.isNotEmpty() }?.let { LogSanitizer.redactSensitive(it) }

    @JvmStatic
    fun d(tag: String, msg: String) {
        val safe = clean(msg)
        Log.d(tag, safe)
        LogBuffer.log('D', tag, safe)
    }

    @JvmStatic
    fun d(tag: String, msg: String, t: Throwable?) {
        val safe = clean(msg)
        Log.d(tag, withStack(safe = safe, t = t))
        LogBuffer.log('D', tag, joined(safe, cleanThrowable(t)))
    }

    @JvmStatic
    fun i(tag: String, msg: String) {
        val safe = clean(msg)
        Log.i(tag, safe)
        LogBuffer.log('I', tag, safe)
    }

    @JvmStatic
    fun i(tag: String, msg: String, t: Throwable?) {
        val safe = clean(msg)
        Log.i(tag, withStack(safe = safe, t = t))
        LogBuffer.log('I', tag, joined(safe, cleanThrowable(t)))
    }

    @JvmStatic
    fun w(tag: String, msg: String) {
        val safe = clean(msg)
        Log.w(tag, safe)
        LogBuffer.log('W', tag, safe)
    }

    @JvmStatic
    fun w(tag: String, msg: String, t: Throwable?) {
        val safe = clean(msg)
        Log.w(tag, withStack(safe = safe, t = t))
        LogBuffer.log('W', tag, joined(safe, cleanThrowable(t)))
    }

    @JvmStatic
    fun e(tag: String, msg: String) {
        val safe = clean(msg)
        Log.e(tag, safe)
        LogBuffer.log('E', tag, safe)
    }

    @JvmStatic
    fun e(tag: String, msg: String, t: Throwable?) {
        val safe = clean(msg)
        Log.e(tag, withStack(safe = safe, t = t))
        LogBuffer.log('E', tag, joined(safe, cleanThrowable(t)))
    }

    private fun joined(safe: String, detail: String?): String =
        if (detail.isNullOrEmpty()) safe else "$safe: $detail"

    private fun withStack(safe: String, t: Throwable?): String {
        if (t == null) return safe
        val stack = runCatching {
            LogSanitizer.redactSensitive(Log.getStackTraceString(t))
        }.getOrDefault(t.javaClass.name)
        return "$safe\n$stack"
    }
}
