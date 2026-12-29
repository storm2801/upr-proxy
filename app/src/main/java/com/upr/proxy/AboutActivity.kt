package com.upr.proxy

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.io.File

/**
 * Pantalla pública «Acerca de»: versión, actualizaciones firmadas, creadores,
 * repositorio y acceso al menú de desarrollador cuando está activado.
 */
class AboutActivity : AppCompatActivity() {

    private lateinit var txtAboutVersion: TextView
    private lateinit var txtUpdateStatus: TextView
    private lateinit var btnCheckUpdates: MaterialButton
    private lateinit var btnDevMenu: MaterialButton

    private var tapCount = 0
    private var firstTapTime = 0L
    private var checking = false

    // Flujo de actualización manual
    private var pendingUpdate: UpdateInfo? = null
    private var waitingInstallPermission = false
    private var hasResumedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)

        txtAboutVersion = findViewById(R.id.txtAboutVersion)
        txtUpdateStatus = findViewById(R.id.txtUpdateStatus)
        btnCheckUpdates = findViewById(R.id.btnCheckUpdates)
        btnDevMenu = findViewById(R.id.btnDevMenu)

        txtAboutVersion.text = versionText()
        txtAboutVersion.setOnClickListener { onVersionTap() }

        findViewById<View>(R.id.btnBackAbout).setOnClickListener { finish() }
        findViewById<View>(R.id.btnCheckUpdates).setOnClickListener { buscarActualizacion() }
        bindLink(R.id.btnCreatorHectorGithub, HECTOR_URL)
        bindLink(R.id.btnCreatorHectorProfile, HECTOR_URL)
        bindLink(R.id.btnCreatorMarcelGithub, MARCEL_URL)
        bindLink(R.id.btnCreatorMarcelProfile, MARCEL_URL)
        bindLinkedin(R.id.btnCreatorHectorLinkedin, HECTOR_LINKEDIN_URL, "LinkedIn de Héctor Manuel")
        bindLinkedin(R.id.btnCreatorMarcelLinkedin, MARCEL_LINKEDIN_URL, "LinkedIn de Marcel")
        findViewById<View>(R.id.btnRepository).setOnClickListener { openUrl(REPO_URL) }
        findViewById<View>(R.id.btnBatteryHelp).setOnClickListener { showBatteryHelp() }
        findViewById<View>(R.id.btnPlayProtectHelp).setOnClickListener { showPlayProtectHelp() }
        findViewById<View>(R.id.btnFaqHelp).setOnClickListener { openUrl(FAQ_URL) }
        btnDevMenu.setOnClickListener { openDevMenu() }
    }

    override fun onResume() {
        super.onResume()
        refreshDevMenuButton()

        if (hasResumedOnce && waitingInstallPermission && pendingUpdate != null) {
            val info = pendingUpdate
            pendingUpdate = null
            waitingInstallPermission = false
            if (packageManager.canRequestPackageInstalls()) {
                L.i(TAG, "Permiso de instalación concedido, retomando descarga")
                txtUpdateStatus.text = "Permiso concedido. Descargando ${info?.versionName}…"
                if (info != null) descargarEInstalar(info)
            } else {
                L.w(TAG, "Permiso de instalación aún no concedido")
                txtUpdateStatus.text = "Permiso de instalación no concedido."
                Toast.makeText(this, "Permiso no concedido. Pulsa otra vez para reintentar.", Toast.LENGTH_LONG).show()
            }
        }
        hasResumedOnce = true
    }

    private fun versionText(): String = runCatching {
        val pi = packageManager.getPackageInfo(packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pi.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pi.versionCode.toLong()
        }
        "Versión ${pi.versionName} ($code)"
    }.getOrDefault("Versión desconocida")

    private fun refreshDevMenuButton() {
        val devMode = SecurePrefs.get(this).getBoolean(KEY_DEV_MODE, false)
        btnDevMenu.visibility = if (devMode) View.VISIBLE else View.GONE
    }

    /** Siete toques sobre la versión activan el modo desarrollador. */
    private fun onVersionTap() {
        if (SecurePrefs.get(this).getBoolean(KEY_DEV_MODE, false)) return
        val now = System.currentTimeMillis()
        if (tapCount == 0 || (now - firstTapTime) > TAP_TIMEOUT_MS) {
            tapCount = 1
            firstTapTime = now
        } else {
            tapCount++
        }
        if (tapCount >= TAPS_TO_ENABLE) {
            SecurePrefs.get(this).edit().putBoolean(KEY_DEV_MODE, true).apply()
            tapCount = 0
            refreshDevMenuButton()
            runCatching {
                val vb = getSystemService(VIBRATOR_SERVICE) as? Vibrator
                if (vb?.hasVibrator() == true) {
                    vb.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            }
            Toast.makeText(this, "Modo desarrollador activado", Toast.LENGTH_SHORT).show()
            L.i(TAG, "Modo desarrollador activado")
        }
    }

    private fun openDevMenu() {
        startActivity(Intent(this, DevMenuActivity::class.java))
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    private fun bindLink(viewId: Int, url: String) {
        findViewById<View>(viewId).setOnClickListener { openUrl(url) }
    }

    /** El botón de LinkedIn solo se activa cuando hay un perfil configurado. */
    private fun bindLinkedin(viewId: Int, url: String, label: String) {
        if (url.isBlank()) return
        findViewById<View>(viewId).apply {
            isEnabled = true
            alpha = 1f
            contentDescription = label
            setOnClickListener { openUrl(url) }
        }
    }

    private fun openUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure { e ->
            L.w(TAG, "No se pudo abrir enlace: ${e.javaClass.simpleName}")
            Toast.makeText(this, "No hay una app para abrir el enlace", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Ayuda ----------

    private fun showBatteryHelp() {
        val guide = DeviceHelp.guide(Build.MANUFACTURER)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val unrestricted = runCatching {
            pm?.isIgnoringBatteryOptimizations(packageName) == true
        }.getOrDefault(false)
        val text = buildString {
            append("Para que Android no corte la VPN en segundo plano, permite que UPR Proxy funcione sin restricciones de batería.\n\n")
            append("Pasos para ${guide.label}:\n")
            guide.steps.forEachIndexed { index, step ->
                append("${index + 1}. ").append(step).append('\n')
            }
            append("\nEstado actual: ")
            append(
                if (unrestricted) "sin restricciones de batería."
                else "la batería aún puede limitar la app.",
            )
        }
        AlertDialog.Builder(this)
            .setTitle("Ahorro de batería")
            .setMessage(text.trim())
            .setPositiveButton("Abrir ajustes de batería") { _, _ -> openBatterySettings() }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun openBatterySettings() {
        val candidates = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName"),
            ),
        )
        for (intent in candidates) {
            val opened = runCatching { startActivity(intent) }.isSuccess
            if (opened) return
        }
        L.w(TAG, "No se pudieron abrir los ajustes de batería")
        Toast.makeText(
            this,
            "Abre Ajustes → Aplicaciones → UPR Proxy → Batería.",
            Toast.LENGTH_LONG,
        ).show()
    }

    private fun showPlayProtectHelp() {
        val text = buildString {
            append("Play Protect puede avisar al instalar una app que no viene de Play Store. Es normal en las versiones publicadas en GitHub.\n\n")
            DeviceHelp.playProtectSteps().forEachIndexed { index, step ->
                append("${index + 1}. ").append(step).append('\n')
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Play Protect")
            .setMessage(text.trim())
            .setPositiveButton("Entendido", null)
            .show()
    }

    // ---------- Actualizaciones ----------

    private fun buscarActualizacion() {
        if (checking) return
        checking = true
        btnCheckUpdates.isEnabled = false
        btnCheckUpdates.text = "Comprobando…"
        txtUpdateStatus.text = "Consultando el manifiesto firmado…"

        UpdateChecker.check(this, true) { hasUpdate, info, err ->
            checking = false
            btnCheckUpdates.isEnabled = true
            btnCheckUpdates.text = "Buscar actualizaciones"
            if (isFinishing || isDestroyed) return@check

            when {
                err != null -> {
                    txtUpdateStatus.text = "No se pudo comprobar la actualización."
                    ErrorDialog.show(
                        this,
                        "No se pudo comprobar",
                        err,
                        "Entendido",
                        null,
                        null,
                        null,
                    )
                }
                hasUpdate && info != null -> {
                    txtUpdateStatus.text = "Nueva versión disponible: ${info.versionName}"
                    UpdateDialog.showAvailable(
                        this,
                        info,
                        { lanzarActualizacion(info) },
                        { UpdateChecker.postpone(this, info) },
                    )
                }
                else -> {
                    txtUpdateStatus.text = "Tienes la última versión disponible."
                    Toast.makeText(this, "Ya tienes la última versión", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun lanzarActualizacion(info: UpdateInfo) {
        if (!packageManager.canRequestPackageInstalls()) {
            L.i(TAG, "Falta permiso de instalación, abriendo Ajustes")
            pendingUpdate = info
            waitingInstallPermission = true
            txtUpdateStatus.text = "Permiso de instalación necesario para actualizar."
            UpdateDialog.showPermissionRequired(this)
            return
        }
        descargarEInstalar(info)
    }

    private fun descargarEInstalar(info: UpdateInfo) {
        if (info.apkUrl.isNullOrEmpty()) {
            txtUpdateStatus.text = "URL de descarga no disponible."
            Toast.makeText(this, "URL de descarga no disponible", Toast.LENGTH_LONG).show()
            return
        }

        txtUpdateStatus.text = "Descargando ${info.versionName}…"
        val prog = UpdateDialog.showProgress(this, info.versionName)
        UpdateDownloader.download(this, info, object : UpdateDownloader.Callback {
            override fun onProgress(percent: Int, downloaded: Long, total: Long) {
                UpdateDialog.updateProgress(prog, percent, downloaded, total)
            }

            override fun onComplete(apkFile: File) {
                runCatching { prog.dismiss() }
                txtUpdateStatus.text = "Descarga completa. Abriendo instalador…"
                UpdateDialog.installApk(this@AboutActivity, apkFile)
            }

            override fun onError(message: String?) {
                runCatching { prog.dismiss() }
                txtUpdateStatus.text = "No se pudo descargar la actualización."
                ErrorDialog.show(
                    this@AboutActivity,
                    "Error al descargar",
                    message,
                    "Reintentar",
                    Runnable { descargarEInstalar(info) },
                    "Cancelar",
                    null,
                )
            }
        })
    }

    companion object {
        private const val TAG = "About"
        private const val KEY_DEV_MODE = "developer_mode"
        private const val TAPS_TO_ENABLE = 7
        private const val TAP_TIMEOUT_MS = 5000L

        private const val REPO_URL = "https://github.com/storm2801/upr-proxy"
        private const val FAQ_URL = "https://github.com/storm2801/upr-proxy/blob/main/docs/FAQ.md"
        private const val HECTOR_URL = "https://github.com/storm2801"
        private const val MARCEL_URL = "https://github.com/m4rc3lex"
        private const val HECTOR_LINKEDIN_URL =
            "https://www.linkedin.com/in/h%C3%A9ctor-manuel-guti%C3%A9rrez-vald%C3%A9s-857139430/"
        // Perfil de Marcel pendiente de confirmar: su botón queda atenuado.
        private const val MARCEL_LINKEDIN_URL = ""
    }
}
