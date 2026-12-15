package com.upr.proxy;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class UpdateDownloader {
    private static final String TAG = "UpdateDownloader";
    private static final int TIMEOUT_MS = 15000;
    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onProgress(int percent, long bytesDownloaded, long totalBytes);
        void onComplete(File apkFile);
        void onError(String message);
    }

    public static void download(Context ctx, String apkUrl, String versionName, Callback cb) {
        final Context app = ctx.getApplicationContext();
        pool.submit(() -> {
            HttpURLConnection conn = null;
            try {
                File dir = new File(app.getCacheDir(), "updates");
                if (!dir.exists()) dir.mkdirs();

                File out = new File(dir, "UPRProxy-" + versionName + ".apk");
                if (out.exists()) out.delete();

                long total = -1;
                boolean useProxy = CampusHttp.shouldUseProxy(app);
                if (useProxy) {
                    L.i(TAG, "Descargando a través del proxy de la UPR");
                    try (CampusHttp.Response r = CampusHttp.open(app, apkUrl,
                            "application/vnd.android.package-archive",
                            TIMEOUT_MS, TIMEOUT_MS)) {
                        total = r.contentLength;
                        L.i(TAG, "Descargando " + (total / 1024 / 1024) + " MB");
                        try (InputStream in = r.stream;
                             FileOutputStream fos = new FileOutputStream(out)) {
                            copyWithProgress(in, total, fos, cb);
                        }
                    }
                } else {
                    URL url = new URL(apkUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(TIMEOUT_MS);
                    conn.setReadTimeout(TIMEOUT_MS);
                    conn.setInstanceFollowRedirects(true);
                    conn.setRequestProperty("Accept", "application/vnd.android.package-archive");

                    int code = conn.getResponseCode();
                    if (code != 200) {
                        ui.post(() -> cb.onError("HTTP " + code));
                        return;
                    }

                    total = conn.getContentLengthLong();
                    L.i(TAG, "Descargando " + (total / 1024 / 1024) + " MB");

                    try (InputStream in = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(out)) {
                        copyWithProgress(in, total, fos, cb);
                    }
                }

                // VERIFICACIÓN 1: Tamaño
                if (total > 0 && out.length() != total) {
                    out.delete();
                    ui.post(() -> cb.onError("Descarga incompleta (Tamaño incorrecto)"));
                    return;
                }
                // VERIFICACIÓN 2: Magic Bytes (Asegurar que es un APK real y no una página de error del proxy)
                try (java.io.FileInputStream fis = new java.io.FileInputStream(out)) {
                    byte[] header = new byte[4];
                    if (fis.read(header) != 4 || header[0] != 0x50 || header[1] != 0x4B || header[2] != 0x03 || header[3] != 0x04) {
                        out.delete();
                        ui.post(() -> cb.onError("El archivo está corrupto (bloqueado por la red). Intenta de nuevo o descárgalo desde el navegador."));
                        return;
                    }
                } catch (Exception e) {
                    out.delete();
                    ui.post(() -> cb.onError("Error al verificar el archivo descargado."));
                    return;
                }
                // VERIFICACIÓN 3: Firma (misma huella digital que la app instalada)
                if (!firmaCoincide(app, out)) {
                    out.delete();
                    ui.post(() -> cb.onError(
                            "El APK descargado no está firmado con la clave oficial de UPR Proxy."));
                    return;
                }

                final File fOut = out;
                ui.post(() -> cb.onComplete(fOut));

            } catch (Exception e) {
                L.e(TAG, "Error descargando APK", e);
                ui.post(() -> cb.onError(e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static void copyWithProgress(InputStream in, long total,
                                         FileOutputStream fos, Callback cb) throws Exception {
        byte[] buf = new byte[8192];
        long downloaded = 0;
        int n;
        int lastPercent = -1;
        while ((n = in.read(buf)) != -1) {
            fos.write(buf, 0, n);
            downloaded += n;
            if (total > 0) {
                int pct = (int) ((downloaded * 100) / total);
                if (pct != lastPercent) {
                    lastPercent = pct;
                    final int fpct = pct;
                    final long fdown = downloaded;
                    ui.post(() -> cb.onProgress(fpct, fdown, total));
                }
            }
        }
    }

    /**
     * Compara la huella SHA-256 de la firma del APK descargado con la de la
     * app instalada. Android exige la misma firma para poder actualizar, así
     * que comprobarlo antes evita instalar APKs de otra clave o manipulados.
     */
    private static boolean firmaCoincide(Context ctx, File apk) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Signature[] propias = firmasDe(pm, ctx.getPackageName(), null);
            Signature[] descargadas = firmasDe(pm, ctx.getPackageName(), apk.getAbsolutePath());
            if (propias == null || descargadas == null
                    || propias.length == 0 || descargadas.length == 0) {
                return false;
            }
            Set<String> oficiales = new HashSet<>();
            for (Signature s : propias) {
                oficiales.add(huella(s));
            }
            for (Signature s : descargadas) {
                if (!oficiales.contains(huella(s))) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            L.w(TAG, "No se pudo verificar la firma del APK: " + e.getMessage());
            return false;
        }
    }

    private static Signature[] firmasDe(PackageManager pm, String pkg, String apkPath) throws Exception {
        PackageInfo pi;
        int flags;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            flags = PackageManager.GET_SIGNING_CERTIFICATES;
        } else {
            flags = PackageManager.GET_SIGNATURES;
        }
        pi = apkPath == null
                ? pm.getPackageInfo(pkg, flags)
                : pm.getPackageArchiveInfo(apkPath, flags);
        if (pi == null) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return pi.signingInfo != null ? pi.signingInfo.getApkContentsSigners() : null;
        }
        return pi.signatures;
    }

    private static String huella(Signature s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] hash = md.digest(s.toByteArray());
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
