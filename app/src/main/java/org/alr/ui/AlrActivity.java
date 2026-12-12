package org.alr.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.alr.R;
import org.alr.core.LinuxRuntime;
import org.alr.util.LocaleHelper;
import org.alr.util.Prefs;

/** Base activity that applies the selected language and theme before inflation. */
public abstract class AlrActivity extends Activity {
    /** Marker tag: views carrying it keep their own typeface. */
    public static final String TAG_KEEP_FONT = "alr:keep_font";

    protected LinuxRuntime runtime;
    protected Prefs prefs;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (refreshOnLocaleChange() && LocaleHelper.consumeChanged()) recreate();
    }

    /** Whether this screen should rebuild itself when the language changes elsewhere. */
    protected boolean refreshOnLocaleChange() { return true; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = new Prefs(this);
        setTheme(themeRes());
        super.onCreate(savedInstanceState);
        runtime = LinuxRuntime.initialize(getApplicationContext());
    }

    /** Resolves the palette preference into a concrete theme resource. */
    protected int themeRes() {
        int fallback = prefs.isLightTheme() ? R.style.Theme_ALR_Light : R.style.Theme_ALR_Dark;
        String style = prefs.getThemeStyle();
        if (style == null) return fallback;
        switch (style) {
            case "amoled": return R.style.Theme_ALR_Palette_Amoled;
            case "ocean": return R.style.Theme_ALR_Palette_Ocean;
            case "nord": return R.style.Theme_ALR_Palette_Nord;
            case "gruvbox": return R.style.Theme_ALR_Palette_Gruvbox;
            case "solarized": return R.style.Theme_ALR_Palette_Solarized;
            case "paper": return R.style.Theme_ALR_Palette_Paper;
            default: return fallback;
        }
    }

    /** Typeface for the selected font family, or null when the platform default is wanted. */
    protected Typeface fontTypeface() {
        String family = prefs.getFontFamily();
        if (family == null || family.isEmpty() || "default".equals(family)) return null;
        switch (family) {
            case "sans-serif": return Typeface.SANS_SERIF;
            case "serif": return Typeface.SERIF;
            case "monospace": return Typeface.MONOSPACE;
            default: return null;
        }
    }

    @Override
    public void onContentChanged() {
        super.onContentChanged();
        if (prefs == null) return;
        Typeface typeface = fontTypeface();
        if (typeface != null) applyTypeface(getWindow().getDecorView(), typeface);
    }

    private static void applyTypeface(View view, Typeface typeface) {
        if (TAG_KEEP_FONT.equals(view.getTag())) return;
        if (view instanceof TextView) ((TextView) view).setTypeface(typeface);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyTypeface(group.getChildAt(i), typeface);
            }
        }
    }

    protected void recreateForTheme() {
        recreate();
    }
}
