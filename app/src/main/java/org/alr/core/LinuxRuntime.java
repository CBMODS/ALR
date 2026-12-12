package org.alr.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.alr.api.HttpApiServer;
import org.alr.distro.Distro;
import org.alr.distro.DistroManager;
import org.alr.distro.DistroRegistry;
import org.alr.distro.RootfsConfigurator;
import org.alr.session.Session;
import org.alr.session.SessionManager;
import org.alr.session.SessionService;
import org.alr.storage.RuntimeAssets;
import org.alr.storage.Storage;
import org.alr.util.LocaleHelper;
import org.alr.util.Prefs;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Public, UI-independent API for the ALR Linux runtime.
 *
 * <pre>
 *   LinuxRuntime.initialize(context);
 *   LinuxRuntime.get().installDistro("alpine", callback);
 *   LinuxRuntime.get().createSession("alpine");
 *   LinuxRuntime.get().execute(sessionId, "uname -m");
 * </pre>
 */
public final class LinuxRuntime {
    public static final String VERSION = "1.0.0";
    private static final String TAG = "ALR-Runtime";
    /** Bump when RootfsConfigurator.repair() must run against existing installs. */
    private static final int CONFIG_VERSION = 2;

    private static volatile LinuxRuntime instance;

    private final Context context;
    private final Prefs prefs;
    private final Storage storage;
    private final RuntimeAssets runtimeAssets;
    private final DistroManager distroManager;
    private final SessionManager sessionManager;
    private final HttpApiServer httpApiServer;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<RuntimeListener> listeners = new CopyOnWriteArrayList<>();
    private final long startedAt = System.currentTimeMillis();
    private volatile boolean initialized;

    private LinuxRuntime(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = new Prefs(this.context);
        this.storage = new Storage(this.context);
        this.runtimeAssets = new RuntimeAssets(this.context, storage);
        this.distroManager = new DistroManager(this.context, storage);
        this.sessionManager = new SessionManager(this.context, storage, runtimeAssets, distroManager, prefs);
        this.httpApiServer = new HttpApiServer(this);
        this.sessionManager.addListener(new SessionManager.Listener() {
            @Override public void onSessionsChanged() {
                SessionService.updateNotification(context);
                fireSessionsChanged();
            }
            @Override public void onSessionOutput(String sessionId) {
                fireSessionOutput(sessionId);
            }
            @Override public void onSessionFinished(String sessionId) {
                fireSessionFinished(sessionId);
            }
            @Override public void onSessionTitleChanged(String sessionId) {
                fireSessionsChanged();
            }
            @Override public void onPasteRequested(String sessionId) {
                firePasteRequested(sessionId);
            }
        });
    }

    public static LinuxRuntime initialize(Context context) {
        LinuxRuntime local = instance;
        if (local == null) {
            synchronized (LinuxRuntime.class) {
                local = instance;
                if (local == null) {
                    local = new LinuxRuntime(context);
                    instance = local;
                }
            }
        }
        local.start();
        return local;
    }

    public static LinuxRuntime get() {
        LinuxRuntime local = instance;
        if (local == null) throw new IllegalStateException("LinuxRuntime.initialize() was not called");
        return local;
    }

    public static boolean isInitialized() { return instance != null && instance.initialized; }

    private void start() {
        if (initialized) return;
        initialized = true;
        try {
            runtimeAssets.ensureExtracted();
        } catch (IOException e) {
            Log.e(TAG, "Could not extract the PRoot runtime", e);
            fireError("Could not prepare PRoot: " + e.getMessage(), e);
        }
        runOnMainSync(new Runnable() {
            @Override public void run() {
                sessionManager.restoreIfNeeded();
            }
        });
        if (sessionManager.hasSessions()) {
            try { SessionService.ensureStarted(context); } catch (Exception e) {
                Log.w(TAG, "Could not start the session service", e);
            }
        }
        if (prefs.apiEnabled()) {
            try { httpApiServer.start(); } catch (Exception e) { Log.w(TAG, "HTTP API not started", e); }
        }
        repairConfigurations();
        fireReady();
    }

    /**
     * Applies configuration migrations to already installed rootfs images. Runs once
     * per CONFIG_VERSION on a daemon thread so startup is never blocked by disk I/O.
     */
    private void repairConfigurations() {
        if (prefs.getConfigVersion() >= CONFIG_VERSION) return;
        Thread thread = new Thread("ALR-ConfigRepair") {
            @Override public void run() {
                RootfsConfigurator configurator = new RootfsConfigurator(context);
                try {
                    for (Distro distro : distroManager.getInstalledDistros()) {
                        try {
                            configurator.repair(storage.getDistroDir(distro.id), distro);
                        } catch (IOException e) {
                            Log.w(TAG, "Could not repair " + distro.id + ": " + e.getMessage());
                        }
                    }
                } finally {
                    prefs.setConfigVersion(CONFIG_VERSION);
                }
            }
        };
        thread.setDaemon(true);
        thread.start();
    }

    // ------------------------------------------------------------------ listeners

    public void addListener(RuntimeListener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(RuntimeListener listener) { listeners.remove(listener); }

    private void fireReady() {
        mainHandler.post(new Runnable() { @Override public void run() {
            for (RuntimeListener l : listeners) l.onRuntimeReady();
        }});
    }

    private void fireSessionsChanged() {
        mainHandler.post(new Runnable() { @Override public void run() {
            for (RuntimeListener l : listeners) l.onSessionsChanged();
        }});
    }

    private void fireSessionOutput(final String id) {
        mainHandler.post(new Runnable() { @Override public void run() {
            for (RuntimeListener l : listeners) l.onSessionOutput(id);
        }});
    }

    private void fireSessionFinished(final String id) {
        mainHandler.post(new Runnable() { @Override public void run() {
            for (RuntimeListener l : listeners) l.onSessionFinished(id);
        }});
    }

    private void firePasteRequested(final String id) {
        mainHandler.post(new Runnable() { @Override public void run() {
            for (RuntimeListener l : listeners) l.onPasteRequested(id);
        }});
    }

    private void fireError(final String message, final Throwable error) {
        mainHandler.post(new Runnable() { @Override public void run() {
            for (RuntimeListener l : listeners) l.onRuntimeError(message, error);
        }});
    }

    // ------------------------------------------------------------------ distros

    public List<Distro> getInstalledDistros() { return distroManager.getInstalledDistros(); }

    public boolean isDistroInstalled(String id) { return distroManager.isInstalled(id); }

    public boolean isDistroInstalling(String id) { return distroManager.isInstalling(id); }

    public void installDistro(final String distroId, final boolean force) {
        final Distro distro = DistroRegistry.get(distroId);
        if (distro == null) {
            fireError("Unknown distribution: " + distroId, null);
            return;
        }
        distroManager.install(distro, force, new DistroManager.InstallCallback() {
            @Override public void onProgress(final String id, final String stage, final int percent,
                                             final long done, final long total) {
                mainHandler.post(new Runnable() { @Override public void run() {
                    for (RuntimeListener l : listeners)
                        l.onDistroInstallProgress(id, stage, percent, done, total);
                }});
            }
            @Override public void onComplete(final String id, Distro d) {
                mainHandler.post(new Runnable() { @Override public void run() {
                    for (RuntimeListener l : listeners) l.onDistroInstalled(id);
                }});
            }
            @Override public void onError(final String id, final String message, final Throwable e) {
                mainHandler.post(new Runnable() { @Override public void run() {
                    for (RuntimeListener l : listeners) {
                        l.onDistroInstallError(id, message);
                        l.onRuntimeError(message, e);
                    }
                }});
            }
        });
    }

    public void installDistro(String distroId) { installDistro(distroId, false); }

    public void cancelInstall(String distroId) { distroManager.cancelInstall(distroId); }

    public void removeDistro(final String distroId) {
        runOnMainSync(new Runnable() {
            @Override public void run() {
                for (Session session : sessionManager.getSessions()) {
                    if (session.distroId.equals(distroId)) sessionManager.closeSession(session.id);
                }
                SessionService.stopIfEmpty(context);
            }
        });
        distroManager.remove(distroId);
    }

    // ------------------------------------------------------------------ sessions

    public Session createSession(final String distroId) throws IOException {
        return createSession(distroId, null, null);
    }

    public Session createSession(final String distroId, final String name, final String command)
            throws IOException {
        final Object[] result = new Object[1];
        final IOException[] error = new IOException[1];
        runOnMainSync(new Runnable() {
            @Override public void run() {
                try {
                    Session session = sessionManager.createSession(distroId, name, command);
                    result[0] = session;
                    try { SessionService.ensureStarted(context); } catch (Exception e) {
                        Log.w(TAG, "Could not start the session service", e);
                    }
                    fireSessionCreated(session);
                } catch (IOException e) {
                    error[0] = e;
                } catch (RuntimeException e) {
                    error[0] = new IOException(e.getMessage(), e);
                }
            }
        });
        if (error[0] != null) throw error[0];
        if (result[0] == null) throw new IOException("Could not create the session");
        return (Session) result[0];
    }

    private void fireSessionCreated(final Session session) {
        for (RuntimeListener l : listeners) l.onSessionCreated(session);
    }

    public void closeSession(final String sessionId) {
        runOnMainSync(new Runnable() {
            @Override public void run() {
                sessionManager.closeSession(sessionId);
                SessionService.updateNotification(context);
                SessionService.stopIfEmpty(context);
            }
        });
    }

    public void renameSession(String sessionId, String name) {
        sessionManager.renameSession(sessionId, name);
    }

    public Session restartSession(String sessionId) throws IOException {
        final Session[] result = new Session[1];
        final IOException[] error = new IOException[1];
        runOnMainSync(new Runnable() {
            @Override public void run() {
                try {
                    result[0] = sessionManager.restartSession(sessionId);
                    try { SessionService.ensureStarted(context); } catch (Exception e) {
                        Log.w(TAG, "Could not start the session service", e);
                    }
                } catch (IOException e) {
                    error[0] = e;
                }
            }
        });
        if (error[0] != null) throw error[0];
        return result[0];
    }

    public boolean execute(String sessionId, String command) {
        if (command == null) return false;
        return sessionManager.write(sessionId, command + "\n");
    }

    public boolean write(String sessionId, String input) {
        return sessionManager.write(sessionId, input);
    }

    public boolean writeBytes(String sessionId, byte[] data) {
        return sessionManager.writeBytes(sessionId, data);
    }

    public String read(final String sessionId) {
        final String[] out = new String[1];
        runOnMainSync(new Runnable() {
            @Override public void run() { out[0] = sessionManager.read(sessionId); }
        });
        return out[0] == null ? "" : out[0];
    }

    public List<Session> getSessions() { return sessionManager.getSessions(); }

    public Session getSession(String id) { return sessionManager.getSession(id); }

    public void stopAll() {
        runOnMainSync(new Runnable() {
            @Override public void run() {
                sessionManager.stopAll();
                SessionService.updateNotification(context);
                SessionService.stopIfEmpty(context);
            }
        });
    }

    // ------------------------------------------------------------------ http api

    public void startHttpApi() throws IOException {
        prefs.setApiEnabled(true);
        httpApiServer.start();
    }

    public void stopHttpApi() {
        prefs.setApiEnabled(false);
        httpApiServer.stop();
    }

    public boolean isHttpApiRunning() { return httpApiServer.isRunning(); }

    public int getHttpApiPort() { return httpApiServer.getPort(); }

    public String getApiToken() { return prefs.getApiToken(); }

    public void regenerateApiToken() {
        prefs.regenerateApiToken();
        httpApiServer.restartIfRunning();
    }

    // ------------------------------------------------------------------ misc

    public Context getContext() { return context; }
    public Prefs getPrefs() { return prefs; }
    public Storage getStorage() { return storage; }
    public RuntimeAssets getRuntimeAssets() { return runtimeAssets; }
    public SessionManager getSessionManager() { return sessionManager; }
    public DistroManager getDistroManager() { return distroManager; }
    public long getStartedAt() { return startedAt; }

    public void runOnMainSync(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
            return;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        final RuntimeException[] thrown = new RuntimeException[1];
        mainHandler.post(new Runnable() {
            @Override public void run() {
                try { runnable.run(); }
                catch (RuntimeException e) { thrown[0] = e; }
                finally { latch.countDown(); }
            }
        });
        try {
            if (!latch.await(30, TimeUnit.SECONDS)) throw new IllegalStateException("Main thread timeout");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
        if (thrown[0] != null) throw thrown[0];
    }
}
