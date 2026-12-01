package com.upr.proxy;

import android.content.Context;
import android.os.ParcelFileDescriptor;

import org.amnezia.awg.hevtunnel.TProxyService;

import java.io.File;
import java.io.FileWriter;

/**
 * Orquestador del túnel. Arranca el puente SOCKS5→HTTP, escribe la
 * config YAML y llama a la librería nativa. El shutdown se ejecuta
 * en un hilo aparte con timeout para que NUNCA bloquee al servicio.
 */
public class ProxyForwarder implements Runnable {

    private static final String TAG = "ProxyForwarder";
    private static final int SHUTDOWN_TIMEOUT_MS = 3000;

    private final Context context;
    private final ParcelFileDescriptor vpnInterface;
    private final String proxyHost;
    private final int proxyPort;
    private final String proxyUser;
    private final String proxyPassword;

    private volatile Socks5HttpBridge bridge;

    public ProxyForwarder(Context ctx, ParcelFileDescriptor vpn,
                          String host, String port,
                          String user, String pass) {
        this.context = ctx;
        this.vpnInterface = vpn;
        this.proxyHost = host;
        int p = 8080;
        try { p = Integer.parseInt(port); } catch (Exception ignored) {}
        this.proxyPort = p;
        this.proxyUser = user;
        this.proxyPassword = pass;
    }

    @Override
    public void run() {
        try {
            // Resolver el proxy real: intentar dominio, luego IP directa
            String realHost = proxyHost;
            try {
                java.net.InetAddress.getByName(proxyHost);
                L.i(TAG, "Dominio resuelve OK: " + proxyHost);
            } catch (Exception e) {
                L.w(TAG, "Dominio " + proxyHost + " no resuelve, usando IP directa 10.2.1.80");
                realHost = "10.2.1.80";
            }

            bridge = new Socks5HttpBridge(realHost, proxyPort, proxyUser, proxyPassword);
            bridge.start();
            L.i(TAG, "Puente SOCKS5→HTTP iniciado en 127.0.0.1:1080");

            File cfg = new File(context.getCacheDir(), "hev.yaml");
            try (FileWriter w = new FileWriter(cfg)) {
                w.write("tunnel:\n");
                w.write("  mtu: 1280\n");  // Fix: igualado al TUN
                w.write("  ipv4: 10.0.0.2\n");
                // Solo IPv4: el proxy corporativo (squid) devolvía 503 para
                // CONNECT a direcciones IPv6, rompiendo apps como Facebook.
                w.write("socks5:\n");
                w.write("  port: 1080\n");
                w.write("  address: 127.0.0.1\n");
                w.write("  udp: false\n\n");
                // Fake-IP DNS: hev intercepta consultas DNS y responde con IPs
                // ficticias 198.18.0.x. Cuando llega un CONNECT a esa IP,
                // reescribe el destino al hostname real (SOCKS5 ATYP=domain).
                // Asi el proxy UPR recibe hostname:443 y no IP:443, que es
                // lo unico que acepta. Permite Google, YouTube, Chrome.
                w.write("mapdns:\n");
                w.write("  address: 10.0.0.1\n");
                w.write("  port: 53\n");
                w.write("  network: 198.18.0.0\n");
                w.write("  netmask: 255.255.0.0\n");
                w.write("  cache-size: 10000\n");
                w.write("misc:\n");
                w.write("  task-stack-size: 20480\n");
                w.write("  connect-timeout: 10000\n");
                w.write("  read-write-timeout: 60000\n");
                w.write("  log-file: stderr\n");
                w.write("  log-level: warn\n");
                w.write("  limit-nofile: 65535\n");
            }

            int tunFd = vpnInterface.getFd();
            L.i(TAG, "Llamando TProxyStartService(fd=" + tunFd + ")");
            TProxyService.TProxyStartService(cfg.getAbsolutePath(), tunFd);
            L.i(TAG, "TProxyStartService OK");

        } catch (Throwable t) {
            L.e(TAG, "Error arrancando el túnel", t);
        }
    }

    /**
     * Llamar al detener el servicio VPN.
     * Se ejecuta en un hilo aparte con timeout para no bloquear nunca.
     */
    public void shutdown() {
        Thread t = new Thread(() -> {
            try {
                L.i(TAG, "Deteniendo motor nativo…");
                TProxyService.TProxyStopService();
                L.i(TAG, "TProxyStopService OK");
            } catch (Throwable e) {
                L.w(TAG, "TProxyStopService falló: " + e.getMessage());
            }
            Socks5HttpBridge b = bridge;
            if (b != null) {
                b.stop();
                bridge = null;
            }
        }, "forwarder-shutdown");
        t.setDaemon(true);
        t.start();

        try {
            t.join(SHUTDOWN_TIMEOUT_MS);
            if (t.isAlive()) {
                L.w(TAG, "Shutdown tardó más de " + SHUTDOWN_TIMEOUT_MS
                        + " ms, continuando sin esperar");
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
