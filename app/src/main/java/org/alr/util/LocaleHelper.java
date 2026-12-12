package org.alr.util;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Applies the user-selected language to a context and tracks pending refreshes. */
public final class LocaleHelper {

    private static final AtomicBoolean refreshPending = new AtomicBoolean(false);

    private LocaleHelper() {}

    /** Wraps {@code base} with the selected locale, or returns it unchanged for the system default. */
    public static Context wrap(Context base) {
        if (base == null) return null;
        String language = new Prefs(base).getLanguage();
        if (language == null || language.isEmpty()
                || Prefs.LANGUAGE_SYSTEM.equals(language)) {
            return base;
        }
        Locale locale = new Locale(language);
        Locale.setDefault(locale);
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        return base.createConfigurationContext(configuration);
    }

    /** Marks that a language change happened and every visible screen should refresh. */
    public static void markChanged() { refreshPending.set(true); }

    /** Returns true once after a language change, then clears the flag. */
    public static boolean consumeChanged() { return refreshPending.getAndSet(false); }
}