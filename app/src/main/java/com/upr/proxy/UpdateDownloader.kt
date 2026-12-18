package com.upr.proxy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

object UpdateDownloader {
    private const val TAG = "UpdateDownloader"
    private const val TIMEOUT_MS = 15000
    private val pool = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    interface Callback {
        fun onProgress(percent: Int, bytesDownloaded: Long, totalBytes: Long)
        fun onComplete(apkFile: File)
        fun onError(message: String?)
    }

    @JvmStatic
    fun download(ctx: Context, apkUrl: String, versionName: String, cb: Callback) {
        val app = ctx.applicationContext
        pool.submit {
            var conn: HttpURLConnection? = null
            try {
                val dir = File(app.cacheDir, "updates")
                if (!dir.exists()) dir.mkdirs()

                val out = File(dir, "UPRProxy-$versionName.apk")
                if (out.exists()) out.delete()

                var total: Long = -1
                val useProxy = CampusHttp.shouldUseProxy(app)
                if (useProxy) {
                    L.i(TAG, "Descargando a través del proxy de la UPR")
                    CampusHttp.open(
                        app,
                        apkUrl,
                        "application/vnd.android.package-archive",
                        TIMEOUT_MS,
                        TIMEOUT_MS
                    ).use { r ->
                        total = r.contentLength
                        L.i(TAG, "Descargando " + (total / 1024 / 1024) + " MB")
                        r.stream.use { input ->
                            FileOutputStream(out).use { fos ->
                                copyWithProgress(input, total, fos, cb)
                            }
                        }
                    }
                } else {
                    val url = URL(apkUrl)
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = TIMEOUT_MS
                        readTimeout = TIMEOUT_MS
                        instanceFollowRedirects = true
                        setRequestProperty("Accept", "application/vnd.android.package-archive")
                    }

                    val code = conn.responseCode
                    if (code != 200) {
                        ui.post { cb.onError("HTTP $code") }
                        return@submit
                    }

                    total = conn.contentLengthLong
                    L.i(TAG, "Descargando " + (total / 1024 / 1024) + " MB")

                    conn.inputStream.use { input ->
                        FileOutputStream(out).use { fos ->
                            copyWithProgress(input, total, fos, cb)
                        }
                    }
                }

                // VERIFICACIÓN 1: Tamaño
                if (total > 0 && out.length() != total) {
                    out.delete()
                    ui.post { cb.onError("Descarga incompleta (Tamaño incorrecto)") }
                    return@submit
                }
                // VERIFICACIÓN 2: Magic Bytes (Asegurar que es un APK real y no una página de error del proxy)
                try {
                    FileInputStream(out).use { fis ->
                        val header = ByteArray(4)
                        if (fis.read(header) != 4 ||
                            header[0] != 0x50.toByte() ||
                            header[1] != 0x4B.toByte() ||
                            header[2] != 0x03.toByte() ||
                            header[3] != 0x04.toByte()
                        ) {
                            out.delete()
                            ui.post { cb.onError("El archivo está corrupto (bloqueado por la red). Intenta de nuevo o descárgalo desde el navegador.") }
                            return@submit
                        }
                    }
                } catch (_: Exception) {
                    out.delete()
                    ui.post { cb.onError("Error al verificar el archivo descargado.") }
                    return@submit
                }
                // VERIFICACIÓN 3: Firma (misma huella digital que la app instalada)
                if (!firmaCoincide(app, out)) {
                    out.delete()
                    ui.post { cb.onError("El APK descargado no está firmado con la clave oficial de UPR Proxy.") }
                    return@submit
                }

                ui.post { cb.onComplete(out) }
            } catch (e: Exception) {
                L.e(TAG, "Error descargando APK", e)
                ui.post { cb.onError(e.message) }
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun copyWithProgress(
        input: InputStream,
        total: Long,
        fos: FileOutputStream,
        cb: Callback
    ) {
        val buf = ByteArray(8192)
        var downloaded = 0L
        var lastPercent = -1
        while (true) {
            val n = input.read(buf)
            if (n == -1) break
            fos.write(buf, 0, n)
            downloaded += n
            if (total > 0) {
                val pct = ((downloaded * 100) / total).toInt()
                if (pct != lastPercent) {
                    lastPercent = pct
                    val fpct = pct
                    val fdown = downloaded
                    ui.post { cb.onProgress(fpct, fdown, total) }
                }
            }
        }
    }

    /**
     * Compara la huella SHA-256 de la firma del APK descargado con la de la
     * app instalada. Android exige la misma firma para poder actualizar, así
     * que comprobarlo antes evita instalar APKs de otra clave o manipulados.
     */
    private fun firmaCoincide(ctx: Context, apk: File): Boolean {
        return try {
            val pm = ctx.packageManager
            val propias = firmasDe(pm, ctx.packageName, null)
            val descargadas = firmasDe(pm, ctx.packageName, apk.absolutePath)
            if (propias == null || descargadas == null || propias.isEmpty() || descargadas.isEmpty()) {
                return false
            }
            val oficiales = HashSet<String>()
            for (s in propias) {
                oficiales.add(huella(s))
            }
            for (s in descargadas) {
                if (!oficiales.contains(huella(s))) {
                    return false
                }
            }
            true
        } catch (e: Exception) {
            L.w(TAG, "No se pudo verificar la firma del APK: " + e.message)
            false
        }
    }

    @Throws(Exception::class)
    private fun firmasDe(pm: PackageManager, pkg: String, apkPath: String?): Array<android.content.pm.Signature>? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val pi = if (apkPath == null) {
            pm.getPackageInfo(pkg, flags)
        } else {
            pm.getPackageArchiveInfo(apkPath, flags)
        } ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pi.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            pi.signatures
        }
    }

    @Throws(Exception::class)
    private fun huella(s: android.content.pm.Signature): String {
        val md = MessageDigest.getInstance("SHA-256")
        val hash = md.digest(s.toByteArray())
        return buildString(hash.size * 2) {
            for (b in hash) append(String.format("%02x", b))
        }
    }
}
