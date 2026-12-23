package com.upr.proxy

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * Consulta el manifiesto firmado de la última release de Android.
 *
 * No usa la API de GitHub: descarga `manifest.json` y `manifest.json.sig` como
 * assets de la release `latest`. La decisión de actualizar se basa en el
 * `versionCode` validado del manifiesto, no en el nombre de versión.
 */
object UpdateChecker {
    private const val TAG = "UpdateChecker"
    private const val REPOSITORY = "storm2801/upr-proxy"
    private const val MANIFEST_URL =
        "https://github.com/$REPOSITORY/releases/latest/download/manifest.json"
    private const val SIGNATURE_URL =
        "https://github.com/$REPOSITORY/releases/latest/download/manifest.json.sig"
    private const val ACCEPT_JSON = "application/json"
    private const val TIMEOUT_MS = 15_000

    private const val PREFS = "upr_proxy_update"
    private const val KEY_POSTPONED_CODE = "postponed_version_code"
    private const val KEY_POSTPONED_NAME = "postponed_version_name"

    private val pool = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    fun interface Callback {
        fun onResult(hasUpdate: Boolean, info: UpdateInfo?, errorMessage: String?)
    }

    /** Comprobación automática al abrir la app; calla si falla o está pospuesta. */
    @JvmStatic
    fun check(ctx: Context, cb: Callback) {
        check(ctx, false, cb)
    }

    /**
     * `manual = true` ignora una versión pospuesta y devuelve errores para que
     * la pantalla de desarrollador pueda mostrarlos. El callback corre en el
     * hilo principal.
     */
    @JvmStatic
    fun check(ctx: Context, manual: Boolean, cb: Callback) {
        val app = ctx.applicationContext
        pool.submit {
            try {
                val manifestBytes = UpdateNetwork.fetchBytes(
                    app,
                    MANIFEST_URL,
                    ACCEPT_JSON,
                    UpdateNetwork.MAX_MANIFEST_BYTES,
                    TIMEOUT_MS,
                )
                val signatureBytes = UpdateNetwork.fetchBytes(
                    app,
                    SIGNATURE_URL,
                    ACCEPT_JSON,
                    UpdateNetwork.MAX_SIGNATURE_BYTES,
                    TIMEOUT_MS,
                )
                val installedCode = AppSigning.installedVersionCode(app)
                val fingerprint = AppSigning.installedFingerprint(app)
                val outcome = UpdateManifest.evaluate(
                    manifestBytes,
                    signatureBytes,
                    installedCode,
                    fingerprint,
                )
                when (outcome) {
                    is UpdateManifest.Outcome.Available -> {
                        val info = outcome.info
                        if (!manual && isPostponed(app, info)) {
                            L.i(TAG, "Actualización ${info.versionName} pospuesta por el usuario")
                            ui.post { cb.onResult(false, null, null) }
                        } else {
                            L.i(
                                TAG,
                                "Actualización firmada disponible: ${info.versionName} " +
                                    "(${info.versionCode})",
                            )
                            ui.post { cb.onResult(true, info, null) }
                        }
                    }
                    is UpdateManifest.Outcome.UpToDate -> {
                        L.i(TAG, "La app ya está actualizada (${outcome.versionName})")
                        ui.post { cb.onResult(false, null, null) }
                    }
                    is UpdateManifest.Outcome.Invalid -> {
                        L.w(TAG, "Manifiesto de actualización rechazado: ${outcome.message}")
                        ui.post { cb.onResult(false, null, outcome.message) }
                    }
                }
            } catch (error: Exception) {
                val message = error.message ?: "error de red"
                L.w(TAG, "No se pudo consultar la actualización: $message")
                ui.post { cb.onResult(false, null, "No se pudo comprobar la actualización: $message") }
            }
        }
    }

    /** Guarda la versión que el usuario decidió posponer. */
    @JvmStatic
    fun postpone(ctx: Context, info: UpdateInfo) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_POSTPONED_CODE, info.versionCode)
            .putString(KEY_POSTPONED_NAME, info.versionName)
            .apply()
        L.i(TAG, "Actualización ${info.versionName} pospuesta")
    }

    /** True si esa versión o una anterior ya fue pospuesta por el usuario. */
    @JvmStatic
    fun isPostponed(ctx: Context, info: UpdateInfo): Boolean {
        val prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_POSTPONED_CODE, 0L) >= info.versionCode
    }
}
