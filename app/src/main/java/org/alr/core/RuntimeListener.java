package org.alr.core;

import org.alr.session.Session;

/** Events emitted by the ALR runtime. All callbacks are delivered on the main thread. */
public interface RuntimeListener {
    void onRuntimeReady();
    void onDistroInstallProgress(String distroId, String stage, int percent, long done, long total);
    void onDistroInstalled(String distroId);
    void onDistroInstallError(String distroId, String message);
    void onSessionCreated(Session session);
    void onSessionsChanged();
    void onSessionOutput(String sessionId);
    void onSessionFinished(String sessionId);
    void onPasteRequested(String sessionId);
    void onRuntimeError(String message, Throwable error);
}
