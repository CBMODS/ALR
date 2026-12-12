package org.alr.session;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;

import org.alr.R;
import org.alr.distro.Distro;
import org.alr.distro.DistroManager;
import org.alr.distro.RootfsConfigurator;
import org.alr.storage.RuntimeAssets;
import org.alr.storage.Storage;
import org.alr.util.IOUtils;
import org.alr.util.LocaleHelper;
import org.alr.util.Prefs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Owns every TerminalSession. The manager is process-wide and is kept alive by
 * SessionService, so switching tabs or activities never kills a shell.
 */
public final class SessionManager {

    private static final String TAG = "ALR-Session";
    /** Guest path where the mprotect shim is installed inside every rootfs. */
    private static final String GUEST_SHIM = "/run/alr/fixexec.so";

    public interface Listener {
        void onSessionsChanged();
        void onSessionOutput(String sessionId);
        void onSessionFinished(String sessionId);
        void onSessionTitleChanged(String sessionId);
        void onPasteRequested(String sessionId);
    }

    private final Context context;
    private final Storage storage;
    private final RuntimeAssets runtimeAssets;
    private final DistroManager distroManager;
    private final Prefs prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final Map<String, Session> byHandle = new LinkedHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final SessionClient client = new SessionClient();
    private boolean restored;

    public SessionManager(Context context, Storage storage, RuntimeAssets runtimeAssets,
                          DistroManager distroManager, Prefs prefs) {
        this.context = context.getApplicationContext();
        this.storage = storage;
        this.runtimeAssets = runtimeAssets;
        this.distroManager = distroManager;
        this.prefs = prefs;
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(Listener listener) { listeners.remove(listener); }

    public synchronized List<Session> getSessions() {
        return new ArrayList<>(sessions.values());
    }

    public synchronized Session getSession(String id) {
        return sessions.get(id);
    }

    public synchronized boolean hasSessions() { return !sessions.isEmpty(); }

    public synchronized int getRunningCount() {
        int count = 0;
        for (Session s : sessions.values()) if (s.isRunning()) count++;
        return count;
    }

    public synchronized Session createSession(String distroId, String name, String command)
            throws IOException {
        Distro distro = org.alr.distro.DistroRegistry.get(distroId);
        if (distro == null) throw new IOException(str(R.string.unknown_distro, distroId));
        if (!distroManager.isInstalled(distroId)) {
            throw new IOException(str(R.string.no_distro_installed, distro.displayName));
        }
        runtimeAssets.ensureExtracted();
        File rootfs = storage.getDistroDir(distroId);
        File tmp = storage.getTmpDir();
        if (!tmp.isDirectory() && !tmp.mkdirs()) throw new IOException("Cannot create the temporary directory");
        try {
            new RootfsConfigurator(context).refreshNetwork(rootfs);
        } catch (IOException e) {
            Log.w(TAG, "Could not refresh the network configuration", e);
        }

        String shell = resolveShell(rootfs, distro.defaultShell);
        List<String> args = new ArrayList<>();
        args.add(runtimeAssets.getProot().getAbsolutePath());
        args.add("--link2symlink");
        args.add("--kill-on-exit");
        args.add("-0");
        args.add("-r");
        args.add(rootfs.getAbsolutePath());
        args.add("-b");
        args.add("/dev");
        args.add("-b");
        args.add("/proc");
        args.add("-b");
        args.add("/sys");
        args.add("-b");
        args.add("/dev/urandom:/dev/random");
        args.add("-b");
        args.add("/dev/null:/dev/null");
        addSharedStorageBinds(args, rootfs);
        String guestShim = installFixexec(rootfs);
        args.add("-w");
        args.add("/root");
        args.add("/usr/bin/env");
        args.add("-i");
        args.add("HOME=/root");
        args.add("PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        args.add("TERM=xterm-256color");
        args.add("LANG=C.UTF-8");
        args.add("LC_ALL=C.UTF-8");
        args.add("USER=root");
        args.add("LOGNAME=root");
        args.add("SHELL=" + shell);
        if (guestShim != null) args.add("LD_PRELOAD=" + guestShim);
        args.add(shell);
        if (command != null && command.length() > 0) {
            args.add("-lc");
            args.add(command);
        } else {
            args.add("-l");
        }

        String id = newId();
        String sessionName = (name == null || name.trim().isEmpty()) ? autoName(distro) : name.trim();
        Session session = new Session(id, distro.id, distro.displayName, sessionName,
                command, System.currentTimeMillis());

        List<String> env = new ArrayList<>();
        env.add("PROOT_LOADER=" + runtimeAssets.getLoader().getAbsolutePath());
        env.add("PROOT_TMP_DIR=" + tmp.getAbsolutePath());
        env.add("LD_LIBRARY_PATH=" + runtimeAssets.getRuntimeDir().getAbsolutePath());
        env.add("TMPDIR=" + tmp.getAbsolutePath());
        env.add("HOME=/root");
        env.add("PATH=/system/bin:/system/xbin:/sbin:/usr/sbin:/usr/bin");
        env.add("ANDROID_ROOT=/system");
        env.add("ANDROID_DATA=/data");
        if (prefs.compatMode()) env.add("PROOT_NO_SECCOMP=1");

        TerminalSession terminal = new TerminalSession(
                runtimeAssets.getProot().getAbsolutePath(),
                context.getFilesDir().getAbsolutePath(),
                args.toArray(new String[0]),
                env.toArray(new String[0]),
                5000,
                client);
        terminal.mSessionName = sessionName;
        session.terminal = terminal;
        sessions.put(id, session);
        byHandle.put(terminal.mHandle, session);

        try {
            terminal.initializeEmulator(80, 24, 8, 16);
            session.pid = terminal.getPid();
        } catch (RuntimeException e) {
            sessions.remove(id);
            byHandle.remove(terminal.mHandle);
            throw new IOException(str(R.string.proot_start_error, e.getMessage()), e);
        }

        prefs.setCleanShutdown(false);
        persistLocked();
        notifyChanged();
        return session;
    }

    public synchronized boolean closeSession(String id) {
        Session session = sessions.remove(id);
        if (session == null) return false;
        session.closing = true;
        if (session.terminal != null) {
            byHandle.remove(session.terminal.mHandle);
            final int pid = session.terminal.getPid();
            if (pid > 0) {
                try {
                    android.system.Os.kill(pid, android.system.OsConstants.SIGTERM);
                } catch (Exception ignored) {
                }
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            android.system.Os.kill(pid, android.system.OsConstants.SIGKILL);
                        } catch (Exception ignored) {
                        }
                    }
                }, 1500);
            }
        }
        session.exited = true;
        persistLocked();
        notifyChanged();
        return true;
    }

    public synchronized Session restartSession(String id) throws IOException {
        Session old = sessions.get(id);
        if (old == null) throw new IOException(str(R.string.session_not_found));
        String name = old.name;
        String distro = old.distroId;
        String command = old.command;
        closeSession(id);
        return createSession(distro, name, command);
    }

    public synchronized boolean renameSession(String id, String newName) {
        Session session = sessions.get(id);
        if (session == null || newName == null || newName.trim().isEmpty()) return false;
        session.name = newName.trim();
        if (session.terminal != null) session.terminal.mSessionName = session.name;
        persistLocked();
        notifyChanged();
        return true;
    }

    public synchronized void stopAll() {
        List<String> ids = new ArrayList<>(sessions.keySet());
        for (String id : ids) closeSession(id);
        prefs.setCleanShutdown(true);
        prefs.setSessionsState("[]");
        notifyChanged();
    }

    public boolean write(String id, String data) {
        Session session;
        synchronized (this) { session = sessions.get(id); }
        if (session == null || session.terminal == null || session.exited) return false;
        byte[] bytes = data.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        session.terminal.write(bytes, 0, bytes.length);
        return true;
    }

    public boolean writeBytes(String id, byte[] data) {
        Session session;
        synchronized (this) { session = sessions.get(id); }
        if (session == null || session.terminal == null || session.exited) return false;
        session.terminal.write(data, 0, data.length);
        return true;
    }

    public String read(String id) {
        Session session;
        synchronized (this) { session = sessions.get(id); }
        if (session == null) return "";
        return session.readTranscript();
    }

    public synchronized void persist() { persistLocked(); }

    /** Removes a session whose process ended on its own. */
    private void removeFinished(Session session) {
        synchronized (this) {
            if (sessions.get(session.id) != session) return;
            sessions.remove(session.id);
            if (session.terminal != null) byHandle.remove(session.terminal.mHandle);
            persistLocked();
        }
    }

    private void persistLocked() {
        JSONArray array = new JSONArray();
        for (Session session : sessions.values()) {
            if (session.exited || session.closing) continue;
            array.put(session.toJson());
        }
        prefs.setSessionsState(array.toString());
        prefs.setCleanShutdown(array.length() == 0);
    }

    /** Recreates shells that were running when the process was killed. */
    public synchronized void restoreIfNeeded() {
        if (restored) return;
        restored = true;
        if (!prefs.restoreSessions() || prefs.cleanShutdown()) return;
        String state = prefs.getSessionsState();
        if (state == null || state.trim().isEmpty() || "[]".equals(state.trim())) return;
        try {
            JSONArray array = new JSONArray(state);
            for (int i = 0; i < array.length(); i++) {
                JSONObject json = array.optJSONObject(i);
                if (json == null) continue;
                String distroId = json.optString("distro", null);
                if (distroId == null || !distroManager.isInstalled(distroId)) continue;
                String name = json.optString("name", null);
                String command = json.optString("command", null);
                if ("null".equals(command)) command = null;
                try {
                    createSession(distroId, name, command);
                    Log.i(TAG, "Session restored: " + name + " (" + distroId + ")");
                } catch (Exception e) {
                    Log.w(TAG, "Could not restore session " + name, e);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Estado de sesiones corrupto", e);
        }
        persistLocked();
        notifyChanged();
    }

    private String resolveShell(File rootfs, String preferred) {
        if (preferred != null && new File(rootfs, preferred.replaceFirst("^/", "")).isFile()) return preferred;
        if (new File(rootfs, "bin/bash").isFile()) return "/bin/bash";
        return "/bin/sh";
    }

    /** Bind the Android shared storage into the Linux rootfs when it is available. */
    private void addSharedStorageBinds(List<String> args, File rootfs) {
        File primary = new File("/storage/emulated/0");
        if (primary.isDirectory()) {
            addBind(args, rootfs, primary, "/sdcard");
            addBind(args, rootfs, primary, "/mnt/sdcard");
            addBind(args, rootfs, primary, "/storage/emulated/0");
        }
        File storage = new File("/storage");
        File[] volumes = storage.listFiles();
        if (volumes != null) {
            for (File volume : volumes) {
                String name = volume.getName();
                if (!volume.isDirectory() || "emulated".equals(name) || "self".equals(name)) continue;
                if (!name.matches("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) continue;
                addBind(args, rootfs, volume, volume.getAbsolutePath());
            }
        }
    }

    private static void addBind(List<String> args, File rootfs, File host, String guest) {
        if (!host.isDirectory()) return;
        File target = new File(rootfs, guest.replaceFirst("^/+", ""));
        if (!target.isDirectory() && !target.mkdirs()) return;
        args.add("-b");
        args.add(host.getAbsolutePath() + ":" + guest);
    }

    /**
     * Copies the mprotect shim into the guest rootfs so the JVM can map JIT pages as
     * executable. Returns the guest path to preload, or null when it cannot be installed.
     */
    private String installFixexec(File rootfs) {
        File source = runtimeAssets.getFixexec();
        if (!source.isFile() || source.length() == 0) return null;
        File dir = new File(rootfs, "run/alr");
        File target = new File(dir, "fixexec.so");
        File temp = new File(dir, "fixexec.so.tmp");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
            InputStream in = new FileInputStream(source);
            try {
                OutputStream out = new FileOutputStream(temp);
                try {
                    IOUtils.copy(in, out);
                } finally {
                    out.close();
                }
            } finally {
                in.close();
            }
            if (!temp.renameTo(target)) {
                target.delete();
                if (!temp.renameTo(target)) throw new IOException("Cannot rename " + temp);
            }
        } catch (IOException e) {
            temp.delete();
            Log.w(TAG, "Could not install the mprotect shim", e);
            return null;
        }
        setExecutable(target);
        return GUEST_SHIM;
    }

    private void setExecutable(File file) {
        try {
            if (!file.setExecutable(true, false)) {
                Runtime.getRuntime().exec(new String[]{
                        "chmod", "0755", file.getAbsolutePath()}).waitFor();
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not mark " + file.getName() + " executable", e);
        }
    }

    private String str(int resId, Object... args) {
        Context localized = LocaleHelper.wrap(context);
        return args.length == 0 ? localized.getString(resId) : localized.getString(resId, args);
    }

    /** Releases terminal scrollback under memory pressure (called from Application.onTrimMemory). */
    public void trimMemory() {
        List<Session> copy;
        synchronized (this) {
            copy = new ArrayList<>(sessions.values());
        }
        for (Session session : copy) {
            try {
                TerminalSession terminal = session.terminal;
                if (terminal == null || terminal.getEmulator() == null) continue;
                terminal.getEmulator().getScreen().clearTranscript();
            } catch (Exception ignored) {
            }
        }
    }

    private String autoName(Distro distro) {
        int count = 1;
        for (Session s : sessions.values()) {
            if (s.distroId.equals(distro.id)) count++;
        }
        return distro.displayName.split(" ")[0] + " " + count;
    }

    private static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private void notifyChanged() {
        for (Listener listener : listeners) {
            try { listener.onSessionsChanged(); } catch (Exception e) { Log.w(TAG, "listener", e); }
        }
    }

    private Session findByHandle(String handle) {
        synchronized (this) { return byHandle.get(handle); }
    }

    private final class SessionClient implements TerminalSessionClient {
        @Override public void onTextChanged(TerminalSession changedSession) {
            Session session = findByHandle(changedSession.mHandle);
            if (session == null) return;
            for (Listener listener : listeners) {
                try { listener.onSessionOutput(session.id); } catch (Exception ignored) {}
            }
        }

        @Override public void onTitleChanged(TerminalSession changedSession) {
            Session session = findByHandle(changedSession.mHandle);
            if (session == null) return;
            for (Listener listener : listeners) {
                try { listener.onSessionTitleChanged(session.id); } catch (Exception ignored) {}
            }
        }

        @Override public void onSessionFinished(TerminalSession finishedSession) {
            Session session = findByHandle(finishedSession.mHandle);
            if (session == null) return;
            session.exited = true;
            session.exitCode = finishedSession.getExitStatus();
            // A shell that exits (`exit`, one-shot command, crash) must disappear from the
            // session list and stop the foreground service when it was the last one.
            removeFinished(session);
            for (Listener listener : listeners) {
                try { listener.onSessionFinished(session.id); } catch (Exception ignored) {}
            }
            notifyChanged();
        }

        @Override public void onCopyTextToClipboard(TerminalSession session, final String text) {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    try {
                        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("ALR", text));
                    } catch (Exception ignored) {}
                }
            });
        }

        @Override public void onPasteTextFromClipboard(TerminalSession session) {
            Session s = findByHandle(session.mHandle);
            if (s == null) return;
            for (Listener listener : listeners) {
                try { listener.onPasteRequested(s.id); } catch (Exception ignored) {}
            }
        }

        @Override public void onBell(TerminalSession session) {}
        @Override public void onColorsChanged(TerminalSession session) {}
        @Override public void onTerminalCursorStateChange(boolean state) {}
        @Override public void setTerminalShellPid(TerminalSession session, int pid) {
            Session s = findByHandle(session.mHandle);
            if (s != null) s.pid = pid;
        }
        @Override public Integer getTerminalCursorStyle() { return null; }
        @Override public void logError(String tag, String message) { Log.e(tag, message); }
        @Override public void logWarn(String tag, String message) { Log.w(tag, message); }
        @Override public void logInfo(String tag, String message) { Log.i(tag, message); }
        @Override public void logDebug(String tag, String message) { Log.d(tag, message); }
        @Override public void logVerbose(String tag, String message) { Log.v(tag, message); }
        @Override public void logStackTraceWithMessage(String tag, String message, Exception e) { Log.e(tag, message, e); }
        @Override public void logStackTrace(String tag, Exception e) { Log.e(tag, "stack", e); }
    }
}
