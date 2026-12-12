package org.alr.util;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/** Typed access to ALR preferences. */
public final class Prefs {
    private static final String NAME = "alr_prefs";

    public static final String KEY_THEME_LIGHT = "theme_light";
    public static final String KEY_FONT_SIZE = "font_size";
    public static final String KEY_RESTORE_SESSIONS = "restore_sessions";
    public static final String KEY_COMPAT_MODE = "compat_mode";
    public static final String KEY_API_ENABLED = "api_enabled";
    public static final String KEY_API_PORT = "api_port";
    public static final String KEY_API_TOKEN = "api_token";
    public static final String KEY_SESSIONS_STATE = "sessions_state";
    public static final String KEY_CLEAN_SHUTDOWN = "clean_shutdown";
    public static final String KEY_KEEP_AWAKE = "keep_awake";
    public static final String KEY_LAST_DISTRO = "last_distro";
    public static final String KEY_INSTALLED_VERSION = "installed_runtime_version";
    public static final String KEY_THEME_STYLE = "theme_style";
    public static final String KEY_FONT_FAMILY = "font_family";
    public static final String KEY_TERMINAL_BG = "terminal_bg";
    public static final String KEY_TERMINAL_FG = "terminal_fg";
    public static final String KEY_LANGUAGE = "language";
    public static final String LANGUAGE_SYSTEM = "system";
    public static final String LANGUAGE_ENGLISH = "en";
    public static final String LANGUAGE_SPANISH = "es";

    private final SharedPreferences prefs;

    public Prefs(Context context) {
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        prefs = app.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public boolean isLightTheme() { return prefs.getBoolean(KEY_THEME_LIGHT, false); }
    public void setLightTheme(boolean value) { prefs.edit().putBoolean(KEY_THEME_LIGHT, value).apply(); }

    public int getFontSize() { return prefs.getInt(KEY_FONT_SIZE, 14); }
    public void setFontSize(int value) { prefs.edit().putInt(KEY_FONT_SIZE, Math.max(8, Math.min(32, value))).apply(); }

    public boolean restoreSessions() { return prefs.getBoolean(KEY_RESTORE_SESSIONS, true); }
    public void setRestoreSessions(boolean value) { prefs.edit().putBoolean(KEY_RESTORE_SESSIONS, value).apply(); }

    public boolean compatMode() { return prefs.getBoolean(KEY_COMPAT_MODE, false); }
    public void setCompatMode(boolean value) { prefs.edit().putBoolean(KEY_COMPAT_MODE, value).apply(); }

    public boolean keepAwake() { return prefs.getBoolean(KEY_KEEP_AWAKE, true); }
    public void setKeepAwake(boolean value) { prefs.edit().putBoolean(KEY_KEEP_AWAKE, value).apply(); }

    public boolean apiEnabled() { return prefs.getBoolean(KEY_API_ENABLED, false); }
    public void setApiEnabled(boolean value) { prefs.edit().putBoolean(KEY_API_ENABLED, value).apply(); }

    public static final String KEY_CONFIG_VERSION = "config_version";
    public int getConfigVersion() { return prefs.getInt(KEY_CONFIG_VERSION, 0); }
    public void setConfigVersion(int value) { prefs.edit().putInt(KEY_CONFIG_VERSION, value).apply(); }

    public int getApiPort() { return prefs.getInt(KEY_API_PORT, 8787); }
    public void setApiPort(int value) { prefs.edit().putInt(KEY_API_PORT, value).apply(); }

    public String getApiToken() {
        String token = prefs.getString(KEY_API_TOKEN, null);
        if (token == null || token.length() < 32) {
            token = newToken();
            prefs.edit().putString(KEY_API_TOKEN, token).apply();
        }
        return token;
    }

    public void regenerateApiToken() { prefs.edit().putString(KEY_API_TOKEN, newToken()).apply(); }

    public String getSessionsState() { return prefs.getString(KEY_SESSIONS_STATE, "[]"); }
    public void setSessionsState(String value) { prefs.edit().putString(KEY_SESSIONS_STATE, value).apply(); }

    public boolean cleanShutdown() { return prefs.getBoolean(KEY_CLEAN_SHUTDOWN, true); }
    public void setCleanShutdown(boolean value) { prefs.edit().putBoolean(KEY_CLEAN_SHUTDOWN, value).apply(); }

    public String getLastDistro() { return prefs.getString(KEY_LAST_DISTRO, null); }
    public void setLastDistro(String value) { prefs.edit().putString(KEY_LAST_DISTRO, value).apply(); }

    public String getInstalledRuntimeVersion() { return prefs.getString(KEY_INSTALLED_VERSION, ""); }
    public void setInstalledRuntimeVersion(String value) { prefs.edit().putString(KEY_INSTALLED_VERSION, value).apply(); }

    public String getLanguage() { return prefs.getString(KEY_LANGUAGE, LANGUAGE_SYSTEM); }
    public void setLanguage(String value) { prefs.edit().putString(KEY_LANGUAGE, value).apply(); }

    public String getThemeStyle() { return prefs.getString(KEY_THEME_STYLE, "default"); }
    public void setThemeStyle(String value) { prefs.edit().putString(KEY_THEME_STYLE, value).apply(); }

    public String getFontFamily() { return prefs.getString(KEY_FONT_FAMILY, "default"); }
    public void setFontFamily(String value) { prefs.edit().putString(KEY_FONT_FAMILY, value).apply(); }

    public String getTerminalBg() { return prefs.getString(KEY_TERMINAL_BG, ""); }
    public void setTerminalBg(String value) { prefs.edit().putString(KEY_TERMINAL_BG, value).apply(); }

    public String getTerminalFg() { return prefs.getString(KEY_TERMINAL_FG, ""); }
    public void setTerminalFg(String value) { prefs.edit().putString(KEY_TERMINAL_FG, value).apply(); }

    public SharedPreferences raw() { return prefs; }

    private static String newToken() {
        byte[] data = new byte[32];
        new SecureRandom().nextBytes(data);
        return Hex.encode(data);
    }
}
