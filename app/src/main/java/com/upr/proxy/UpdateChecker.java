package com.upr.proxy;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class UpdateChecker {

    private static final String TAG = "UpdateChecker";
    private static final String API_URL =
            "https://api.github.com/repos/storm2801/upr-proxy/releases/latest";
    private static final int TIMEOUT_MS = 10000;
    private static final String USER_AGENT = "UPRProxy-Android";

    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onResult(boolean hasUpdate, UpdateInfo info, String errorMessage);
    }

    public static void check(Context ctx, Callback cb) {
        final Context app = ctx.getApplicationContext();
        pool.submit(() -> {
            try {
                String json = httpGet(app, API_URL);
                if (json == null || json.isEmpty()) {
                    ui.post(() -> cb.onResult(false, null,
                            "No se pudo obtener la información de versión"));
                    return;
                }
                JSONObject obj = new JSONObject(json);
                String huellaInstalada = getInstalledFingerprint(ctx);
                UpdateInfo info = parseRelease(obj, huellaInstalada);
                if (info == null || info.versionName.isEmpty()) {
                    ui.post(() -> cb.onResult(false, null,
                            "No se encontró APK en el último release"));
                    return;
                }
                PackageInfo pi = ctx.getPackageManager()
                        .getPackageInfo(ctx.getPackageName(), 0);
                String currentName = pi.versionName;
                L.i(TAG, "Versión instalada: " + currentName
                        + " | Versión remota: " + info.versionName
                        + " | Firma: " + huellaInstalada);
                boolean hasUpdate = compareSemver(info.versionName, currentName) > 0;
                final UpdateInfo fInfo = info;
                ui.post(() -> cb.onResult(hasUpdate, fInfo, null));
            } catch (Exception e) {
                L.w(TAG, "Error consultando actualizaciones: " + e.getMessage());
                ui.post(() -> cb.onResult(false, null,
                        "Error de red: " + e.getMessage()));
            }
        });
    }

    private static UpdateInfo parseRelease(JSONObject obj, String installedFingerprint) throws Exception {
        UpdateInfo info = new UpdateInfo();
        String tag = obj.optString("tag_name", "");
        if (tag.startsWith("v") || tag.startsWith("V")) tag = tag.substring(1);
        info.versionName = tag;
        info.tagName = tag;
        info.htmlUrl = obj.optString("html_url", "");
        info.publishedAt = obj.optString("published_at", "");
        info.changelog = obj.optString("body", "");
        info.mandatory = info.changelog.trim().startsWith("[MANDATORY]");

        String keyPrefix = installedFingerprint == null ? "" : installedFingerprint;
        if (keyPrefix.length() > 8) keyPrefix = keyPrefix.substring(0, 8);
        keyPrefix = keyPrefix.toLowerCase();

        String matchingKeyUrl = null, matchingKeyName = null;
        long matchingKeySize = 0;
        String defaultUrl = null, defaultName = null;
        long defaultSize = 0;
        String fallbackUrl = null, fallbackName = null;
        long fallbackSize = 0;

        JSONArray assets = obj.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String name = a.optString("name", "");
                String lower = name.toLowerCase();
                if (!lower.endsWith(".apk")) continue;

                String url = a.optString("browser_download_url", "");
                long size = a.optLong("size", 0);
                if (fallbackUrl == null) {
                    fallbackUrl = url; fallbackName = name; fallbackSize = size;
                }

                // Los APK alternativos llevan la huella de su firma en el
                // nombre: ...-key8e637c7c.apk. Así cada instalación descarga
                // el APK firmado con la MISMA clave que tiene instalada.
                boolean keyedAsset = lower.contains("-key");
                if (!keyPrefix.isEmpty() && lower.contains("-key" + keyPrefix)) {
                    matchingKeyUrl = url; matchingKeyName = name; matchingKeySize = size;
                } else if (!keyedAsset && defaultUrl == null) {
                    defaultUrl = url; defaultName = name; defaultSize = size;
                }
            }
        }

        if (matchingKeyUrl != null) {
            info.apkUrl = matchingKeyUrl;
            info.apkSize = matchingKeySize;
            L.i(TAG, "APK elegido por firma: " + matchingKeyName);
        } else if (defaultUrl != null) {
            info.apkUrl = defaultUrl;
            info.apkSize = defaultSize;
            L.i(TAG, "APK principal: " + defaultName);
        } else if (fallbackUrl != null) {
            info.apkUrl = fallbackUrl;
            info.apkSize = fallbackSize;
            L.i(TAG, "APK de respaldo: " + fallbackName);
        }

        return info.apkUrl == null || info.apkUrl.isEmpty() ? null : info;
    }

    /** Huella SHA-256 de la firma con la que está instalada esta app. */
    private static String getInstalledFingerprint(Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(),
                        PackageManager.GET_SIGNING_CERTIFICATES);
                signatures = pi.signingInfo != null
                        ? pi.signingInfo.getApkContentsSigners() : null;
            } else {
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(),
                        PackageManager.GET_SIGNATURES);
                signatures = pi.signatures;
            }
            if (signatures == null || signatures.length == 0) return "";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(signatures[0].toByteArray());
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            L.w(TAG, "No se pudo obtener la firma instalada: " + e.getMessage());
            return "";
        }
    }

    static int compareSemver(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (va != vb) return va > vb ? 1 : -1;
        }
        return 0;
    }

    private static int parseIntSafe(String s) {
        StringBuilder num = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) num.append(c); else break;
        }
        if (num.length() == 0) return 0;
        try { return Integer.parseInt(num.toString()); }
        catch (Exception e) { return 0; }
    }

    private static String httpGet(Context ctx, String urlStr) throws Exception {
        if (CampusHttp.shouldUseProxy(ctx)) {
            L.i(TAG, "Consultando actualizaciones a través del proxy de la UPR");
            try (CampusHttp.Response r = CampusHttp.open(ctx, urlStr,
                    "application/vnd.github+json", TIMEOUT_MS, TIMEOUT_MS)) {
                return CampusHttp.readString(r);
            }
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            int code = conn.getResponseCode();
            if (code != 200) { L.w(TAG, "HTTP " + code); return null; }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
