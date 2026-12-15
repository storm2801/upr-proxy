package com.upr.proxy;

import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hace una prueba de CONNECT contra el proxy HTTP sin activar la VPN.
 * Sirve para diagnosticar credenciales / accesibilidad antes de conectar.
 */
public class TestConnection {

    private static final String TAG = "TestConnection";
    private static final int TIMEOUT_MS = 8000;
    private static final String HOST_TEST = "www.google.com";
    private static final int PORT_TEST = 443;

    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean running = new AtomicBoolean(false);

    public enum Status {
        OK,
        AUTH_FAILED,
        UNREACHABLE,
        REJECTED,
        ERROR
    }

    public static final class Result {
        public final boolean ok;
        public final Status status;
        public final String message;

        Result(boolean ok, Status status, String message) {
            this.ok = ok;
            this.status = status;
            this.message = message;
        }
    }

    public interface Callback {
        void onResult(Result result);
    }

    public static void run(String host, int port, String user, String pass, Callback cb) {
        if (running.getAndSet(true)) {
            cb.onResult(new Result(false, Status.ERROR, "Ya hay una prueba en curso"));
            return;
        }

        pool.submit(() -> {
            Result result;
            try {
                boolean ok = test(host, port, user, pass);
                if (ok) {
                    result = new Result(true, Status.OK,
                            "✅ El proxy responde y acepta tus credenciales");
                } else {
                    result = new Result(false, Status.REJECTED,
                            "❌ El proxy respondió pero rechazó la petición");
                }
            } catch (ProxyAuthException e) {
                result = new Result(false, Status.AUTH_FAILED,
                        "❌ Usuario o contraseña incorrectos");
            } catch (java.net.SocketTimeoutException e) {
                result = new Result(false, Status.UNREACHABLE,
                        "❌ Timeout: el proxy no responde (¿estás en la red de la UPR?)");
            } catch (java.net.UnknownHostException e) {
                result = new Result(false, Status.UNREACHABLE,
                        "❌ No se pudo resolver " + host + " (¿estás en la red de la UPR?)");
            } catch (java.net.ConnectException e) {
                result = new Result(false, Status.UNREACHABLE,
                        "❌ No se pudo conectar a " + host + ":" + port);
            } catch (Exception e) {
                result = new Result(false, Status.ERROR,
                        "❌ Error: " + e.getClass().getSimpleName() + " — " + e.getMessage());
            } finally {
                running.set(false);
            }

            final Result fRes = result;
            ui.post(() -> cb.onResult(fRes));
        });
    }

    /**
     * Comprueba el proxy y devuelve el motivo exacto del fallo.
     * No toca el flag {@link #running} ni publica callbacks.
     */
    static Result check(String host, int port, String user, String pass,
                        int timeoutMs, android.net.Network network) {
        try {
            boolean ok = test(host, port, user, pass, timeoutMs, network);
            if (ok) {
                return new Result(true, Status.OK,
                        "✅ El proxy responde y acepta tus credenciales");
            }
            return new Result(false, Status.REJECTED,
                    "❌ El proxy respondió pero rechazó la petición");
        } catch (ProxyAuthException e) {
            return new Result(false, Status.AUTH_FAILED,
                    "❌ Usuario o contraseña incorrectos");
        } catch (java.net.SocketTimeoutException e) {
            return new Result(false, Status.UNREACHABLE,
                    "❌ Timeout: el proxy no responde (¿estás en la red de la UPR?)");
        } catch (java.net.UnknownHostException e) {
            return new Result(false, Status.UNREACHABLE,
                    "❌ No se pudo resolver " + host + " (¿estás en la red de la UPR?)");
        } catch (java.net.ConnectException e) {
            return new Result(false, Status.UNREACHABLE,
                    "❌ No se pudo conectar a " + host + ":" + port);
        } catch (Exception e) {
            L.i(TAG, "Prueba falló: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " — " + e.getMessage()));
            return new Result(false, Status.ERROR,
                    "❌ Error: " + e.getClass().getSimpleName() + " — " + e.getMessage());
        }
    }

    /**
     * Prueba síncrona y rápida, pensada para el login automático del portal.
     */
    static boolean probe(String host, int port, String user, String pass, int timeoutMs) {
        return probe(host, port, user, pass, timeoutMs, null);
    }

    /**
     * Igual que {@link #probe(String, int, String, String, int)}, pero puede
     * atar el socket a una red concreta (por ejemplo, la WiFi de la UPR) para
     * que la comprobación no se vaya por datos móviles.
     */
    static boolean probe(String host, int port, String user, String pass,
                         int timeoutMs, android.net.Network network) {
        return check(host, port, user, pass, timeoutMs, network).ok;
    }

    private static boolean test(String host, int port, String user, String pass) throws Exception {
        return test(host, port, user, pass, TIMEOUT_MS, null);
    }

    private static boolean test(String host, int port, String user, String pass,
                                int timeoutMs, android.net.Network network) throws Exception {
        // Si el host es el dominio, probar primero el dominio y luego la IP directa
        if ("proxy.upr.edu.cu".equals(host)) {
            try {
                return testDirecto("proxy.upr.edu.cu", port, user, pass, timeoutMs, network);
            } catch (ProxyAuthException e) {
                // El proxy respondió 407: las credenciales son incorrectas.
                // No reintentar por IP porque ocultaría el motivo real del fallo.
                throw e;
            } catch (Exception e) {
                L.i(TAG, "Dominio falló (" + e.getMessage() + "), probando IP directa 10.2.1.80");
                return testDirecto("10.2.1.80", port, user, pass, timeoutMs, network);
            }
        }
        return testDirecto(host, port, user, pass, timeoutMs, network);
    }

    private static boolean testDirecto(String host, int port, String user, String pass,
                                       int timeoutMs, android.net.Network network) throws Exception {
        L.i(TAG, "Probando contra " + host + ":" + port);

        Socket s = new Socket();
        try {
            if (network != null) {
                try {
                    network.bindSocket(s);
                } catch (Exception e) {
                    L.w(TAG, "No se pudo atar el socket a la red: " + e.getMessage());
                }
            }
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            s.setSoTimeout(timeoutMs);

            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();

            StringBuilder sb = new StringBuilder();
            sb.append("CONNECT ").append(HOST_TEST).append(":").append(PORT_TEST)
                    .append(" HTTP/1.1\r\n");
            sb.append("Host: ").append(HOST_TEST).append(":").append(PORT_TEST).append("\r\n");
            if (user != null && !user.isEmpty()) {
                String cred = user + ":" + (pass == null ? "" : pass);
                String auth = "Basic " + android.util.Base64.encodeToString(
                        cred.getBytes(), android.util.Base64.NO_WRAP);
                sb.append("Proxy-Authorization: ").append(auth).append("\r\n");
            }
            sb.append("Proxy-Connection: Keep-Alive\r\n");
            sb.append("\r\n");
            out.write(sb.toString().getBytes("UTF-8"));
            out.flush();

            String statusLine = readLine(in);
            L.i(TAG, "Respuesta del proxy: " + statusLine);

            if (statusLine == null) return false;

            if (statusLine.contains(" 200 ")) return true;
            if (statusLine.contains(" 407 ")) throw new ProxyAuthException();

            // Consumir cabeceras para no dejar colgado el socket
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) { /* ignorar */ }

            return false;
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private static String readLine(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 4096) break;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    static class ProxyAuthException extends Exception {
        ProxyAuthException() { super("Credenciales rechazadas"); }
    }
}
