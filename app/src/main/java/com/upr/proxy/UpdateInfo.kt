package com.upr.proxy

/** Datos de una actualización obtenidos del manifiesto firmado. */
data class UpdateInfo(
    var versionName: String = "",
    var tagName: String = "",
    var versionCode: Long = 0,
    var apkUrl: String = "",
    var apkSize: Long = 0,
    var apkSha256: String = "",
    var apkName: String = "",
    var changelog: String = "",
    var mandatory: Boolean = false,
    var publishedAt: String = "",
    var htmlUrl: String = "",
    var signaturePrefix: String? = null,
)
