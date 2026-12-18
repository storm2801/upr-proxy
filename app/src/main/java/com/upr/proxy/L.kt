package com.upr.proxy

import android.util.Log

/**
 * Wrapper de android.util.Log que además manda cada línea a LogBuffer,
 * para que la pantalla de Logs las pueda mostrar en vivo.
 */
object L {
    @JvmStatic fun d(tag: String, msg: String) { Log.d(tag, msg); LogBuffer.log('D', tag, msg) }
    @JvmStatic fun d(tag: String, msg: String, t: Throwable?) {
        Log.d(tag, msg, t); LogBuffer.log('D', tag, "$msg: ${t?.message}")
    }
    @JvmStatic fun i(tag: String, msg: String) { Log.i(tag, msg); LogBuffer.log('I', tag, msg) }
    @JvmStatic fun i(tag: String, msg: String, t: Throwable?) {
        Log.i(tag, msg, t); LogBuffer.log('I', tag, "$msg: ${t?.message}")
    }
    @JvmStatic fun w(tag: String, msg: String) { Log.w(tag, msg); LogBuffer.log('W', tag, msg) }
    @JvmStatic fun w(tag: String, msg: String, t: Throwable?) {
        Log.w(tag, msg, t); LogBuffer.log('W', tag, "$msg: ${t?.message}")
    }
    @JvmStatic fun e(tag: String, msg: String) { Log.e(tag, msg); LogBuffer.log('E', tag, msg) }
    @JvmStatic fun e(tag: String, msg: String, t: Throwable?) {
        Log.e(tag, msg, t); LogBuffer.log('E', tag, "$msg: ${t?.message}")
    }
}
