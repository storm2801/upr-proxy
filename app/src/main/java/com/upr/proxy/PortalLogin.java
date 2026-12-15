package com.upr.proxy;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Inicia sesión automáticamente en el portal cautivo de la UPR.
 *
 * El portal usa pfSense y acepta un POST con los campos auth_user/auth_pass.
 * Una vez autenticado, el dispositivo (por IP/MAC) obtiene acceso a internet
 * durante el resto del día, por lo que no hace falta repetirlo en cada
 * conexión. Solo se intenta cuando la WiFi parece ser la de la UPR y la red
 * todavía no está validada por Android.
 */
public final class PortalLogin {

    private static final String TAG = "PortalLogin";
    private static final String PORTAL_HOST = "upr-wifi.upr.edu.cu";
    private static final String PORTAL_URL =
            "https://upr-wifi.upr.edu.cu:8003/index.php?zone=upr_wifi";
    private static final String PORTAL_ZONE = "upr_wifi";
    private static final String REDIR_URL = "http://intranet.upr.edu.cu/";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36";

    private static final int POST_CONNECT_TIMEOUT_MS = 5000;
    private static final int POST_READ_TIMEOUT_MS = 6000;
    private static final int PROBE_TIMEOUT_MS = 2500;

    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean running = new AtomicBoolean(false);

    private static volatile SSLSocketFactory trustFactory;

    private PortalLogin() {}

    public interface Callback {
        void onResult(Result result);
    }

    public static final class Result {
        public final boolean ok;
        public final String message;
        /** True cuando el portal rechazó explícitamente usuario o contraseña. */
        public final boolean authRejected;

        Result(boolean ok, String message) {
            this(ok, message, false);
        }

        Result(boolean ok, String message, boolean authRejected) {
            this.ok = ok;
            this.message = message;
            this.authRejected = authRejected;
        }
    }

    // ---------------------------------------------------------------- estado

    /** ¿La WiFi actual parece la red de la UPR? (direcciones/DNS 10.2.x.x). */
    public static boolean isOnUprNetwork(Context ctx) {
        ConnectivityManager cm = connectivity(ctx);
        if (cm == null) return false;
        Network wifi = wifiNetwork(cm);
        if (wifi == null) return false;
        return isUprNetwork(cm, wifi);
    }

    /** ¿Android ya validó la red (no hay portal pendiente)? */
    public static boolean isNetworkValidated(Context ctx) {
        ConnectivityManager cm = connectivity(ctx);
        if (cm == null) return false;
        Network wifi = wifiNetwork(cm);
        if (wifi == null) return false;
        return isValidated(cm, wifi);
    }

    /** Solo intentamos el login si estamos en la UPR y el portal sigue pendiente. */
    public static boolean canAttemptAutoLogin(Context ctx) {
        return isOnUprNetwork(ctx) && !isNetworkValidated(ctx);
    }

    public static boolean needsLogin(Context ctx) {
        return canAttemptAutoLogin(ctx);
    }

    public static boolean proxyReachable(String host, int port, String user, String pass) {
        return TestConnection.probe(host, port, user, pass, PROBE_TIMEOUT_MS);
    }

    // ---------------------------------------------------------------- login

    /**
     * Intenta autenticar el portal. Bloquea el hilo actual, así que debe
     * llamarse desde un hilo de trabajo.
     *
     * @param verifyTimeoutMs cuánto esperar a que el portal confirme la sesión.
     */
    public static synchronized Result ensureAccess(Context ctx, String host, int port,
                                                  String user, String pass, long verifyTimeoutMs) {
        if (user == null || user.trim().isEmpty() || pass == null) {
            return new Result(false, "Faltan el usuario o la contraseña.");
        }

        ConnectivityManager cm = connectivity(ctx);
        if (cm == null) {
            return new Result(false, "No se pudo consultar el estado de la red.");
        }

        Network wifi = wifiNetwork(cm);
        if (wifi == null) {
            return new Result(false, "No hay una WiFi conectada.");
        }
        if (!isUprNetwork(cm, wifi)) {
            return new Result(false, "No estás conectado a la WiFi de la UPR.");
        }

        // Si el proxy ya responde, no hace falta tocar el portal. Esto evita
        // iniciar sesión de más cuando Android todavía no marcó la red como
        // validada pero el acceso ya está concedido.
        TestConnection.Result pre = TestConnection.check(
                host, port, user, pass, PROBE_TIMEOUT_MS, wifi);
        if (pre.status == TestConnection.Status.AUTH_FAILED) {
            L.i(TAG, "El proxy rechazó las credenciales (407)");
            return new Result(false,
                    "El proxy rechazó el usuario o la contraseña.", true);
        }
        if (pre.ok) {
            L.i(TAG, "El proxy ya responde; no se necesita login del portal");
            return new Result(true, "El acceso a internet ya está activo.");
        }
        if (isValidated(cm, wifi)) {
            L.i(TAG, "Red validada pero el proxy no responde: " + pre.message);
            return new Result(false,
                    "La red tiene acceso, pero el proxy no respondió: " + pre.message);
        }

        PostResult post = postLogin(wifi, user, pass);
        if (!post.ok) {
            return new Result(false, post.detail, post.authRejected);
        }

        long deadline = SystemClock.elapsedRealtime() + Math.max(3000, verifyTimeoutMs);
        while (SystemClock.elapsedRealtime() < deadline) {
            TestConnection.Result check = TestConnection.check(
                    host, port, user, pass, PROBE_TIMEOUT_MS, wifi);
            if (check.status == TestConnection.Status.AUTH_FAILED) {
                L.i(TAG, "Credenciales rechazadas por el proxy tras el login del portal");
                return new Result(false,
                        "El portal rechazó el usuario o la contraseña.", true);
            }
            if (check.ok) {
                L.i(TAG, "Portal autenticado (proxy accesible)");
                return new Result(true, "Sesión de intranet iniciada.");
            }
            try {
                Thread.sleep(700);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        return new Result(false,
                "El portal no confirmó la sesión. Abre la intranet e inicia sesión manualmente.");
    }

    /** Versión asíncrona: el callback siempre se entrega en el hilo principal. */
    public static void loginAsync(Context ctx, String host, int port,
                                  String user, String pass, Callback cb) {
        if (!running.compareAndSet(false, true)) {
            ui.post(() -> cb.onResult(new Result(false, "Ya hay un inicio de sesión en curso.")));
            return;
        }

        final Context app = ctx.getApplicationContext();
        pool.submit(() -> {
            Result result;
            try {
                result = ensureAccess(app, host, port, user, pass, 15000);
            } catch (Throwable t) {
                L.e(TAG, "Error en login del portal", t);
                result = new Result(false, "Error al iniciar sesión: " + t.getMessage());
            } finally {
                running.set(false);
            }

            final Result fResult = result;
            ui.post(() -> cb.onResult(fResult));
        });
    }

    // ---------------------------------------------------------------- HTTP

    private static PostResult postLogin(Network network, String user, String pass) {
        HttpsURLConnection conn = null;
        try {
            URL url = new URL(PORTAL_URL);
            conn = (HttpsURLConnection) network.openConnection(url);
            SSLSocketFactory factory = trustFactory();
            if (factory != null) conn.setSSLSocketFactory(factory);
            conn.setHostnameVerifier(uprHostVerifier());

            conn.setConnectTimeout(POST_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(POST_READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            conn.setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8");
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("Referer", PORTAL_URL);
            conn.setRequestProperty("Connection", "close");

            String body = "auth_user=" + urlEncode(user)
                    + "&auth_pass=" + urlEncode(pass)
                    + "&zone=" + urlEncode(PORTAL_ZONE)
                    + "&redirurl=" + urlEncode(REDIR_URL)
                    + "&accept=Continue";
            byte[] bodyBytes = body.getBytes("UTF-8");
            conn.setFixedLengthStreamingMode(bodyBytes.length);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(bodyBytes);
                os.flush();
            }

            int code = conn.getResponseCode();
            String response = readBody(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            L.i(TAG, "POST portal → HTTP " + code
                    + (response.isEmpty() ? "" : " (" + response.length() + " bytes)"));

            if (code >= 400) {
                return new PostResult(false, "El portal respondió con un error HTTP " + code + ".");
            }

            String lower = response.toLowerCase(Locale.US);
            String lowerUser = user.toLowerCase(Locale.US);
            boolean formAgain = lower.contains("name=\"auth_user\"")
                    || lower.contains("name='auth_user'")
                    || lower.contains("id=\"auth_user\"");
            boolean errorText = lower.contains("invalid")
                    || lower.contains("incorrect")
                    || lower.contains("denied")
                    || lower.contains("authentication failed")
                    || lower.contains("login failed")
                    || lower.contains("usuario o contraseña")
                    || lower.contains("usuario o contrasena")
                    || lower.contains("autenticación fallida")
                    || lower.contains("autenticacion fallida")
                    || lower.contains("contraseña incorrecta")
                    || lower.contains("contrasena incorrecta")
                    || lower.contains("usuario incorrecto");
            if (formAgain && errorText) {
                return new PostResult(false,
                        "El portal rechazó el usuario o la contraseña.", true);
            }

            // Algunos portales devuelven la página de login al fallar sin un
            // texto claro. Si el formulario vuelve y no hubo redirección,
            // seguimos adelante: la verificación con el proxy decide.
            if (formAgain && code == HttpURLConnection.HTTP_OK && lower.contains(lowerUser)) {
                L.w(TAG, "El portal devolvió el formulario; se verificará con el proxy");
            }

            return new PostResult(true, "Petición de login enviada.");
        } catch (Exception e) {
            L.w(TAG, "No se pudo enviar el login al portal: " + e.getMessage());
            return new PostResult(false,
                    "No se pudo contactar el portal de la UPR: " + e.getMessage());
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Exception ignored) {}
            }
        }
    }

    private static String readBody(InputStream in) {
        if (in == null) return "";
        try (InputStream is = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = is.read(buf)) != -1 && total < 65536) {
                out.write(buf, 0, n);
                total += n;
            }
            return new String(out.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static SSLSocketFactory trustFactory() {
        SSLSocketFactory f = trustFactory;
        if (f != null) return f;
        try {
            TrustManager[] managers = new TrustManager[]{new X509TrustManager() {
                @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
                @Override public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }};
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, managers, new SecureRandom());
            f = context.getSocketFactory();
            trustFactory = f;
            return f;
        } catch (Exception e) {
            L.w(TAG, "No se pudo preparar TLS: " + e.getMessage());
            return null;
        }
    }

    /**
     * El portal usa un certificado que Android no valida por defecto, igual
     * que el WebView. Aceptamos solo hosts del dominio upr.edu.cu.
     */
    private static HostnameVerifier uprHostVerifier() {
        return (hostname, session) -> {
            if (hostname == null) return false;
            String h = hostname.toLowerCase(Locale.US);
            return h.equals(PORTAL_HOST) || h.endsWith(".upr.edu.cu");
        };
    }

    private static final class PostResult {
        final boolean ok;
        final String detail;
        final boolean authRejected;

        PostResult(boolean ok, String detail) {
            this(ok, detail, false);
        }

        PostResult(boolean ok, String detail, boolean authRejected) {
            this.ok = ok;
            this.detail = detail;
            this.authRejected = authRejected;
        }
    }

    // ---------------------------------------------------------------- red

    private static ConnectivityManager connectivity(Context ctx) {
        return (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    private static Network wifiNetwork(ConnectivityManager cm) {
        Network fallback = null;
        try {
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    continue;
                }
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    return network;
                }
                if (fallback == null) fallback = network;
            }
        } catch (Exception e) {
            L.w(TAG, "No se pudieron listar las redes: " + e.getMessage());
        }
        return fallback;
    }

    private static boolean isValidated(ConnectivityManager cm, Network wifi) {
        NetworkCapabilities caps = cm.getNetworkCapabilities(wifi);
        return caps != null
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    private static boolean isUprNetwork(ConnectivityManager cm, Network wifi) {
        LinkProperties lp = cm.getLinkProperties(wifi);
        if (lp == null) return false;

        for (LinkAddress address : lp.getLinkAddresses()) {
            if (isUprIp(address.getAddress())) return true;
        }
        for (InetAddress dns : lp.getDnsServers()) {
            if (isUprIp(dns)) return true;
        }
        return false;
    }

    /** La red de la UPR usa 10.2.0.0/16 (proxy, DNS y clientes). */
    private static boolean isUprIp(InetAddress address) {
        if (address == null) return false;
        byte[] raw = address.getAddress();
        return raw != null && raw.length == 4
                && (raw[0] & 0xFF) == 10
                && (raw[1] & 0xFF) == 2;
    }
}
