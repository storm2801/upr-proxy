package com.upr.proxy

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Almacén cifrado para credenciales del proxy.
 * Usa EncryptedSharedPreferences con AES256-GCM y MasterKey del keystore
 * de Android. Si el dispositivo se compromete, las credenciales siguen
 * cifradas con una clave que solo el sistema conoce.
 *
 * Si el cifrado falla (dispositivo muy antiguo), cae a SharedPreferences
 * normales para no romper la app.
 */
object SecurePrefs {

    private const val FILE_NAME = "upr_proxy_secure"
    private const val FALLBACK_FILE = "upr_proxy"
    @Volatile private var instance: SharedPreferences? = null

    @JvmStatic
    @Synchronized
    fun get(ctx: Context): SharedPreferences {
        instance?.let { return it }
        val prefs = runCatching {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                ctx,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            ).also { L.i("SecurePrefs", "Almacén cifrado listo") }
        }.getOrElse { e ->
            L.w("SecurePrefs", "Cifrado no disponible, fallback a SharedPreferences: ${e.message}")
            ctx.getSharedPreferences(FALLBACK_FILE, Context.MODE_PRIVATE)
        }
        instance = prefs
        return prefs
    }

    /** Migra datos viejos (texto plano) al almacén cifrado si aún no se hizo. */
    @JvmStatic
    fun migrateIfNeeded(ctx: Context) {
        val secure = get(ctx)
        if (secure.getBoolean("__migrated", false)) return

        val old = ctx.getSharedPreferences(FALLBACK_FILE, Context.MODE_PRIVATE)
        val oldServer = old.getString("server", null)
        if (oldServer != null && !secure.contains("server")) {
            secure.edit()
                .putString("server", oldServer)
                .putString("port", old.getString("port", "8080"))
                .putString("user", old.getString("user", ""))
                .putString("password", old.getString("password", ""))
                .putBoolean("developer_mode", old.getBoolean("developer_mode", false))
                .putBoolean("__migrated", true)
                .apply()
            old.edit().clear().apply() // borrar el archivo antiguo
            L.i("SecurePrefs", "Datos migrados a almacén cifrado")
        } else {
            secure.edit().putBoolean("__migrated", true).apply()
        }
    }
}
