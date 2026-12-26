package com.upr.proxy

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Descarga un APK descrito por un manifiesto firmado.
 *
 * Usa un archivo `.part` reanudable con `Range`, reintenta fallos de red con
 * espera creciente y solo entrega el archivo final tras comprobar tamaño,
 * SHA-256, `versionCode` y firma del APK.
 */
object UpdateDownloader {
    private const val TAG = "UpdateDownloader"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_SIZE = 16 * 1024
    private const val APK_MIME = "application/vnd.android.package-archive"
    private const val HEX = "0123456789abcdef"
    private val pool = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    interface Callback {
        fun onProgress(percent: Int, bytesDownloaded: Long, totalBytes: Long)
        fun onComplete(apkFile: File)
        fun onError(message: String?)
    }

    private class VerificationException(message: String) : Exception(message)

    @JvmStatic
    fun download(ctx: Context, info: UpdateInfo, cb: Callback) {
        val app = ctx.applicationContext
        pool.submit {
            try {
                val apk = downloadBlocking(app, info, cb)
                ui.post { cb.onComplete(apk) }
            } catch (error: Exception) {
                L.w(TAG, "Descarga fallida: ${error.message}")
                ui.post { cb.onError(error.message ?: "No se pudo descargar la actualización") }
            }
        }
    }

    private fun downloadBlocking(app: Context, info: UpdateInfo, cb: Callback): File {
        if (info.apkSize <= 0 || info.apkSha256.length != 64) {
            throw VerificationException("Los datos de la actualización no son válidos.")
        }
        val dir = File(app.cacheDir, "updates")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("No se pudo preparar la carpeta de descargas.")
        }
        if (!dir.isDirectory) {
            throw IOException("No se pudo preparar la carpeta de descargas.")
        }

        val baseName = "UPRProxy-${info.versionName}.apk"
        val finalFile = File(dir, baseName)
        val partFile = File(dir, "$baseName.part")
        cleanupOldFiles(dir, baseName)

        var lastError: Exception? = null
        for (attempt in 1..UpdateDownloadPolicy.MAX_ATTEMPTS) {
            try {
                if (!partFile.isFile || partFile.length() != info.apkSize) {
                    downloadAttempt(app, info, partFile, cb)
                }
                return finalizeDownload(app, info, partFile, finalFile)
            } catch (error: VerificationException) {
                partFile.delete()
                finalFile.delete()
                throw error
            } catch (error: UpdateNetwork.HttpStatusException) {
                if (error.statusCode == 416) {
                    partFile.delete()
                } else if (!UpdateDownloadPolicy.isRetryableHttp(error.statusCode)) {
                    partFile.delete()
                    throw error
                }
                if (attempt == UpdateDownloadPolicy.MAX_ATTEMPTS) throw error
                lastError = error
            } catch (error: UpdateNetwork.NonRetryableException) {
                throw error
            } catch (error: IOException) {
                if (attempt == UpdateDownloadPolicy.MAX_ATTEMPTS) throw error
                lastError = error
            } catch (error: Exception) {
                throw error
            }
            if (attempt < UpdateDownloadPolicy.MAX_ATTEMPTS) {
                L.i(
                    TAG,
                    "Reintentando descarga (${attempt + 1}/${UpdateDownloadPolicy.MAX_ATTEMPTS}): ${lastError?.message}",
                )
                sleepBackoff(attempt)
            }
        }
        throw lastError ?: IOException("No se pudo descargar la actualización.")
    }

    private fun downloadAttempt(
        app: Context,
        info: UpdateInfo,
        partFile: File,
        cb: Callback,
    ) {
        val expected = info.apkSize
        var existing = if (partFile.isFile) partFile.length() else 0L
        if (existing > expected) {
            partFile.delete()
            existing = 0L
        }
        if (existing == expected && existing > 0) return

        val rangeStart = if (existing > 0) existing else -1L
        UpdateNetwork.open(
            app,
            info.apkUrl,
            APK_MIME,
            CONNECT_TIMEOUT_MS,
            READ_TIMEOUT_MS,
            rangeStart,
        ).use { response ->
            val plan = UpdateDownloadPolicy.planResponse(
                statusCode = response.statusCode,
                existingBytes = existing,
                expectedTotal = expected,
                contentLength = response.contentLength,
            )
            val ready = when (plan) {
                is UpdateDownloadPolicy.ResponsePlan.Invalid -> {
                    if (plan.deletePartial) partFile.delete()
                    throw IOException(plan.message)
                }
                is UpdateDownloadPolicy.ResponsePlan.Proceed -> plan
            }

            var downloaded = ready.startOffset
            var lastPercent = -1
            if (ready.startOffset > 0) {
                val initialPercent = UpdateDownloadPolicy.progressPercent(
                    ready.startOffset,
                    expected,
                )
                lastPercent = initialPercent
                ui.post { cb.onProgress(initialPercent, ready.startOffset, expected) }
            }
            FileOutputStream(partFile, ready.append).use { output ->
                response.stream.use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        downloaded += read
                        if (downloaded > expected) {
                            partFile.delete()
                            throw IOException("La descarga supera el tamaño del manifiesto.")
                        }
                        output.write(buffer, 0, read)
                        val percent = UpdateDownloadPolicy.progressPercent(downloaded, expected)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            ui.post { cb.onProgress(percent, downloaded, expected) }
                        }
                    }
                    output.flush()
                }
            }
            if (!UpdateDownloadPolicy.isComplete(downloaded, expected)) {
                throw IOException("La descarga se interrumpió antes de completarse.")
            }
        }
    }

    private fun finalizeDownload(
        app: Context,
        info: UpdateInfo,
        partFile: File,
        finalFile: File,
    ): File {
        if (!partFile.isFile || partFile.length() != info.apkSize) {
            throw VerificationException("La descarga está incompleta.")
        }
        val actualHash = sha256Hex(partFile)
        if (!actualHash.equals(info.apkSha256, ignoreCase = true)) {
            L.w(TAG, "SHA-256 descargado no coincide: $actualHash")
            throw VerificationException("El APK descargado no coincide con el manifiesto firmado.")
        }
        if (finalFile.exists() && !finalFile.delete()) {
            throw IOException("No se pudo reemplazar el APK anterior.")
        }
        if (!partFile.renameTo(finalFile)) {
            try {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            } catch (error: Exception) {
                finalFile.delete()
                throw IOException("No se pudo preparar el APK descargado.", error)
            }
        }
        val signingError = AppSigning.verifyApk(app, finalFile, info.versionCode)
        if (signingError != null) {
            finalFile.delete()
            throw VerificationException(signingError)
        }
        L.i(TAG, "APK verificado: ${info.apkName} (${info.versionName}, ${info.versionCode})")
        return finalFile
    }

    private fun cleanupOldFiles(dir: File, baseName: String) {
        val keepPart = "$baseName.part"
        for (file in dir.listFiles() ?: return) {
            if (!file.isFile) continue
            val name = file.name
            if (name == baseName || name == keepPart) continue
            if (name.endsWith(".apk") || name.endsWith(".apk.part")) {
                file.delete()
            }
        }
    }

    private fun sleepBackoff(attempt: Int) {
        val delayMs = UpdateDownloadPolicy.backoffDelayMs(attempt)
        try {
            Thread.sleep(delayMs)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Descarga interrumpida.")
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        val bytes = digest.digest()
        val out = CharArray(bytes.size * 2)
        for (index in bytes.indices) {
            val value = bytes[index].toInt() and 0xFF
            out[index * 2] = HEX[value ushr 4]
            out[index * 2 + 1] = HEX[value and 0x0F]
        }
        return String(out)
    }
}
