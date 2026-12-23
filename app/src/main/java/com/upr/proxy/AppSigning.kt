package com.upr.proxy

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.io.File
import java.security.MessageDigest

/** Lectura de versión, huella SHA-256 de firma y comprobación del APK descargado. */
object AppSigning {
    private const val TAG = "AppSigning"
    private const val HEX = "0123456789abcdef"

    @JvmStatic
    fun installedVersionCode(ctx: Context): Long {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return versionCodeOf(info)
    }

    /** Huella SHA-256 en minúsculas del certificado instalado; vacía si falla. */
    @JvmStatic
    fun installedFingerprint(ctx: Context): String {
        return try {
            val certs = certificatesOf(ctx.packageManager, ctx.packageName, null)
            if (certs.isNullOrEmpty()) "" else fingerprint(certs[0])
        } catch (error: Exception) {
            L.w(TAG, "No se pudo obtener la firma instalada: ${error.message}")
            ""
        }
    }

    /**
     * Verifica que el APK descargado sea de este paquete, tenga el versionCode
     * del manifiesto firmado y esté firmado con la misma clave que la app
     * instalada. Devuelve `null` si todo coincide o un mensaje para el usuario.
     */
    @JvmStatic
    fun verifyApk(ctx: Context, apk: File, expectedVersionCode: Long): String? {
        val pm = ctx.packageManager
        val archive = try {
            pm.getPackageArchiveInfo(apk.absolutePath, signatureFlags())
        } catch (error: Exception) {
            L.w(TAG, "No se pudo leer el APK descargado: ${error.message}")
            null
        } ?: return "El archivo descargado está dañado o no es un APK válido."

        if (archive.packageName != ctx.packageName) {
            return "El APK descargado no corresponde a UPR Proxy."
        }
        if (versionCodeOf(archive) != expectedVersionCode) {
            return "La versión del APK descargado no coincide con el manifiesto."
        }

        val installed = try {
            certificatesOf(pm, ctx.packageName, null)
        } catch (error: Exception) {
            L.w(TAG, "No se pudo leer la firma instalada: ${error.message}")
            null
        }
        if (installed.isNullOrEmpty()) {
            return "No se pudo comprobar la firma de la app instalada."
        }
        val downloaded = certificatesOf(pm, ctx.packageName, apk.absolutePath)
        if (downloaded.isNullOrEmpty()) {
            return "No se pudo comprobar la firma del APK descargado."
        }
        val oficiales = installed.mapTo(HashSet()) { fingerprint(it) }
        for (signature in downloaded) {
            if (fingerprint(signature) !in oficiales) {
                return "El APK descargado no está firmado con la clave oficial de UPR Proxy."
            }
        }
        return null
    }

    private fun signatureFlags(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
    }

    private fun versionCodeOf(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun certificatesOf(
        pm: PackageManager,
        pkg: String,
        apkPath: String?,
    ): Array<Signature>? {
        val flags = signatureFlags()
        val info = if (apkPath == null) {
            pm.getPackageInfo(pkg, flags)
        } else {
            pm.getPackageArchiveInfo(apkPath, flags)
        } ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
    }

    private fun fingerprint(signature: Signature): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
        val out = CharArray(digest.size * 2)
        for (index in digest.indices) {
            val value = digest[index].toInt() and 0xFF
            out[index * 2] = HEX[value ushr 4]
            out[index * 2 + 1] = HEX[value and 0x0F]
        }
        return String(out)
    }
}
