package com.upr.proxy

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Buffer circular en memoria que guarda las últimas N líneas de log.
 * La pantalla de Logs se suscribe a este buffer para mostrarlas en vivo.
 */
object LogBuffer {

    private const val MAX_LINES = 1000
    private val entries = ArrayList<Entry>(MAX_LINES)
    private val listeners = ArrayList<Listener>()
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @JvmStatic
    @Synchronized
    fun log(level: Char, tag: String, msg: String) {
        val e = Entry(System.currentTimeMillis(), level, tag, msg)
        entries += e
        if (entries.size > MAX_LINES) {
            entries.subList(0, entries.size - MAX_LINES).clear()
        }
        listeners.toList().forEach { l -> runCatching { l.onNewEntry(e) } }
    }

    @JvmStatic @Synchronized
    fun snapshot(): List<Entry> = entries.toList()

    @JvmStatic @Synchronized
    fun clear() { entries.clear() }

    @JvmStatic @Synchronized
    fun fullText(): String = buildString {
        entries.forEach { append(formatEntry(it)).append('\n') }
    }

    @JvmStatic
    fun formatEntry(e: Entry): String =
        "${fmt.format(Date(e.timestamp))} ${e.level} ${e.tag}: ${e.message}"

    @JvmStatic @Synchronized
    fun register(l: Listener) { listeners += l }

    @JvmStatic @Synchronized
    fun unregister(l: Listener) { listeners -= l }

    data class Entry(
        @JvmField val timestamp: Long,
        @JvmField val level: Char,
        @JvmField val tag: String,
        @JvmField val message: String,
    )

    fun interface Listener {
        fun onNewEntry(e: Entry)
    }
}
