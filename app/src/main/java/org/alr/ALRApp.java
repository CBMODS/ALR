package org.alr;

import android.app.Application;
import android.content.Context;

import org.alr.core.LinuxRuntime;
import org.alr.util.LocaleHelper;

public final class ALRApp extends Application {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        LinuxRuntime.initialize(this);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Only drop scrollback when memory is actually tight. TRIM_MEMORY_UI_HIDDEN and
        // TRIM_MEMORY_BACKGROUND must not discard the user's transcript.
        if (level == TRIM_MEMORY_RUNNING_CRITICAL
                || level == TRIM_MEMORY_COMPLETE
                || level == TRIM_MEMORY_MODERATE) {
            trimSessions();
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        trimSessions();
    }

    private static void trimSessions() {
        try {
            if (LinuxRuntime.isInitialized()) {
                LinuxRuntime.get().getSessionManager().trimMemory();
            }
        } catch (Exception ignored) {
        }
    }
}
