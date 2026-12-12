package org.alr.ui;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.alr.R;

/**
 * Style picker: terminal-like colour palettes and interface font family.
 * Every change is applied by recreating the activity through the base class.
 */
public class StylesActivity extends AlrActivity {

    /** One selectable palette: preference id, label, base bg, accent, terminal bg, terminal fg. */
    private static final class Palette {
        final String id;
        final int label;
        final int bg;
        final int surface;
        final int accent;
        final int text;
        final int terminalBg;

        Palette(String id, int label, String bg, String surface, String accent, String text, String terminalBg) {
            this.id = id;
            this.label = label;
            this.bg = Color.parseColor(bg);
            this.surface = Color.parseColor(surface);
            this.accent = Color.parseColor(accent);
            this.text = Color.parseColor(text);
            this.terminalBg = Color.parseColor(terminalBg);
        }
    }

    private static final Palette[] PALETTES = {
            new Palette("default", R.string.style_palette_default,
                    "#0B0E11", "#151A20", "#00E5A0", "#E6EAF0", "#05080B"),
            new Palette("amoled", R.string.style_palette_amoled,
                    "#000000", "#0A0A0A", "#00E676", "#FFFFFF", "#000000"),
            new Palette("ocean", R.string.style_palette_ocean,
                    "#071620", "#0D2130", "#35C2E8", "#DCEAF2", "#05121A"),
            new Palette("nord", R.string.style_palette_nord,
                    "#2E3440", "#3B4252", "#88C0D0", "#ECEFF4", "#272C36"),
            new Palette("gruvbox", R.string.style_palette_gruvbox,
                    "#1D2021", "#282828", "#FABD2F", "#EBDBB2", "#1D2021"),
            new Palette("solarized", R.string.style_palette_solarized,
                    "#FDF6E3", "#EEE8D5", "#268BD2", "#586E75", "#FDF6E3"),
            new Palette("paper", R.string.style_palette_paper,
                    "#FAFAF7", "#F0F0EA", "#2F6F4E", "#2B2F2C", "#FFFFFF"),
    };

    /** Font list: preference id, label, preview family. */
    private static final String[] FONT_IDS = {"default", "sans-serif", "serif", "monospace"};
    private static final int[] FONT_LABELS = {
            R.string.style_font_default, R.string.style_font_sans,
            R.string.style_font_serif, R.string.style_font_mono,
    };

    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(R.string.styles_title);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.color(this, R.attr.alrBg));
        scroll.setFillViewport(true);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(Ui.color(this, R.attr.alrBg));
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        buildPaletteSection();
        content.addView(Ui.spacer(this, 18));
        buildFontSection();
        content.addView(Ui.spacer(this, 18));
        buildTerminalPreview();

        setContentView(scroll);
    }

    private void buildPaletteSection() {
        TextView header = Ui.text(this, getString(R.string.styles_palettes), 13, R.attr.alrMuted);
        header.setLetterSpacing(0.08f);
        content.addView(header, Ui.margins(0, 0, 0, Ui.dp(this, 8)));

        String current = prefs.getThemeStyle();
        for (Palette palette : PALETTES) {
            content.addView(paletteRow(palette, palette.id.equals(current)),
                    Ui.margins(0, 0, 0, Ui.dp(this, 8)));
        }
    }

    private View paletteRow(final Palette palette, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));

        GradientDrawable background = new GradientDrawable();
        background.setColor(selected ? Ui.color(this, R.attr.alrSurface2) : Ui.color(this, R.attr.alrSurface));
        background.setCornerRadius(Ui.dp(this, 12));
        background.setStroke(Ui.dp(this, selected ? 2 : 1),
                selected ? Ui.color(this, R.attr.alrAccent) : Ui.color(this, R.attr.alrBorder));
        row.setBackground(background);
        row.setClickable(true);
        row.setFocusable(true);

        // Miniature terminal window made of the palette's own colours.
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        GradientDrawable screen = new GradientDrawable();
        screen.setColor(palette.terminalBg);
        screen.setCornerRadius(Ui.dp(this, 7));
        screen.setStroke(Ui.dp(this, 1), palette.surface);
        preview.setBackground(screen);

        LinearLayout bars = new LinearLayout(this);
        bars.setOrientation(LinearLayout.HORIZONTAL);
        bars.addView(bar(palette.accent, 22), barParams(22));
        bars.addView(spacerH(4));
        bars.addView(bar(palette.text, 14), barParams(14));
        preview.addView(bars);
        preview.addView(spacerH(4));
        LinearLayout bars2 = new LinearLayout(this);
        bars2.setOrientation(LinearLayout.HORIZONTAL);
        bars2.addView(bar(palette.text, 10), barParams(10));
        bars2.addView(spacerH(3));
        bars2.addView(bar(palette.accent, 16), barParams(16));
        preview.addView(bars2);

        row.addView(preview, new LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 38)));

        TextView name = Ui.text(this, getString(palette.label), 15, R.attr.alrText);
        LinearLayout.LayoutParams nameParams =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.setMargins(Ui.dp(this, 12), 0, 0, 0);
        row.addView(name, nameParams);

        TextView mark = Ui.text(this, selected ? "●" : "○", 16,
                selected ? R.attr.alrAccent : R.attr.alrMuted);
        row.addView(mark);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (palette.id.equals(prefs.getThemeStyle())) return;
                prefs.setThemeStyle(palette.id);
                prefs.setTerminalBg("");
                recreateForTheme();
            }
        });
        return row;
    }

    private View bar(int color, int widthDp) {
        View view = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setColor(color);
        dot.setCornerRadius(Ui.dp(this, 2));
        view.setBackground(dot);
        return view;
    }

    private LinearLayout.LayoutParams barParams(int widthDp) {
        return new LinearLayout.LayoutParams(Ui.dp(this, widthDp), Ui.dp(this, 5));
    }

    private View spacerH(int widthDp) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, widthDp), Ui.dp(this, 1)));
        return view;
    }

    private void buildFontSection() {
        TextView header = Ui.text(this, getString(R.string.styles_fonts), 13, R.attr.alrMuted);
        header.setLetterSpacing(0.08f);
        content.addView(header, Ui.margins(0, 0, 0, Ui.dp(this, 8)));

        String current = prefs.getFontFamily();
        for (int i = 0; i < FONT_IDS.length; i++) {
            content.addView(fontRow(FONT_IDS[i], FONT_LABELS[i], FONT_IDS[i].equals(current)),
                    Ui.margins(0, 0, 0, Ui.dp(this, 8)));
        }
    }

    private View fontRow(final String id, int labelRes, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));

        GradientDrawable background = new GradientDrawable();
        background.setColor(selected ? Ui.color(this, R.attr.alrSurface2) : Ui.color(this, R.attr.alrSurface));
        background.setCornerRadius(Ui.dp(this, 12));
        background.setStroke(Ui.dp(this, selected ? 2 : 1),
                selected ? Ui.color(this, R.attr.alrAccent) : Ui.color(this, R.attr.alrBorder));
        row.setBackground(background);
        row.setClickable(true);
        row.setFocusable(true);

        TextView name = Ui.text(this, getString(labelRes), 16,
                selected ? R.attr.alrAccent : R.attr.alrText);
        Typeface preview = typefaceFor(id);
        if (preview != null) name.setTypeface(preview);
        // Keep the sample in its own family rather than the global one.
        name.setTag(TAG_KEEP_FONT);
        row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView sample = Ui.text(this, "Aa 123 abc", 14, R.attr.alrMuted);
        if (preview != null) sample.setTypeface(preview);
        sample.setTag(TAG_KEEP_FONT);
        row.addView(sample);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (id.equals(prefs.getFontFamily())) return;
                prefs.setFontFamily(id);
                recreateForTheme();
            }
        });
        return row;
    }

    private static Typeface typefaceFor(String id) {
        switch (id) {
            case "sans-serif": return Typeface.SANS_SERIF;
            case "serif": return Typeface.SERIF;
            case "monospace": return Typeface.MONOSPACE;
            default: return null;
        }
    }

    private void buildTerminalPreview() {
        TextView header = Ui.text(this, getString(R.string.styles_preview), 13, R.attr.alrMuted);
        header.setLetterSpacing(0.08f);
        content.addView(header, Ui.margins(0, 0, 0, Ui.dp(this, 8)));

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);

        TextView sample = new TextView(this);
        sample.setText("root@alr:~# java --version\nopenjdk 17.0.9 2023-10-17\nroot@alr:~# _");
        sample.setTextSize(prefs.getFontSize());
        sample.setTextColor(Ui.color(this, R.attr.alrTerminalFg));
        String custom = prefs.getTerminalBg();
        int bg = (custom == null || custom.isEmpty())
                ? Ui.color(this, R.attr.alrTerminalBg)
                : safeColor(custom, Ui.color(this, R.attr.alrTerminalBg));
        GradientDrawable screen = new GradientDrawable();
        screen.setColor(bg);
        screen.setCornerRadius(Ui.dp(this, 12));
        screen.setStroke(Ui.dp(this, 1), Ui.color(this, R.attr.alrBorder));
        sample.setBackground(screen);
        sample.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        Typeface mono = Typeface.MONOSPACE;
        String family = prefs.getFontFamily();
        if ("serif".equals(family)) mono = Typeface.SERIF;
        else if ("sans-serif".equals(family)) mono = Typeface.SANS_SERIF;
        sample.setTypeface(mono);
        sample.setTag(TAG_KEEP_FONT);
        scroll.addView(sample);
        content.addView(scroll);
    }

    private static int safeColor(String value, int fallback) {
        try {
            return Color.parseColor(value);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
