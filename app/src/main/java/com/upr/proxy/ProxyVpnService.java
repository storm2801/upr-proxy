package com.upr.proxy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.PowerManager;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import androidx.core.app.NotificationCompat;

import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

public class ProxyVpnService extends VpnService {

    private static final String TAG = "ProxyVpnService";
    private static final String CHANNEL_ID = "upr_proxy_channel";
    private static final int NOTIFICATION_ID = 1;
    private static final long TUNNEL_START_TIMEOUT_MS = 5000;

    public static final String ACTION_STATE_CHANGED = "com.upr.proxy.STATE_CHANGED";
    public static final String ACTION_STOP = "com.upr.proxy.STOP";

    private ParcelFileDescriptor vpnInterface;
    private Thread vpnThread;
    private ProxyForwarder forwarder;
    private String proxyServer = "proxy.upr.edu.cu";
    private String proxyPort = "8080";
    private String proxyUser = "";
    private String proxyPassword = "";
    private volatile boolean stopping = false;
    private volatile boolean preparingConnection = false;
    private volatile String phase = "Preparando conexión…";
    private volatile long connectionToken = 0;
    private volatile int lastStartId = -1;
    private volatile long lastPortalRetry = 0;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Object lifecycleLock = new Object();
    private Runnable notifUpdater;
    private Bitmap notificationLargeIcon;
    private PowerManager.WakeLock wakeLock;
    private ConnectivityManager.NetworkCallback networkCallback;
    private ConnectivityManager cm;

    /** IPs que NO deben pasar por el túnel VPN (evita loops con el proxy local). */
    private static final String[] EXCLUDED_ROUTES = {
            "10.2.1.80",      // proxy de la UPR (fallback directo)
            "10.2.144.1",     // DNS del sistema de la UPR
            "10.2.1.8",       // DNS alternativo de la UPR
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;

        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            L.i(TAG, "STOP solicitado por el usuario");
            ProxyStatus.desiredConnected.set(false);
            detenerTodo();
            return START_NOT_STICKY;
        }

        boolean forceStart = false;
        if (intent != null) {
            String s = intent.getStringExtra("server");
            String p = intent.getStringExtra("port");
            String u = intent.getStringExtra("user");
            String pw = intent.getStringExtra("password");
            if (s != null) proxyServer = s;
            if (p != null) proxyPort = p;
            if (u != null) proxyUser = u;
            if (pw != null) proxyPassword = pw;
            forceStart = intent.getBooleanExtra("force", false);
        }

        // Si Android reanuda el servicio con un intent nulo (START_STICKY)
        // recuperamos las credenciales guardadas; si no, la VPN arrancaría
        // sin usuario y el proxy devolvería 407.
        if (proxyUser == null || proxyUser.isEmpty()) {
            try {
                SharedPreferences prefs = SecurePrefs.get(this);
                String savedUser = prefs.getString("user", "");
                if (!savedUser.isEmpty()) {
                    proxyServer = prefs.getString("server", proxyServer);
                    proxyPort = prefs.getString("port", proxyPort);
                    proxyUser = savedUser;
                    proxyPassword = prefs.getString("password", "");
                    L.i(TAG, "Credenciales recuperadas de preferencias");
                }
            } catch (Exception e) {
                L.w(TAG, "No se pudieron recuperar las credenciales: " + e.getMessage());
            }
        }

        if (vpnInterface != null && !stopping) {
            L.i(TAG, "Servicio ya en ejecución, ignorando start repetido.");
            ProxyStatus.desiredConnected.set(true);
            broadcastState();
            return START_STICKY;
        }

        if (preparingConnection && !stopping) {
            L.i(TAG, "El servicio ya está preparando la conexión; start ignorado.");
            ProxyStatus.desiredConnected.set(true);
            broadcastState();
            return START_STICKY;
        }

        // Un start nuevo siempre reinicia el estado de parada. El apagado
        // anterior es síncrono, así que el motor y el puerto ya están libres.
        stopping = false;
        preparingConnection = true;
        final long token = ++connectionToken;
        final String host = proxyServer;
        final String portStr = proxyPort;
        final String user = proxyUser;
        final String pass = proxyPassword;
        final boolean force = forceStart;
        ProxyStatus.desiredConnected.set(true);

        createNotificationChannel();
        Notification notif = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notif);
        }

        iniciarActualizadorNotif(token);
        prepararConexion(token, host, portStr, user, pass, force);
        return START_STICKY; // Intentar que el sistema lo reviva
    }

    /**
     * Valida las credenciales y, si el portal cautivo de la UPR sigue
     * pendiente, inicia sesión automáticamente. Solo después de verificar
     * que el proxy acepta las credenciales se crea el túnel.
     */
    private void prepararConexion(long token, final String host, final String portStr,
                                  final String user, final String pass, final boolean force) {
        new Thread(() -> {
            boolean verified = false;
            String failure = null;
            try {
                if (user == null || user.trim().isEmpty() || pass == null || pass.isEmpty()) {
                    failure = "Faltan el usuario o la contraseña.";
                } else {
                    int port = 8080;
                    try { port = Integer.parseInt(portStr); } catch (Exception ignored) {}
                    if (token != connectionToken || stopping) return;

                    TestConnection.Result check = TestConnection.check(
                            host, port, user, pass, 8000, null);
                    if (token != connectionToken || stopping) return;

                    if (check.status == TestConnection.Status.AUTH_FAILED) {
                        failure = "Usuario o contraseña incorrectos.";
                    } else if (check.ok) {
                        verified = true;
                    } else if (force) {
                        // El usuario eligió conectar de todos modos tras un
                        // fallo que no fue de credenciales.
                        verified = true;
                    } else if (PortalLogin.canAttemptAutoLogin(this)) {
                        phase = "Iniciando sesión en la intranet…";
                        updateNotificationNow();
                        L.i(TAG, "Portal pendiente; iniciando sesión automática");
                        PortalLogin.Result result = PortalLogin.ensureAccess(
                                this, host, port, user, pass, 8000);
                        if (token != connectionToken || stopping) return;
                        L.i(TAG, "Login automático del portal: " + result.message);
                        if (result.ok) {
                            verified = true;
                        } else if (result.authRejected) {
                            failure = "Usuario o contraseña incorrectos.";
                        } else {
                            failure = result.message;
                        }
                    } else {
                        failure = check.message;
                    }
                }
            } catch (Throwable t) {
                L.w(TAG, "No se pudo preparar la conexión: " + t.getMessage());
                failure = "No se pudo preparar la conexión: " + t.getMessage();
            }

            if (token != connectionToken || stopping) return;
            if (!verified) {
                final String message = failure != null
                        ? failure : "No se pudo verificar el proxy.";
                ui.post(() -> {
                    if (token == connectionToken && !stopping) fallarConexion(message);
                });
                return;
            }

            phase = "Preparando conexión…";
            updateNotificationNow();
            startVpn(token, host, portStr, user, pass);
        }, "portal-preflight").start();
    }

    private void updateNotificationNow() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
        } catch (Exception ignored) {}
    }

    private int parsePort() {
        try { return Integer.parseInt(proxyPort); } catch (Exception ignored) { return 8080; }
    }

    /**
     * Si la WiFi se reconecta o la sesión diaria del portal caduca, intenta
     * renovarla en segundo plano sin tocar el túnel que ya está funcionando.
     */
    private void reauthPortalIfNeeded(String reason) {
        long now = System.currentTimeMillis();
        if (now - lastPortalRetry < 30000) return;
        lastPortalRetry = now;

        new Thread(() -> {
            try {
                if (stopping || vpnInterface == null) return;
                if (!PortalLogin.needsLogin(this)) return;

                L.i(TAG, "Sesión del portal pendiente; renovando (" + reason + ")");
                PortalLogin.Result result = PortalLogin.ensureAccess(
                        this, proxyServer, parsePort(), proxyUser, proxyPassword, 8000);
                L.i(TAG, "Renovación del portal: " + result.message);
            } catch (Throwable t) {
                L.w(TAG, "No se pudo renovar el portal: " + t.getMessage());
            }
        }, "portal-reauth").start();
    }

    private void startVpn(long token, String host, String portStr,
                          String user, String pass) {
        if (token != connectionToken || stopping) return;
        phase = "Preparando conexión…";

        try {
            Builder builder = new Builder();
            builder.setSession("UPR Proxy");
            builder.addAddress("10.0.0.2", 32);
            builder.addRoute("0.0.0.0", 0);
            builder.setMtu(1280);  // fix: MTU explícito (antes Android usaba default)

            // NOTA: se omite intencionalmente IPv6. El proxy corporativo (squid)
            // devolvía 503 Service Unavailable para CONNECT a direcciones IPv6,
            // lo que rompía el tráfico de apps como Facebook/WhatsApp que usan
            // AAAA. Al solo dar IPv4 en el túnel, el kernel fuerza IPv4 y las
            // apps caen al registro A (happy eyeballs).

            // Excluir del túnel las IPs del proxy y DNS locales:
            // Usamos rutas con prefijos específicos para garantizar que el
            // tráfico al proxy de la UPR NO pase por la interfaz VPN,
            // evitando el bucle de enrutamiento.
            // Exclusiones manejadas por addDisallowedApplication

            // Configurar DNS del sistema de la UPR dentro del túnel.
            // Con addRoute("0.0.0.0", 0) el móvil solo usa los DNS que declara
            // el Builder; sin ellos las consultas DNS se pierden y los dominios
            // no se resuelven → timeout al conectar.
            // Se usa el mapdns interno de hev (10.0.0.1) para las Fake-IP y,
            // además, los DNS reales de la UPR (no el mapdns ficticio 198.18.0.2,
            // que no resolvía nada y causaba fallos de conexión).
            try {
                builder.addDnsServer(InetAddress.getByName("10.0.0.1"));
                L.i(TAG, "DNS fake-IP interno (mapdns): 10.0.0.1");
            } catch (Exception e) {
                L.w(TAG, "No se pudo añadir el DNS interno: " + e.getMessage());
            }
            for (String dns : new String[]{"10.2.144.1", "10.2.1.8"}) {  // DNS de la UPR (modo uni)
                try {
                    builder.addDnsServer(InetAddress.getByName(dns));
                    L.i(TAG, "DNS del túnel: " + dns);
                } catch (Exception e) {
                    L.w(TAG, "No se pudo añadir DNS " + dns + ": " + e.getMessage());
                }
            }

            try { builder.addDisallowedApplication(getPackageName()); } catch (Exception ignored) {}

            ParcelFileDescriptor pfd = builder.establish();
            if (pfd == null) {
                L.e(TAG, "establish() devolvió null — la VPN no pudo crearse");
                failAsync(token, "No se pudo crear la VPN.");
                return;
            }

            ProxyForwarder f;
            synchronized (lifecycleLock) {
                if (token != connectionToken || stopping || vpnInterface != null) {
                    try { pfd.close(); } catch (IOException ignored) {}
                    return;
                }
                vpnInterface = pfd;

                if (wakeLock == null) {
                    PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "UPRProxy::VpnWakeLock");
                }
                if (!wakeLock.isHeld()) wakeLock.acquire();

                if (cm == null) cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                if (networkCallback == null && cm != null) {
                    networkCallback = new ConnectivityManager.NetworkCallback() {
                        @Override public void onAvailable(Network network) {
                            L.i(TAG, "Red disponible de nuevo.");
                            reauthPortalIfNeeded("red disponible");
                        }
                        @Override public void onLost(Network network) {
                            L.w(TAG, "Red perdida. Esperando reconexión...");
                        }
                    };
                    cm.registerDefaultNetworkCallback(networkCallback);
                }

                L.i(TAG, "✅ VPN establecida");

                f = new ProxyForwarder(getApplicationContext(), vpnInterface,
                        host, portStr, user, pass, message -> ui.post(() -> {
                            if (token == connectionToken && !stopping) {
                                failAsync(token, "La VPN se detuvo: " + message);
                            }
                        }));
                forwarder = f;
                Thread t = new Thread(f, "upr-proxy-forwarder");
                vpnThread = t;
                t.start();
            }

            // No marcar la VPN como activa hasta que el puente local esté
            // escuchando. Si el puerto 1080 sigue ocupado por una sesión
            // anterior, esto falla de forma visible en vez de fingir conexión.
            if (!f.awaitStart(TUNNEL_START_TIMEOUT_MS)) {
                if (token != connectionToken || stopping) return;
                String err = f.getStartupError();
                L.e(TAG, "No se pudo iniciar el túnel: " + err);
                failAsync(token, "No se pudo iniciar el túnel"
                        + (err != null && !err.isEmpty() ? ": " + err : "."));
                return;
            }
            synchronized (lifecycleLock) {
                if (token != connectionToken || stopping) return;
                ProxyStatus.serverHost = host;
                try { ProxyStatus.serverPort = Integer.parseInt(portStr); } catch (Exception ignored) {}
                ProxyStatus.vpnRunning.set(true);
                ProxyStatus.desiredConnected.set(true);

                updateNotificationNow();
                broadcastState();
                L.i(TAG, "VPN activa → " + host + ":" + portStr);
            }

        } catch (Throwable t) {
            L.e(TAG, "Error al iniciar VPN: " + t.getMessage());
            if (token == connectionToken && !stopping) {
                failAsync(token, "Error al iniciar la VPN: " + t.getMessage());
            }
        }
    }

    private void failAsync(long token, String message) {
        ui.post(() -> {
            if (token == connectionToken && !stopping) fallarConexion(message);
        });
    }

    private void fallarConexion(String message) {
        if (stopping) return;
        L.w(TAG, "Conexión cancelada: " + message);
        ProxyStatus.setError(message);
        detenerTodo();
    }

    private void iniciarActualizadorNotif(final long token) {
        notifUpdater = new Runnable() {
            @Override public void run() {
                if (stopping || token != connectionToken) return;
                ProxyStatus.updateSpeed();
                try {
                    NotificationManager nm =
                            (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
                } catch (Exception ignored) {}
                ui.postDelayed(this, 5000);
            }
        };
        ui.postDelayed(notifUpdater, 2000);
    }

    private void detenerTodo() {
        ProxyForwarder f;
        synchronized (lifecycleLock) {
            if (stopping) return;
            stopping = true;
            connectionToken++;
            preparingConnection = false;
            phase = "Preparando conexión…";

            if (notifUpdater != null) {
                ui.removeCallbacks(notifUpdater);
                notifUpdater = null;
            }

            L.i(TAG, "Iniciando detención ordenada…");
            ProxyStatus.vpnRunning.set(false);
            ProxyStatus.desiredConnected.set(false);
            broadcastState();

            if (wakeLock != null && wakeLock.isHeld()) { wakeLock.release(); wakeLock = null; }
            if (cm != null && networkCallback != null) {
                try { cm.unregisterNetworkCallback(networkCallback); } catch (Exception ignored) {}
                networkCallback = null;
            }

            if (vpnInterface != null) {
                try { vpnInterface.close(); } catch (IOException ignored) {}
                vpnInterface = null;
            }
            if (vpnThread != null) {
                vpnThread.interrupt();
                vpnThread = null;
            }

            f = forwarder;
            forwarder = null;
        }

        // Esperar a que el motor nativo y el puente local terminen antes de
        // dejar arrancar otra conexión. Así el puerto 1080 queda libre y un
        // stop viejo no puede tumbar un túnel nuevo.
        if (f != null) {
            f.shutdown();
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Exception ignored) {}

        int id = lastStartId;
        if (id >= 0) stopSelf(id); else stopSelf();
        L.i(TAG, "Servicio detenido");
    }

    private void broadcastState() {
        Intent i = new Intent(ACTION_STATE_CHANGED);
        i.setPackage(getPackageName());
        sendBroadcast(i);
    }

    private Notification buildNotification() {
        Intent ni = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, ni,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent disc = new Intent(this, ProxyVpnService.class);
        disc.setAction(ACTION_STOP);
        PendingIntent piDisc = PendingIntent.getService(this, 1, disc,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title = ProxyStatus.vpnRunning.get()
                ? "UPR Proxy activo" : "UPR Proxy";
        String sub;
        if (ProxyStatus.vpnRunning.get()) {
            sub = "↑ " + ProxyStatus.formatSpeedUp()
                    + "  ↓ " + ProxyStatus.formatSpeedDown()
                    + "  •  " + ProxyStatus.activeConnections.get() + " conexiones";
        } else {
            sub = phase;
        }

        if (notificationLargeIcon == null) {
            notificationLargeIcon = BitmapFactory.decodeResource(
                    getResources(), R.drawable.ic_notification_large);
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(sub)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF107530)
                .setContentIntent(pi)
                .addAction(0, "Desconectar", piDisc)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        if (notificationLargeIcon != null) {
            builder.setLargeIcon(notificationLargeIcon);
        }
        return builder.build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "UPR Proxy", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.enableLights(false);
            ch.enableVibration(false);
            NotificationManager mgr = getSystemService(NotificationManager.class);
            if (mgr != null) mgr.createNotificationChannel(ch);
        }
    }

    @Override
    public void onRevoke() {
        L.w(TAG, "VPN revocada por el sistema");
        detenerTodo();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        L.i(TAG, "onDestroy — asegurando detención");
        if (!stopping) {
            // Evita que el motor nativo quede vivo si el sistema destruye el
            // servicio sin pasar por ACTION_STOP.
            ProxyStatus.setError(null);
            detenerTodo();
        }
        super.onDestroy();
    }
}
