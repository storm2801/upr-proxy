package com.upr.proxy;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.VpnService;
import android.net.Uri;
import android.provider.Settings;
import android.net.LinkProperties;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.content.ContextCompat;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS = "upr_proxy";
    private static final String KEY_DEV_MODE = "developer_mode";
    private static final int TAPS_TO_ENABLE = 7;
    private static final long TAP_TIMEOUT_MS = 5000;
    private static final long UI_REFRESH_MS = 1000;

    private EditText editUser, editPassword;
    private String serverHost = "proxy.upr.edu.cu";
    private String serverPort = "8080";
    private Button btnToggle, btnTest;
    private android.widget.ProgressBar spinnerToggle;
    private com.upr.proxy.SparklineView sparkline;
    private TextView txtStatusTitle, txtStatusServer, txtStatusConnections,
                     txtStatusBytes, txtStatusSpeed, txtStatusUptime, txtVersion;
    private android.view.View statusDot;

    private SharedPreferences prefs;
    private boolean isConnected = false;

    /** Evita que varios toques seguidos lancen conexiones/desconexiones en paralelo. */
    private boolean transitionInProgress = false;
    private boolean transitionTargetConnected = false;
    /** True mientras se está autenticando el portal cautivo antes de la VPN. */
    private boolean intranetPhase = false;
    private Runnable transitionTimeout;
    /** Conectar incluye el login del portal cautivo, que puede tardar más. */
    private static final long TRANSITION_TIMEOUT_CONNECT_MS = 40000;
    private static final long TRANSITION_TIMEOUT_DISCONNECT_MS = 20000;

    private int tapCount = 0;
    private long firstTapTime = 0;

    // ---------- Estado del flujo de actualización ----------
    private UpdateInfo pendingUpdate = null;
    private boolean waitingInstallPermission = false;
    private boolean hasResumedOnce = false;
    /** True solo si el usuario eligió «Conectar de todos modos». */
    private boolean vpnStartForce = false;

    // Toast rápido que se cancela solo para no encolarse
    private Toast currentToast;
    private final Runnable dismissToast = () -> {
        if (currentToast != null) {
            currentToast.cancel();
            currentToast = null;
        }
    };

    private void quickToast(String msg) {
        ui.removeCallbacks(dismissToast);
        if (currentToast != null) currentToast.cancel();
        currentToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT);
        currentToast.show();
        ui.postDelayed(dismissToast, 900);
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            refreshStatus();
            ui.postDelayed(this, UI_REFRESH_MS);
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            syncWithService();
        }
    };

    private ConnectivityManager.NetworkCallback netCallback;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                L.i("MainActivity", "Permiso notificaciones: " + granted);
            });

    private final ActivityResultLauncher<Intent> vpnLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    startVpnService(vpnStartForce);
                } else {
                    vpnStartForce = false;
                    ProxyStatus.desiredConnected.set(false);
                    cancelTransition();
                    Toast.makeText(this, "Permiso VPN denegado", Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        // FLAG_SECURE eliminado: se permiten capturas de pantalla
        setContentView(R.layout.activity_main);

        editUser = findViewById(R.id.editUser);
        editPassword = findViewById(R.id.editPassword);
        btnToggle = findViewById(R.id.btnToggle);
        spinnerToggle = findViewById(R.id.spinnerToggle);
        sparkline = findViewById(R.id.sparkline);
        btnTest = findViewById(R.id.btnTest);
        txtStatusTitle = findViewById(R.id.txtStatusTitle);
        txtStatusServer = findViewById(R.id.txtStatusServer);
        txtStatusConnections = findViewById(R.id.txtStatusConnections);
        txtStatusBytes = findViewById(R.id.txtStatusBytes);
        txtStatusSpeed = findViewById(R.id.txtStatusSpeed);
        txtStatusUptime = findViewById(R.id.txtStatusUptime);
        txtVersion = findViewById(R.id.txtVersion);
        statusDot = findViewById(R.id.statusDot);

        prefs = SecurePrefs.get(this);
        SecurePrefs.migrateIfNeeded(this);

        // ¿Primera vez? Mostrar onboarding
        if (!prefs.getBoolean("onboarding_done", false)) {
            startActivity(new Intent(this, OnboardingActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
            return;
        }

        mostrarVersion();
        configurarTapEnVersion();
        loadPrefs();

        btnToggle.setOnClickListener(v -> toggleConnection());
        btnTest.setOnClickListener(v -> probarConexion());

        // Abrir portal de autenticación UPR en el navegador externo
        findViewById(R.id.btnOpenIntranet).setOnClickListener(v -> abrirPortalUpr());

        syncWithService();
        registrarMonitorRed();

        // Pedir permiso de notificaciones (Android 13+)
        pedirPermisoNotificaciones();

        // Chequeo de actualizaciones al abrir la app
        comprobarActualizacionAlAbrir();
    }

    // ---------- Permisos ----------

    private void pedirPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(
                        android.Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    /**
     * Verifica si el WiFi actual tiene un proxy HTTP configurado.
     * Si lo tiene, activar la VPN crea un "doble proxy" que rompe todo.
     * @return true si hay proxy configurado en el WiFi.
     */
    private boolean wifiTieneProxyConfigurado() {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network active = cm.getActiveNetwork();
            if (active == null) return false;
            LinkProperties lp = cm.getLinkProperties(active);
            if (lp == null) return false;
            return lp.getHttpProxy() != null;
        } catch (Exception e) {
            L.w("MainActivity", "Error comprobando proxy WiFi: " + e.getMessage());
            return false;
        }
    }

    // ---------- Chequeo de actualización al abrir la app ----------

    private void comprobarActualizacionAlAbrir() {
        UpdateChecker.check(this, (hasUpdate, info, err) -> {
            // Si no hay error y hay nueva versión → diálogo bonito
            if (err == null && hasUpdate && info != null) {
                UpdateDialog.showAvailable(MainActivity.this, info,
                        () -> lanzarActualizacion(info));
            }
            // Si no hay update o hay error → silencio total
        });
    }

    /**
     * Flujo correcto: permiso → descarga → instalación.
     */
    private void lanzarActualizacion(UpdateInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!getPackageManager().canRequestPackageInstalls()) {
                L.i("MainActivity", "Falta permiso de instalación, abriendo Ajustes");
                pendingUpdate = info;
                waitingInstallPermission = true;
                UpdateDialog.showPermissionRequired(this);
                return;
            }
        }
        descargarEInstalar(info);
    }

    private void descargarEInstalar(UpdateInfo info) {
        if (info.apkUrl == null || info.apkUrl.isEmpty()) {
            Toast.makeText(this, "URL de descarga no disponible",
                    Toast.LENGTH_LONG).show();
            return;
        }

        final android.app.Dialog prog = UpdateDialog.showProgress(this, info.versionName);

        UpdateDownloader.download(this, info.apkUrl, info.versionName,
                new UpdateDownloader.Callback() {
                    @Override
                    public void onProgress(int percent, long downloaded, long total) {
                        UpdateDialog.updateProgress(prog, percent, downloaded, total);
                    }

                    @Override
                    public void onComplete(java.io.File apkFile) {
                        try { prog.dismiss(); } catch (Exception ignored) {}
                        UpdateDialog.installApk(MainActivity.this, apkFile);
                    }

                    @Override
                    public void onError(String message) {
                        try { prog.dismiss(); } catch (Exception ignored) {}
                        ErrorDialog.show(MainActivity.this,
                                "Error al descargar",
                                message, "Entendido", null, null, null);
                    }
                });
    }

    // ---------- Ciclo de vida ----------

    @Override
    protected void onResume() {
        super.onResume();
        // Recargar servidor/puerto por si se cambiaron en el menú de desarrollador.
        cargarServidor();
        isConnected = ProxyStatus.vpnRunning.get();
        // Si el servicio quedó en medio de una conexión/desconexión, reflejarlo.
        boolean deseado = ProxyStatus.desiredConnected.get();
        if (deseado != isConnected) {
            transitionInProgress = true;
            transitionTargetConnected = deseado;
            scheduleTransitionTimeout();
        } else {
            transitionInProgress = false;
            intranetPhase = false;
            cancelTransitionTimeout();
        }
        actualizarBotonYEstado();
        IntentFilter f = new IntentFilter(ProxyVpnService.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, f);
        }
        mostrarVersion();
        syncWithService();
        ui.removeCallbacks(refreshRunnable);
        ui.post(refreshRunnable);


        // Si venimos de conceder el permiso de instalación en Ajustes,
        // retomamos el flujo de actualización automáticamente.
        if (hasResumedOnce && waitingInstallPermission && pendingUpdate != null) {
            boolean granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                    || getPackageManager().canRequestPackageInstalls();

            if (granted) {
                L.i("MainActivity", "Permiso concedido, retomando descarga");
                waitingInstallPermission = false;
                UpdateInfo info = pendingUpdate;
                pendingUpdate = null;
                descargarEInstalar(info);
            } else {
                L.w("MainActivity", "Permiso aún no concedido");
                waitingInstallPermission = false;
                pendingUpdate = null;
                Toast.makeText(this,
                        "Permiso no concedido. Puedes intentarlo de nuevo más tarde.",
                        Toast.LENGTH_LONG).show();
            }
        }
        hasResumedOnce = true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(stateReceiver); } catch (Exception ignored) {}
        ui.removeCallbacks(refreshRunnable);

    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(refreshRunnable);
        cancelTransitionTimeout();
        if (netCallback != null) {
            try {
                ConnectivityManager cm = (ConnectivityManager)
                        getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) cm.unregisterNetworkCallback(netCallback);
            } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    // ---------- Conexión ----------

    private void toggleConnection() {
        // Un segundo toque mientras hay una operación en curso se ignora.
        // Esto evita que se encolen varios START/STOP y que la UI y el
        // servicio terminen con estados distintos.
        if (transitionInProgress) {
            L.i("MainActivity", "Toque ignorado: operación en curso");
            return;
        }
        if (isConnected || ProxyStatus.vpnRunning.get()) {
            desconectar();
            return;
        }

        beginTransition(true);
        savePrefs();

        String host = serverHost;
        String portStr = serverPort;
        String user = editUser.getText().toString().trim();
        String pass = editPassword.getText().toString();

        if (host.isEmpty() || portStr.isEmpty()) {
            cancelTransition();
            Toast.makeText(this, "Servidor no configurado. Activa el modo desarrollador.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        int port;
        try { port = Integer.parseInt(portStr); }
        catch (Exception e) {
            cancelTransition();
            Toast.makeText(this, "Puerto inválido", Toast.LENGTH_SHORT).show();
            return;
        }

        if (wifiTieneProxyConfigurado()) {
            Toast.makeText(this,
                    "Aviso: el WiFi tiene un proxy manual. Ponlo en «Ninguno» para evitar conflictos.",
                    Toast.LENGTH_LONG).show();
        }

        btnToggle.setText("Verificando proxy…");
        if (spinnerToggle != null) spinnerToggle.setVisibility(android.view.View.VISIBLE);
        btnToggle.animate().scaleX(0.97f).scaleY(0.97f).setDuration(120)
                .withEndAction(() -> btnToggle.animate().scaleX(1f).scaleY(1f)
                        .setDuration(180).start())
                .start();
        L.i("MainActivity", "Verificando proxy antes de conectar");

        TestConnection.run(host, port, user, pass, result -> {
            if (spinnerToggle != null) spinnerToggle.setVisibility(android.view.View.GONE);
            // Si la operación se canceló (permiso denegado, activity cerrada…)
            // no continuamos con un callback viejo.
            if (!transitionInProgress || !transitionTargetConnected) return;

            if (result.ok) {
                solicitarPermisoVpnYConectar(false);
                return;
            }

            // Si el proxy rechazó las credenciales (407), el portal no ayudará
            // y nunca se debe fingir una conexión correcta.
            if (result.status == TestConnection.Status.AUTH_FAILED) {
                mostrarDialogoCredencialesInvalidas();
                return;
            }

            String msg = result.message;
            if (PortalLogin.canAttemptAutoLogin(MainActivity.this)) {
                intranetPhase = true;
                actualizarBotonYEstado();
                if (spinnerToggle != null) spinnerToggle.setVisibility(android.view.View.VISIBLE);
                L.i("MainActivity", "Proxy no responde; intentando login automático del portal");

                PortalLogin.loginAsync(MainActivity.this, host, port, user, pass,
                        portalResult -> {
                            if (spinnerToggle != null) {
                                spinnerToggle.setVisibility(android.view.View.GONE);
                            }
                            if (!transitionInProgress || !transitionTargetConnected) return;

                            if (portalResult.ok) {
                                quickToast(getString(R.string.intranet_login_ok));
                                L.i("MainActivity", "Login del portal OK; conectando VPN");
                                solicitarPermisoVpnYConectar(false);
                            } else if (portalResult.authRejected) {
                                mostrarDialogoCredencialesInvalidas();
                            } else {
                                mostrarDialogoFalloConexion(msg, portalResult.message);
                            }
                        });
                return;
            }

            mostrarDialogoFalloConexion(msg, null);
        });
    }

    private void mostrarDialogoCredencialesInvalidas() {
        cancelTransition();
        L.w("MainActivity", "Credenciales rechazadas por el proxy (407)");
        new AlertDialog.Builder(MainActivity.this)
                .setTitle(R.string.auth_failed_title)
                .setMessage(R.string.auth_failed_message)
                .setPositiveButton(R.string.error_close, null)
                .show();
    }

    private void mostrarDialogoFalloConexion(String proxyMsg, String portalMsg) {
        cancelTransition();
        L.w("MainActivity", "Chequeo falló: " + proxyMsg
                + (portalMsg == null ? "" : " — portal: " + portalMsg));

        StringBuilder texto = new StringBuilder();
        if (proxyMsg != null && !proxyMsg.isEmpty()) texto.append(proxyMsg);
        if (portalMsg != null && !portalMsg.isEmpty()) {
            if (texto.length() > 0) texto.append("\n\n");
            texto.append(portalMsg);
        }
        texto.append("\n\n¿Quieres intentar conectar de todos modos?");

        new AlertDialog.Builder(MainActivity.this)
                .setTitle(R.string.connection_failed_title)
                .setMessage(texto.toString())
                .setPositiveButton(R.string.connect_anyway, (d, w) -> {
                    if (transitionInProgress || ProxyStatus.vpnRunning.get()) return;
                    L.i("MainActivity", "Forzando conexión sin verificación previa");
                    beginTransition(true);
                    solicitarPermisoVpnYConectar(true);
                })
                .setNeutralButton(R.string.open_portal, (d, w) -> abrirPortalUpr())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void abrirPortalUpr() {
        try {
            String url = "https://upr-wifi.upr.edu.cu:8003/index.php?zone=upr_wifi"
                    + "&redirurl=http%3A%2F%2Fintranet.upr.edu.cu%2F";
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setData(Uri.parse(url));
            startActivity(i);
        } catch (Exception e) {
            L.w("MainActivity", "No se pudo abrir el portal: " + e.getMessage());
            Toast.makeText(this, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show();
        }
    }

    private void solicitarPermisoVpnYConectar(boolean force) {
        vpnStartForce = force;
        Intent intent = VpnService.prepare(MainActivity.this);
        if (intent != null) {
            vpnLauncher.launch(intent);
        } else {
            vpnStartForce = false;
            startVpnService(force);
        }
    }

    private void beginTransition(boolean targetConnected) {
        transitionInProgress = true;
        transitionTargetConnected = targetConnected;
        intranetPhase = false;
        ProxyStatus.desiredConnected.set(targetConnected);
        actualizarBotonYEstado();
    }

    /** La operación terminó (éxito o error): volver a habilitar el botón. */
    private void cancelTransition() {
        transitionInProgress = false;
        intranetPhase = false;
        cancelTransitionTimeout();
        isConnected = ProxyStatus.vpnRunning.get();
        ProxyStatus.desiredConnected.set(isConnected);
        actualizarBotonYEstado();
    }

    /**
     * Termina la transición únicamente cuando el estado real del servicio
     * coincide con el estado que el usuario pidió. Nunca se fuerza el estado
     * desde la UI: la única fuente de verdad es ProxyVpnService.
     */
    private void finishTransitionIfSettled() {
        if (!transitionInProgress) return;
        boolean actual = ProxyStatus.vpnRunning.get();
        boolean deseado = ProxyStatus.desiredConnected.get();
        // Terminamos cuando se alcanzó el objetivo o cuando el servicio ya
        // declaró un estado final distinto (por ejemplo, fallo al conectar).
        if (actual == transitionTargetConnected || deseado == actual) {
            transitionInProgress = false;
            intranetPhase = false;
            cancelTransitionTimeout();
            isConnected = actual;
            actualizarBotonYEstado();
        }
    }

    private void scheduleTransitionTimeout() {
        cancelTransitionTimeout();
        final long timeoutMs = transitionTargetConnected
                ? TRANSITION_TIMEOUT_CONNECT_MS : TRANSITION_TIMEOUT_DISCONNECT_MS;
        transitionTimeout = () -> {
            transitionTimeout = null;
            if (!transitionInProgress) return;
            boolean actual = ProxyStatus.vpnRunning.get();
            if (actual == transitionTargetConnected) {
                finishTransitionIfSettled();
                return;
            }

            L.w("MainActivity", "Transición sin confirmar en "
                    + (timeoutMs / 1000) + " s"
                    + " (real=" + actual + ", objetivo=" + transitionTargetConnected + ")");

            if (!transitionTargetConnected && actual) {
                // El STOP no llegó a ejecutarse: intentamos cerrar el servicio
                // sin mentirle a la UI. Si sigue activo, el botón seguirá
                // mostrando «Desconectar» para poder reintentar.
                try { stopService(new Intent(MainActivity.this, ProxyVpnService.class)); }
                catch (Exception ignored) {}
                transitionInProgress = false;
                intranetPhase = false;
                ProxyStatus.desiredConnected.set(actual);
                isConnected = actual;
                actualizarBotonYEstado();
                Toast.makeText(MainActivity.this,
                        "No se pudo desconectar. Pulsa de nuevo para reintentar.",
                        Toast.LENGTH_LONG).show();
            } else {
                ProxyStatus.desiredConnected.set(actual);
                transitionInProgress = false;
                intranetPhase = false;
                isConnected = actual;
                actualizarBotonYEstado();
                Toast.makeText(MainActivity.this,
                        "La VPN no respondió. Revisa los logs o reintenta.",
                        Toast.LENGTH_LONG).show();
            }
        };
        ui.postDelayed(transitionTimeout, timeoutMs);
    }

    private void cancelTransitionTimeout() {
        if (transitionTimeout != null) {
            ui.removeCallbacks(transitionTimeout);
            transitionTimeout = null;
        }
    }

    private void startVpnService(boolean force) {
        ProxyStatus.desiredConnected.set(true);
        beginTransition(true);
        try {
            Intent intent = new Intent(this, ProxyVpnService.class);
            intent.putExtra("server", serverHost);
            intent.putExtra("port", serverPort);
            intent.putExtra("user", editUser.getText().toString().trim());
            intent.putExtra("password", editPassword.getText().toString());
            intent.putExtra("force", force);
            ContextCompat.startForegroundService(this, intent);
            scheduleTransitionTimeout();
            L.i("MainActivity", "VPN solicitada");
        } catch (Exception e) {
            L.e("MainActivity", "No se pudo iniciar la VPN", e);
            ProxyStatus.desiredConnected.set(false);
            cancelTransition();
            Toast.makeText(this, "No se pudo iniciar la VPN: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void desconectar() {
        L.i("MainActivity", "Solicitando desconexión");
        ProxyStatus.desiredConnected.set(false);
        beginTransition(false);
        try {
            Intent i = new Intent(this, ProxyVpnService.class);
            i.setAction(ProxyVpnService.ACTION_STOP);
            startService(i);
            scheduleTransitionTimeout();
        } catch (Exception e) {
            L.e("MainActivity", "No se pudo solicitar la desconexión", e);
            ProxyStatus.desiredConnected.set(ProxyStatus.vpnRunning.get());
            cancelTransition();
            Toast.makeText(this, "No se pudo desconectar: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Estado en vivo ----------

    private void syncWithService() {
        String error = ProxyStatus.consumeError();
        if (error != null && !error.isEmpty()) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show();
        }
        boolean activo = ProxyStatus.vpnRunning.get();
        if (activo != isConnected) {
            isConnected = activo;
            actualizarBotonYEstado();
        }
        finishTransitionIfSettled();
    }

    private void actualizarBotonYEstado() {
        if (!transitionInProgress) {
            btnToggle.animate().scaleX(1.05f).scaleY(1.05f).setDuration(140)
                    .withEndAction(() -> btnToggle.animate().scaleX(1f).scaleY(1f)
                            .setDuration(140).start())
                    .start();
        }

        if (transitionInProgress) {
            int label = intranetPhase
                    ? R.string.status_intranet
                    : (transitionTargetConnected
                            ? R.string.status_connecting : R.string.status_disconnecting);
            btnToggle.setEnabled(false);
            btnToggle.setText(label);
            btnToggle.setBackgroundTintList(getColorStateList(
                    transitionTargetConnected ? R.color.olive : R.color.olive_dark));
            txtStatusTitle.setText(label);
            statusDot.setBackground(dotDrawable(R.drawable.dot_orange));
            return;
        }

        btnToggle.setEnabled(true);
        if (isConnected) {
            btnToggle.setText(R.string.disconnect);
            btnToggle.setBackgroundTintList(getColorStateList(R.color.olive_dark));
            txtStatusTitle.setText(R.string.status_connected);
            statusDot.setBackground(dotDrawable(R.drawable.dot_green));
            statusDot.animate().scaleX(1.4f).scaleY(1.4f).setDuration(400)
                    .withEndAction(() -> statusDot.animate().scaleX(1f).scaleY(1f)
                            .setDuration(400).start())
                    .start();
        } else {
            btnToggle.setText(R.string.connect);
            btnToggle.setBackgroundTintList(getColorStateList(R.color.olive));
            txtStatusTitle.setText(R.string.status_disconnected);
            statusDot.setBackground(dotDrawable(R.drawable.dot_red));
            txtStatusServer.setText("—");
            txtStatusConnections.setText("0");
            txtStatusBytes.setText("0 B");
            txtStatusSpeed.setText("0 B/s");
            txtStatusUptime.setText("—");
            if (sparkline != null) sparkline.clear();
        }
    }

    private Drawable dotDrawable(int res) {
        return ContextCompat.getDrawable(this, res);
    }

    private void refreshStatus() {
        syncWithService();
        if (transitionInProgress) return;
        boolean activo = ProxyStatus.vpnRunning.get();
        if (!activo) return;

        txtStatusServer.setText(ProxyStatus.serverHost + ":" + ProxyStatus.serverPort);
        txtStatusConnections.setText(String.valueOf(ProxyStatus.activeConnections.get()));
        txtStatusBytes.setText(ProxyStatus.formatBytes(ProxyStatus.bytesSent.get()));
        ProxyStatus.updateSpeed();
        txtStatusSpeed.setText("↑ " + ProxyStatus.formatSpeedUp()
                    + "  ↓ " + ProxyStatus.formatSpeedDown());
        if (sparkline != null) sparkline.push(ProxyStatus.speedBps);
        txtStatusUptime.setText(ProxyStatus.formatUptime(ProxyStatus.startedAt));

        int conns = ProxyStatus.activeConnections.get();
        statusDot.setBackground(dotDrawable(
                conns > 0 ? R.drawable.dot_green : R.drawable.dot_orange));
    }

    // ---------- Intranet UPR ----------

    private void abrirLoginUPR() {
        L.i("MainActivity", "Abriendo login UPR embebido");
        startActivity(new Intent(this, UprLoginActivity.class));
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
    }

    // ---------- Probar ----------

    private void probarConexion() {
        savePrefs();
        String host = serverHost;
        String portStr = serverPort;
        String user = editUser.getText().toString().trim();
        String pass = editPassword.getText().toString();

        if (host.isEmpty() || portStr.isEmpty()) {
            Toast.makeText(this, "Servidor no configurado. Activa el modo desarrollador.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        int port;
        try { port = Integer.parseInt(portStr); }
        catch (Exception e) {
            Toast.makeText(this, "Puerto inválido", Toast.LENGTH_SHORT).show();
            return;
        }

        btnTest.setEnabled(false);
        btnTest.setText("Probando…");

        TestConnection.run(host, port, user, pass, result -> {
            btnTest.setEnabled(true);
            btnTest.setText(R.string.test_connection);
            Toast.makeText(MainActivity.this, result.message, Toast.LENGTH_LONG).show();
        });
    }

    // ---------- Auto-reconexión ----------

    private void registrarMonitorRed() {
        ConnectivityManager cm = (ConnectivityManager)
                getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        NetworkRequest req = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        netCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) {
                ui.post(() -> {
                    if (ProxyStatus.desiredConnected.get()
                            && !ProxyStatus.vpnRunning.get()
                            && !transitionInProgress) {
                        L.i("MainActivity", "Red disponible, reconectando VPN…");
                        startVpnService(false);
                    }
                });
            }
        };
        try { cm.registerNetworkCallback(req, netCallback); }
        catch (Exception e) { L.w("MainActivity", "NetCallback: " + e.getMessage()); }
    }

    // ---------- Modo desarrollador ----------

    private void mostrarVersion() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            String texto = getString(R.string.version_prefix) + " " + pi.versionName;
            if (prefs.getBoolean(KEY_DEV_MODE, false)) texto += "  •  modo dev";
            txtVersion.setText(texto);
        } catch (Exception e) {
            txtVersion.setText(getString(R.string.version_prefix) + " desconocida");
        }
    }

    private void configurarTapEnVersion() {
        txtVersion.setOnClickListener(v -> {
            boolean devMode = prefs.getBoolean(KEY_DEV_MODE, false);
            if (devMode) {
                startActivity(new Intent(MainActivity.this, DevMenuActivity.class));
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
                return;
            }
            long now = System.currentTimeMillis();
            if (tapCount == 0 || (now - firstTapTime) > TAP_TIMEOUT_MS) {
                tapCount = 1; firstTapTime = now;
            } else { tapCount++; }
            if (tapCount >= TAPS_TO_ENABLE) {
                prefs.edit().putBoolean(KEY_DEV_MODE, true).apply();
                quickToast("Modo desarrollador activado");
                try {
                    android.os.Vibrator vb = (android.os.Vibrator)
                            getSystemService(Context.VIBRATOR_SERVICE);
                    if (vb != null && vb.hasVibrator()) {
                        if (android.os.Build.VERSION.SDK_INT >= 26) {
                            vb.vibrate(android.os.VibrationEffect.createOneShot(
                                    80, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                        } else {
                            vb.vibrate(80);
                        }
                    }
                } catch (Exception ignored) {}
                txtVersion.animate().scaleX(1.15f).scaleY(1.15f).setDuration(150)
                        .withEndAction(() -> txtVersion.animate()
                                .scaleX(1f).scaleY(1f).setDuration(150).start())
                        .start();
                mostrarVersion();
                tapCount = 0;
            }
        });
    }

    // ---------- Prefs ----------

    private void loadPrefs() {
        cargarServidor();
        editUser.setText(prefs.getString("user", ""));
        editPassword.setText(prefs.getString("password", ""));
    }

    /** El servidor y el puerto solo se configuran desde el menú de desarrollador. */
    private void cargarServidor() {
        serverHost = prefs.getString("server", "proxy.upr.edu.cu");
        serverPort = prefs.getString("port", "8080");
    }

    private void savePrefs() {
        prefs.edit()
                .putString("user", editUser.getText().toString().trim())
                .putString("password", editPassword.getText().toString())
                .apply();
    }
}
