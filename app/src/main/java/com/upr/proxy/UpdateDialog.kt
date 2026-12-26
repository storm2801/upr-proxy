package com.upr.proxy

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object UpdateDialog {

    // ---------- 1. Diálogo de nueva versión disponible ----------

    @JvmStatic
    fun showAvailable(
        ctx: AppCompatActivity,
        info: UpdateInfo,
        onUpdatePressed: Runnable,
        onPostponed: Runnable,
    ) {
        val d = Dialog(ctx).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val v = LayoutInflater.from(ctx).inflate(R.layout.dialog_update_available, null)
        d.setContentView(v)
        styleDialog(ctx, d, 0.9f)

        // `mandatory` solo cambia el texto y el énfasis: «Más tarde» sigue
        // disponible siempre y el diálogo nunca bloquea la app.
        v.findViewById<TextView>(R.id.tvTitle).text =
            if (info.mandatory) "Actualización importante" else "Actualización disponible"
        v.findViewById<TextView>(R.id.tvSubtitle).text =
            if (info.mandatory) {
                "Actualización importante: se recomienda instalar pronto. Puedes posponerla."
            } else {
                "Descarga segura: se verifica la firma oficial antes de instalar"
            }
        v.findViewById<TextView>(R.id.tvCurrentVersion).text = getCurrentVersion(ctx)
        v.findViewById<TextView>(R.id.tvNewVersion).text = info.versionName
        v.findViewById<TextView>(R.id.tvPublishDate).text = formatDate(info.publishedAt, info.apkSize)

        // La sección de novedades es opcional: si el manifiesto no trae texto,
        // se oculta completa y los botones quedan más cerca del borde inferior.
        val summary = UpdateNotes.summary(info.changelog)
        val notesHeader = v.findViewById<View>(R.id.notesHeader)
        val tvChangelog = v.findViewById<TextView>(R.id.tvChangelog)
        val tvNotesMore = v.findViewById<TextView>(R.id.tvNotesMore)
        if (summary.text.isNotEmpty()) {
            tvChangelog.text = summary.text
            tvNotesMore.visibility = if (summary.hasMore) View.VISIBLE else View.GONE
            if (summary.hasMore) {
                val openNotes = View.OnClickListener {
                    showFullNotes(ctx, info.versionName, info.changelog)
                }
                tvChangelog.setOnClickListener(openNotes)
                tvNotesMore.setOnClickListener(openNotes)
            }
        } else {
            notesHeader.visibility = View.GONE
            tvChangelog.visibility = View.GONE
        }

        var postponed = false
        fun notifyPostponed() {
            if (!postponed) {
                postponed = true
                onPostponed.run()
            }
        }

        v.findViewById<MaterialButton>(R.id.btnUpdateNow).setOnClickListener {
            postponed = true
            d.dismiss()
            onUpdatePressed.run()
        }
        v.findViewById<MaterialButton>(R.id.btnUpdateLater).setOnClickListener {
            notifyPostponed()
            d.dismiss()
        }
        d.setOnCancelListener { notifyPostponed() }
        d.setCancelable(true)
        d.setCanceledOnTouchOutside(true)
        d.show()
    }

    /**
     * Convierte "2026-10-10" o "2026-10-10T12:00:00Z" en una línea legible con
     * fecha y tamaño del APK.
     */
    private fun formatDate(iso: String?, apkSize: Long): String {
        val raw = iso?.trim().orEmpty()
        val dateText = if (raw.isEmpty()) {
            ""
        } else {
            runCatching {
                val d: Date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(raw.take(10))!!
                val out = SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale("es", "ES"))
                "Publicada el ${out.format(d)}"
            }.getOrElse { "Publicada el $raw" }
        }
        val sizeText = if (apkSize > 0) ProxyStatus.formatBytes(apkSize) else ""
        return listOf(dateText, sizeText).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /** Muestra las notas completas, ya limpias de Markdown, en un diálogo con scroll. */
    private fun showFullNotes(ctx: AppCompatActivity, versionName: String, raw: String?) {
        AlertDialog.Builder(ctx)
            .setTitle("Novedades de $versionName")
            .setMessage(UpdateNotes.full(raw))
            .setPositiveButton("Cerrar", null)
            .show()
    }

    // ---------- 2. Diálogo pidiendo permiso para instalar APKs ----------

    @JvmStatic
    fun showPermissionRequired(ctx: AppCompatActivity) {
        AlertDialog.Builder(ctx)
            .setTitle("Permiso necesario")
            .setMessage(
                "Para instalar la actualización, primero debes permitir " +
                    "que UPR Proxy instale apps desconocidas.\n\n" +
                    "Se abrirá la pantalla de Ajustes. Activa el interruptor y " +
                    "vuelve a esta app: la descarga empezará automáticamente."
            )
            .setPositiveButton("Abrir Ajustes") { _, _ -> openInstallSettings(ctx) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun openInstallSettings(ctx: AppCompatActivity) {
        val opened = runCatching {
            val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${ctx.packageName}")
            }
            ctx.startActivity(i)
        }.recoverCatching {
            ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        }.isSuccess
        if (!opened) Toast.makeText(ctx, "No se pudo abrir Ajustes", Toast.LENGTH_LONG).show()
    }

    // ---------- 3. Diálogo de descarga con progreso ----------

    @JvmStatic
    fun showProgress(ctx: AppCompatActivity, versionName: String): Dialog {
        val d = Dialog(ctx).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val v = LayoutInflater.from(ctx).inflate(R.layout.dialog_update_progress, null)
        d.setContentView(v)
        styleDialog(ctx, d, 0.85f)
        d.setCancelable(false)
        d.show()
        v.findViewById<TextView>(R.id.txtUpdateTitle).text = "Descargando $versionName"
        return d
    }

    @JvmStatic
    fun updateProgress(d: Dialog?, percent: Int, downloaded: Long, total: Long) {
        if (d == null || !d.isShowing) return
        val safePercent = percent.coerceIn(0, 100)
        d.findViewById<ProgressBar>(R.id.progressBar)?.progress = safePercent
        d.findViewById<TextView>(R.id.txtProgress)?.text = if (total > 0) {
            "$safePercent%  •  ${ProxyStatus.formatBytes(downloaded)} / ${ProxyStatus.formatBytes(total)}"
        } else {
            "$safePercent%  •  ${ProxyStatus.formatBytes(downloaded)}"
        }
    }

    // ---------- 4. Instalar el APK ----------

    @JvmStatic
    fun installApk(ctx: AppCompatActivity, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
            showPermissionRequired(ctx)
            return
        }
        runCatching {
            val apkUri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            ctx.startActivity(intent)
        }.onFailure { e ->
            L.e("UpdateDialog", "Error al abrir el instalador", e)
            Toast.makeText(
                ctx,
                "No se pudo abrir el instalador. Inténtalo de nuevo o instala el archivo desde Descargas.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun getCurrentVersion(ctx: Context): CharSequence? =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
            .getOrDefault("—")

    private fun styleDialog(ctx: AppCompatActivity, d: Dialog, widthRatio: Float) {
        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val lp = WindowManager.LayoutParams().apply {
                copyFrom(w.attributes)
                width = (ctx.resources.displayMetrics.widthPixels * widthRatio).toInt()
            }
            w.attributes = lp
        }
    }
}
