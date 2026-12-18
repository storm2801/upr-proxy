package com.upr.proxy

/** Datos del release obtenidos de la API de GitHub Releases. */
data class UpdateInfo(
    var versionName: String = "",
    var tagName: String = "",
    var apkUrl: String = "",
    var apkSize: Long = 0,
    var changelog: String = "",
    var mandatory: Boolean = false,
    var publishedAt: String = "",
    var htmlUrl: String = "",
    /** @deprecated legacy, no usado con GitHub Releases API */
    @Deprecated("legacy, no usado con GitHub Releases API")
    var versionCode: Int = 0,
)
