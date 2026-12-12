package org.alr.api;

import android.util.Log;

import org.alr.core.LinuxRuntime;
import org.alr.distro.Distro;
import org.alr.distro.DistroRegistry;
import org.alr.session.Session;
import org.alr.util.Prefs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Minimal HTTP/1.1 API bound exclusively to 127.0.0.1.
 * Every request must carry the per-install bearer token.
 */
public final class HttpApiServer {
    private static final String TAG = "ALR-Api";
    private static final int MAX_BODY = 1024 * 1024;
    /** Bounds concurrent request threads so a client cannot exhaust CPU/RAM. */
    private static final int MAX_CLIENT_THREADS = 4;

    private final LinuxRuntime runtime;
    private final Prefs prefs;
    private volatile boolean running;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private ExecutorService clientPool;

    public HttpApiServer(LinuxRuntime runtime) {
        this.runtime = runtime;
        this.prefs = runtime.getPrefs();
    }

    public synchronized void start() throws IOException {
        if (running) return;
        int port = prefs.getApiPort();
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 16);
        serverSocket = socket;
        clientPool = Executors.newFixedThreadPool(MAX_CLIENT_THREADS, new ThreadFactory() {
            private final AtomicInteger counter = new AtomicInteger();
            @Override public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "ALR-HTTP-Client-" + counter.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            }
        });
        running = true;
        final ServerSocket bound = socket;
        acceptThread = new Thread("ALR-HTTP-Accept") {
            @Override public void run() { acceptLoop(bound); }
        };
        acceptThread.setDaemon(true);
        acceptThread.start();
        Log.i(TAG, "API HTTP escuchando en 127.0.0.1:" + port);
    }

    public synchronized void stop() {
        running = false;
        if (serverSocket != null) {
            try { serverSocket.close(); } catch (IOException ignored) {}
            serverSocket = null;
        }
        ExecutorService pool = clientPool;
        clientPool = null;
        if (pool != null) pool.shutdownNow();
        acceptThread = null;
    }

    public void restartIfRunning() {
        boolean was = running;
        stop();
        if (was || prefs.apiEnabled()) {
            try { start(); } catch (IOException e) { Log.w(TAG, "Could not restart API", e); }
        }
    }

    public boolean isRunning() { return running; }

    public int getPort() {
        ServerSocket s = serverSocket;
        return s == null ? prefs.getApiPort() : s.getLocalPort();
    }

    private void acceptLoop(ServerSocket bound) {
        while (running) {
            try {
                final Socket client = bound.accept();
                if (!client.getInetAddress().isLoopbackAddress()) {
                    client.close();
                    continue;
                }
                ExecutorService pool = clientPool;
                if (pool == null) {
                    client.close();
                    continue;
                }
                try {
                    pool.execute(new Runnable() {
                        @Override public void run() { handle(client); }
                    });
                } catch (RejectedExecutionException e) {
                    // The bounded pool is saturated; drop the connection instead of
                    // spawning more threads.
                    try { client.close(); } catch (IOException ignored) {}
                }
            } catch (IOException e) {
                if (running) Log.w(TAG, "accept: " + e.getMessage());
            }
        }
    }

    private void handle(Socket socket) {
        try {
            socket.setSoTimeout(30000);
            InputStream in = socket.getInputStream();
            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) { sendError(socket, 400, "Invalid request"); return; }
            String method = parts[0].toUpperCase(Locale.US);
            String path = parts[1];
            int query = path.indexOf('?');
            if (query >= 0) path = path.substring(0, query);

            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0) headers.put(line.substring(0, colon).trim().toLowerCase(Locale.US),
                        line.substring(colon + 1).trim());
            }

            String token = prefs.getApiToken();
            String provided = null;
            String auth = headers.get("authorization");
            if (auth != null && auth.toLowerCase(Locale.US).startsWith("bearer ")) {
                provided = auth.substring(7).trim();
            }
            if (provided == null) provided = headers.get("x-alr-token");
            if (provided == null || !safeEquals(token, provided)) {
                sendError(socket, 401, "Invalid or missing token");
                return;
            }

            int contentLength = 0;
            String cl = headers.get("content-length");
            if (cl != null) {
                try { contentLength = Integer.parseInt(cl); } catch (NumberFormatException ignored) {}
            }
            if (contentLength < 0 || contentLength > MAX_BODY) {
                sendError(socket, 413, "Cuerpo demasiado grande");
                return;
            }
            byte[] body = new byte[contentLength];
            int offset = 0;
            while (offset < contentLength) {
                int read = in.read(body, offset, contentLength - offset);
                if (read < 0) break;
                offset += read;
            }
            String bodyText = new String(body, 0, offset, StandardCharsets.UTF_8);
            route(socket, method, path, bodyText);
        } catch (Exception e) {
            Log.w(TAG, "Error while handling request", e);
            try { sendError(socket, 500, "Internal error: " + e.getMessage()); } catch (Exception ignored) {}
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private void route(Socket socket, String method, String path, String body) throws IOException {
        String[] segments = path.split("/");
        // ["", "api", "v1", ...]
        if (segments.length < 3 || !"api".equals(segments[1]) || !"v1".equals(segments[2])) {
            sendError(socket, 404, "Route not found");
            return;
        }

        if (segments.length == 4 && "status".equals(segments[3]) && "GET".equals(method)) {
            sendJson(socket, 200, statusJson());
            return;
        }
        if (segments.length == 4 && "distros".equals(segments[3]) && "GET".equals(method)) {
            sendJson(socket, 200, distrosJson());
            return;
        }
        if (segments.length == 4 && "sessions".equals(segments[3])) {
            if ("GET".equals(method)) {
                sendJson(socket, 200, sessionsJson());
                return;
            }
            if ("POST".equals(method)) {
                createSession(socket, body);
                return;
            }
        }
        if (segments.length >= 5 && "sessions".equals(segments[3])) {
            String id = segments[4];
            if (segments.length == 5 && "GET".equals(method)) {
                Session session = runtime.getSession(id);
                if (session == null) { sendError(socket, 404, "Session not found"); return; }
                sendJson(socket, 200, sessionJson(session));
                return;
            }
            if (segments.length == 5 && "DELETE".equals(method)) {
                if (runtime.getSession(id) == null) { sendError(socket, 404, "Session not found"); return; }
                runtime.closeSession(id);
                JSONObject json = new JSONObject();
                try { json.put("closed", true); json.put("id", id); } catch (Exception ignored) {}
                sendJson(socket, 200, json);
                return;
            }
            if (segments.length == 6 && "execute".equals(segments[5]) && "POST".equals(method)) {
                String command = optString(body, "command", null);
                if (command == null || command.length() > 16384) {
                    sendError(socket, 400, "Falta command o es demasiado largo");
                    return;
                }
                boolean ok = runtime.execute(id, command);
                if (!ok) { sendError(socket, 404, "Session not found or finished"); return; }
                JSONObject json = new JSONObject();
                try { json.put("ok", true); } catch (Exception ignored) {}
                sendJson(socket, 200, json);
                return;
            }
            if (segments.length == 6 && "input".equals(segments[5]) && "POST".equals(method)) {
                String input = optString(body, "input", null);
                if (input == null) { sendError(socket, 400, "Falta input"); return; }
                boolean ok = runtime.write(id, input);
                if (!ok) { sendError(socket, 404, "Session not found or finished"); return; }
                JSONObject json = new JSONObject();
                try { json.put("ok", true); } catch (Exception ignored) {}
                sendJson(socket, 200, json);
                return;
            }
            if (segments.length == 6 && "output".equals(segments[5]) && "GET".equals(method)) {
                Session session = runtime.getSession(id);
                if (session == null) { sendError(socket, 404, "Session not found"); return; }
                JSONObject json = new JSONObject();
                try {
                    json.put("id", id);
                    json.put("output", runtime.read(id));
                } catch (Exception ignored) {}
                sendJson(socket, 200, json);
                return;
            }
        }
        sendError(socket, 404, "Route not found");
    }

    private void createSession(Socket socket, String body) throws IOException {
        String distroId = optString(body, "distro", null);
        if (distroId == null) { sendError(socket, 400, "Falta distro"); return; }
        Distro distro = DistroRegistry.get(distroId);
        if (distro == null) { sendError(socket, 400, "Unknown distribution"); return; }
        if (!runtime.isDistroInstalled(distroId)) {
            sendError(socket, 409, "The distribution is not installed");
            return;
        }
        String name = optString(body, "name", null);
        String command = optString(body, "command", null);
        try {
            Session session = runtime.createSession(distroId, name, command);
            sendJson(socket, 201, sessionJson(session));
        } catch (Exception e) {
            sendError(socket, 500, "Could not create the session: " + e.getMessage());
        }
    }

    private JSONObject statusJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("name", "ALR");
            json.put("version", LinuxRuntime.VERSION);
            json.put("pid", android.os.Process.myPid());
            json.put("uptimeMs", System.currentTimeMillis() - runtime.getStartedAt());
            json.put("apiPort", getPort());
            json.put("loopbackOnly", true);
            List<Distro> installed = runtime.getInstalledDistros();
            json.put("installedDistros", installed.size());
            json.put("sessions", runtime.getSessions().size());
            json.put("runningSessions", runtime.getSessionManager().getRunningCount());
        } catch (Exception ignored) {}
        return json;
    }

    private JSONArray distrosJson() {
        JSONArray array = new JSONArray();
        for (Distro distro : DistroRegistry.all()) {
            JSONObject json = new JSONObject();
            try {
                json.put("id", distro.id);
                json.put("name", distro.displayName);
                json.put("version", distro.version);
                json.put("arch", "arm64");
                json.put("installed", runtime.isDistroInstalled(distro.id));
                json.put("installing", runtime.isDistroInstalling(distro.id));
                json.put("packageManager", distro.packageManager);
                json.put("sizeBytes", runtime.getStorage().getDistroSize(distro.id));
            } catch (Exception ignored) {}
            array.put(json);
        }
        return array;
    }

    private JSONArray sessionsJson() {
        JSONArray array = new JSONArray();
        for (Session session : runtime.getSessions()) array.put(sessionJson(session));
        return array;
    }

    private static JSONObject sessionJson(Session session) {
        JSONObject json = new JSONObject();
        try {
            json.put("id", session.id);
            json.put("name", session.name);
            json.put("distro", session.distroId);
            json.put("distroName", session.distroName);
            json.put("running", session.isRunning());
            json.put("exited", session.exited);
            json.put("exitCode", session.exitCode);
            json.put("pid", session.pid);
            json.put("createdAt", session.createdAt);
            json.put("command", session.command == null ? JSONObject.NULL : session.command);
        } catch (Exception ignored) {}
        return json;
    }

    private static String optString(String body, String key, String fallback) {
        if (body == null || body.trim().isEmpty()) return fallback;
        try {
            JSONObject json = new JSONObject(body);
            if (!json.has(key) || json.isNull(key)) return fallback;
            return json.getString(key);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static void sendJson(Socket socket, int status, JSONObject body) throws IOException {
        send(socket, status, body.toString());
    }

    private static void sendJson(Socket socket, int status, JSONArray body) throws IOException {
        send(socket, status, body.toString());
    }

    private static void sendError(Socket socket, int status, String message) throws IOException {
        JSONObject json = new JSONObject();
        try { json.put("error", message); } catch (Exception ignored) {}
        send(socket, status, json.toString());
    }

    private static void send(Socket socket, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String reason;
        switch (status) {
            case 200: reason = "OK"; break;
            case 201: reason = "Created"; break;
            case 400: reason = "Bad Request"; break;
            case 401: reason = "Unauthorized"; break;
            case 404: reason = "Not Found"; break;
            case 409: reason = "Conflict"; break;
            case 413: reason = "Payload Too Large"; break;
            default: reason = "Internal Server Error"; break;
        }
        OutputStream out = socket.getOutputStream();
        String head = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') out.write(c);
            if (out.size() > 8192) throw new IOException("Línea demasiado larga");
        }
        if (c == -1 && out.size() == 0) return null;
        return out.toString("UTF-8");
    }

    private static boolean safeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}
