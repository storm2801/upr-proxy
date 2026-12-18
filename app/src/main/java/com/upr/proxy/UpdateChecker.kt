package com.upr.proxy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

object UpdateChecker {

    private const val TAG = "UpdateChecker"
    private const val API_URL =
        "https://api.github.com/repos/storm2801/upr-proxy/releases/latest"
    private const val TIMEOUT_MS = 10000
    private const val USER_AGENT = "UPRProxy-Android"

    private val pool = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    fun interface Callback {
        fun onResult(hasUpdate: Boolean, info: UpdateInfo?, errorMessage: String?)
    }

    @JvmStatic
    fun check(ctx: Context, cb: Callback) {
        val app = ctx.applicationContext
        pool.submit {
            try {
                val json = httpGet(app, API_URL)
                if (json.isNullOrEmpty()) {
                    ui.post {
                        cb.onResult(
                            false,
                            null,
                            "No se pudo obtener la información de versión"
                        )
                    }
                    return@submit
                }
                val obj = JSONObject(json)
                val huellaInstalada = getInstalledFingerprint(ctx)
                val info = parseRelease(obj, huellaInstalada)
                if (info == null || info.versionName.isEmpty()) {
                    ui.post {
                        cb.onResult(false, null, "No se encontró APK en el último release")
                    }
                    return@submit
                }
                val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
                val currentName = pi.versionName
                L.i(
                    TAG,
                    "Versión instalada: " + currentName +
                        " | Versión remota: " + info.versionName +
                        " | Firma: " + huellaInstalada
                )
                val hasUpdate = compareSemver(info.versionName, currentName) > 0
                ui.post { cb.onResult(hasUpdate, info, null) }
            } catch (e: Exception) {
                L.w(TAG, "Error consultando actualizaciones: " + e.message)
                ui.post { cb.onResult(false, null, "Error de red: " + e.message) }
            }
        }
    }

    private fun parseRelease(obj: JSONObject, installedFingerprint: String?): UpdateInfo? {
        val info = UpdateInfo()
        var tag = obj.optString("tag_name", "")
        if (tag.startsWith("v") || tag.startsWith("V")) tag = tag.substring(1)
        info.versionName = tag
        info.tagName = tag
        info.htmlUrl = obj.optString("html_url", "")
        info.publishedAt = obj.optString("published_at", "")
        info.changelog = obj.optString("body", "")
        info.mandatory = info.changelog.trim().startsWith("[MANDATORY]")

        var keyPrefix = installedFingerprint ?: ""
        if (keyPrefix.length > 8) keyPrefix = keyPrefix.substring(0, 8)
        keyPrefix = keyPrefix.lowercase()

        var matchingKeyUrl: String? = null
        var matchingKeyName: String? = null
        var matchingKeySize = 0L
        var defaultUrl: String? = null
        var defaultName: String? = null
        var defaultSize = 0L
        var fallbackUrl: String? = null
        var fallbackName: String? = null
        var fallbackSize = 0L

        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name", "")
                val lower = name.lowercase()
                if (!lower.endsWith(".apk")) continue

                val url = a.optString("browser_download_url", "")
                val size = a.optLong("size", 0L)
                if (fallbackUrl == null) {
                    fallbackUrl = url
                    fallbackName = name
                    fallbackSize = size
                }

                // Los APK alternativos llevan la huella de su firma en el
                // nombre: ...-key8e637c7c.apk. Así cada instalación descarga
                // el APK firmado con la MISMA clave que tiene instalada.
                val keyedAsset = lower.contains("-key")
                if (keyPrefix.isNotEmpty() && lower.contains("-key$keyPrefix")) {
                    matchingKeyUrl = url
                    matchingKeyName = name
                    matchingKeySize = size
                } else if (!keyedAsset && defaultUrl == null) {
                    defaultUrl = url
                    defaultName = name
                    defaultSize = size
                }
            }
        }

        when {
            matchingKeyUrl != null -> {
                info.apkUrl = matchingKeyUrl
                info.apkSize = matchingKeySize
                L.i(TAG, "APK elegido por firma: $matchingKeyName")
            }
            defaultUrl != null -> {
                info.apkUrl = defaultUrl
                info.apkSize = defaultSize
                L.i(TAG, "APK principal: $defaultName")
            }
            fallbackUrl != null -> {
                info.apkUrl = fallbackUrl
                info.apkSize = fallbackSize
                L.i(TAG, "APK de respaldo: $fallbackName")
            }
        }

        return if (info.apkUrl.isEmpty()) null else info
    }

    /** Huella SHA-256 de la firma con la que está instalada esta app. */
    private fun getInstalledFingerprint(ctx: Context): String {
        return try {
            val pm = ctx.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pi = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                pi.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                val pi = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                pi.signatures
            }
            if (signatures.isNullOrEmpty()) return ""
            val md = MessageDigest.getInstance("SHA-256")
            val hash = md.digest(signatures[0].toByteArray())
            buildString(hash.size * 2) {
                for (b in hash) append(String.format("%02x", b))
            }
        } catch (e: Exception) {
            L.w(TAG, "No se pudo obtener la firma instalada: " + e.message)
            ""
        }
    }

    @JvmStatic
    fun compareSemver(a: String?, b: String?): Int {
        val aa = a ?: ""
        val bb = b ?: ""
        val pa = aa.split(".")
        val pb = bb.split(".")
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val va = if (i < pa.size) parseIntSafe(pa[i]) else 0
            val vb = if (i < pb.size) parseIntSafe(pb[i]) else 0
            if (va != vb) return if (va > vb) 1 else -1
        }
        return 0
    }

    private fun parseIntSafe(s: String?): Int {
        val num = StringBuilder()
        val str = s.orEmpty()
        for (i in str.indices) {
            val c = str[i]
            if (Character.isDigit(c)) num.append(c) else break
        }
        if (num.isEmpty()) return 0
        return try {
            num.toString().toInt()
        } catch (_: Exception) {
            0
        }
    }

    private fun httpGet(ctx: Context, urlStr: String): String? {
        if (CampusHttp.shouldUseProxy(ctx)) {
            L.i(TAG, "Consultando actualizaciones a través del proxy de la UPR")
            CampusHttp.open(ctx, urlStr, "application/vnd.github+json", TIMEOUT_MS, TIMEOUT_MS).use { r ->
                return CampusHttp.readString(r)
            }
        }
        var conn: HttpURLConnection? = null
        try {
            val url = URL(urlStr)
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code != 200) {
                L.w(TAG, "HTTP $code")
                return null
            }
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { r ->
                var line: String?
                while (r.readLine().also { line = it } != null) {
                    sb.append(line).append('\n')
                }
            }
            return sb.toString()
        } finally {
            conn?.disconnect()
        }
    }
}
