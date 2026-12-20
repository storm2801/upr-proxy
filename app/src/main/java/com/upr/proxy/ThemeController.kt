package com.upr.proxy

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/**
 * Preferencia de tema claro/oscuro, independiente del ajuste del sistema.
 * El modo oscuro es el predeterminado, igual que en UPR Proxy Desktop.
 */
object ThemeController {

    private const val PREFS = "upr_theme"
    private const val KEY_LIGHT = "light_mode"

    fun isLight(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LIGHT, false)

    fun setLight(context: Context, light: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LIGHT, light)
            .apply()
        apply(context)
    }

    fun apply(context: Context) {
        val mode = if (isLight(context)) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }
}

class UprApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeController.apply(this)
    }
}
