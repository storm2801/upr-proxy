package com.upr.proxy;

/** Datos del release obtenidos de la API de GitHub Releases. */
public class UpdateInfo {
    public String versionName;
    public String tagName;
    public String apkUrl;
    public long apkSize;
    public String changelog;
    public boolean mandatory;
    public String publishedAt;
    public String htmlUrl;

    /** @deprecated legacy, no usado con GitHub Releases API */
    @Deprecated public int versionCode;
}
