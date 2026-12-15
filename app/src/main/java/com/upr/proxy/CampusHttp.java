package com.upr.proxy;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Cliente HTTP(S) mínimo que sale a través del proxy de la UPR.
 *
 * La app está excluida de su propia VPN, así que en la WiFi de la UPR no
 * puede llegar a GitHub directamente: necesita el proxy corporativo con
 * las mismas credenciales del usuario. Se usa solo para las actualizaciones.
 */
final class CampusHttp {

    private static final String TAG = "CampusHttp";
    private static final String DEFAULT_PROXY = "proxy.upr.edu.cu";
    private static final String FALLBACK_PROXY_IP = "10.2.1.80";
    private static final String USER_AGENT = "UPRProxy-Android";

    private CampusHttp() {}

    static final class Response implements Closeable {
        final InputStream stream;
        final long contentLength;
        final int statusCode;
        final String statusLine;
        final String redirectUrl;

        Response(InputStream stream, long contentLength, int statusCode,
                 String statusLine, String redirectUrl) {
            this.stream = stream;
            this.contentLength = contentLength;
            this.statusCode = statusCode;
            this.statusLine = statusLine;
            this.redirectUrl = redirectUrl;
        }

        @Override
        public void close() {
            try { stream.close(); } catch (IOException ignored) {}
        }
    }

    static boolean shouldUseProxy(Context ctx) {
        try {
            return PortalLogin.isOnUprNetwork(ctx);
        } catch (Exception e) {
            return false;
        }
    }

    static String readString(Response response) throws IOException {
        try (InputStream in = response.stream;
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static Response open(Context ctx, String urlStr, String accept,
                         int connectTimeoutMs, int readTimeoutMs) throws Exception {
        SharedPreferences prefs = SecurePrefs.get(ctx);
        String host = prefs.getString("server", DEFAULT_PROXY);
        if (host == null || host.trim().isEmpty()) host = DEFAULT_PROXY;
        host = host.trim();
        int port;
        try {
            port = Integer.parseInt(prefs.getString("port", "8080"));
        } catch (Exception e) {
            port = 8080;
        }
        String user = prefs.getString("user", "");
        String pass = prefs.getString("password", "");

        String[] candidates = DEFAULT_PROXY.equals(host)
                ? new String[]{host, FALLBACK_PROXY_IP}
                : new String[]{host};

        Exception lastError = null;
        for (String candidate : candidates) {
            try {
                return openFollowing(new URL(urlStr), accept,
                        connectTimeoutMs, readTimeoutMs, candidate, port, user, pass);
            } catch (ProxyAuthException e) {
                throw new IOException(e.getMessage());
            } catch (Exception e) {
                lastError = e;
                L.w(TAG, "No se pudo salir por " + candidate + ":" + port
                        + ": " + e.getMessage());
            }
        }
        if (lastError != null) throw lastError;
        throw new IOException("No se pudo conectar al proxy de la UPR");
    }

    private static Response openFollowing(URL url, String accept,
                                          int connectTimeoutMs, int readTimeoutMs,
                                          String proxyHost, int proxyPort,
                                          String user, String pass) throws Exception {
        URL current = url;
        for (int redirects = 0; redirects <= 6; redirects++) {
            Response response = requestOnce(current, accept, connectTimeoutMs,
                    readTimeoutMs, proxyHost, proxyPort, user, pass);
            if (response.redirectUrl != null) {
                response.close();
                current = new URL(current, response.redirectUrl);
                continue;
            }
            if (response.statusCode != 200) {
                String status = response.statusLine;
                response.close();
                throw new IOException("HTTP " + response.statusCode
                        + (status != null ? " (" + status + ")" : ""));
            }
            return response;
        }
        throw new IOException("Demasiadas redirecciones");
    }

    private static Response requestOnce(URL url, String accept,
                                        int connectTimeoutMs, int readTimeoutMs,
                                        String proxyHost, int proxyPort,
                                        String user, String pass) throws Exception {
        boolean tls = "https".equalsIgnoreCase(url.getProtocol());
        String targetHost = url.getHost();
        int targetPort = url.getPort() != -1 ? url.getPort() : url.getDefaultPort();

        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(proxyHost, proxyPort), connectTimeoutMs);
            socket.setSoTimeout(readTimeoutMs);
            socket.setTcpNoDelay(true);

            if (tls) {
                OutputStream out = socket.getOutputStream();
                InputStream in = socket.getInputStream();
                StringBuilder connect = new StringBuilder();
                connect.append("CONNECT ").append(targetHost).append(':')
                        .append(targetPort).append(" HTTP/1.1\r\n");
                connect.append("Host: ").append(targetHost).append(':')
                        .append(targetPort).append("\r\n");
                if (user != null && !user.isEmpty()) {
                    String cred = user + ":" + (pass == null ? "" : pass);
                    String auth = "Basic " + android.util.Base64.encodeToString(
                            cred.getBytes(StandardCharsets.UTF_8),
                            android.util.Base64.NO_WRAP);
                    connect.append("Proxy-Authorization: ").append(auth).append("\r\n");
                }
                connect.append("Proxy-Connection: Keep-Alive\r\n\r\n");
                out.write(connect.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();

                String status = readLine(in);
                String line;
                while ((line = readLine(in)) != null && !line.isEmpty()) { /* headers */ }
                if (status == null) throw new IOException("El proxy cerró la conexión");
                if (status.contains(" 407 ")) throw new ProxyAuthException();
                if (!status.contains(" 200 ")) {
                    throw new IOException("El proxy rechazó el túnel: " + status);
                }

                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(socket, targetHost, targetPort, true);
                SSLParameters params = ssl.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(params);
                ssl.setSoTimeout(readTimeoutMs);
                ssl.startHandshake();
                socket = ssl;
            }

            OutputStream out = socket.getOutputStream();
            InputStream in = new BufferedInputStream(socket.getInputStream());
            String path = url.getFile();
            if (path == null || path.isEmpty()) path = "/";
            String hostHeader = targetHost
                    + (url.getPort() != -1 ? ":" + url.getPort() : "");
            StringBuilder req = new StringBuilder();
            req.append("GET ").append(path).append(" HTTP/1.1\r\n");
            req.append("Host: ").append(hostHeader).append("\r\n");
            req.append("User-Agent: ").append(USER_AGENT).append("\r\n");
            req.append("Accept: ").append(accept).append("\r\n");
            req.append("Accept-Encoding: identity\r\n");
            req.append("Connection: close\r\n\r\n");
            out.write(req.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();

            String statusLine = readLine(in);
            if (statusLine == null) throw new IOException("Respuesta vacía del servidor");
            int code = parseStatusCode(statusLine);
            long contentLength = -1;
            boolean chunked = false;
            String location = null;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int idx = line.indexOf(':');
                if (idx <= 0) continue;
                String name = line.substring(0, idx).trim().toLowerCase(Locale.US);
                String value = line.substring(idx + 1).trim();
                if ("content-length".equals(name)) {
                    try { contentLength = Long.parseLong(value); } catch (Exception ignored) {}
                } else if ("transfer-encoding".equals(name)
                        && value.toLowerCase(Locale.US).contains("chunked")) {
                    chunked = true;
                } else if ("location".equals(name)) {
                    location = value;
                }
            }

            if (code == 407) throw new ProxyAuthException();
            InputStream body = chunked ? new ChunkedInputStream(in) : in;
            return new Response(body, chunked ? -1 : contentLength,
                    code, statusLine, location);
        } catch (Exception e) {
            try { socket.close(); } catch (Exception ignored) {}
            throw e;
        }
    }

    private static int parseStatusCode(String statusLine) {
        String[] parts = statusLine.split(" ");
        if (parts.length >= 2) {
            try { return Integer.parseInt(parts[1]); } catch (Exception ignored) {}
        }
        return -1;
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') buf.write(c);
            if (buf.size() > 8192) break;
        }
        if (buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static final class ProxyAuthException extends Exception {
        ProxyAuthException() { super("Usuario o contraseña del proxy incorrectos"); }
    }

    /** Decodifica transfer-encoding: chunked. */
    private static final class ChunkedInputStream extends InputStream {
        private final InputStream in;
        private long remaining = 0;
        private boolean done = false;
        private boolean needCrlf = false;

        ChunkedInputStream(InputStream in) {
            this.in = in;
        }

        private void nextChunk() throws IOException {
            if (done || remaining > 0) return;
            if (needCrlf) {
                readLine(in);
                needCrlf = false;
            }
            String line = readLine(in);
            if (line == null) {
                done = true;
                return;
            }
            int semi = line.indexOf(';');
            if (semi >= 0) line = line.substring(0, semi);
            line = line.trim();
            long size;
            try {
                size = Long.parseLong(line, 16);
            } catch (Exception e) {
                throw new IOException("Chunk inválido: " + line);
            }
            if (size == 0) {
                String trailer;
                while ((trailer = readLine(in)) != null && !trailer.isEmpty()) {}
                done = true;
                remaining = 0;
                return;
            }
            remaining = size;
            needCrlf = true;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n == -1 ? -1 : (one[0] & 0xFF);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (done) return -1;
            if (len == 0) return 0;
            nextChunk();
            if (done) return -1;
            int toRead = (int) Math.min(len, remaining);
            int n = in.read(b, off, toRead);
            if (n == -1) throw new IOException("Chunk truncado");
            remaining -= n;
            return n;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
