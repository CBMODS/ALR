package org.alr.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.alr.R;

/** Small programmatic UI helpers shared by the activities. */
public final class Ui {
    private Ui() {}

    public static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static int color(Context context, int attr) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, value, true)) {
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
            if (value.resourceId != 0) return context.getResources().getColor(value.resourceId);
        }
        return Color.WHITE;
    }

    public static GradientDrawable rounded(Context context, int colorAttr, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color(context, colorAttr));
        drawable.setCornerRadius(dp(context, radiusDp));
        return drawable;
    }

    public static GradientDrawable card(Context context) {
        GradientDrawable drawable = rounded(context, R.attr.alrSurface, 14);
        drawable.setStroke(dp(context, 1), color(context, R.attr.alrBorder));
        return drawable;
    }

    public static TextView text(Context context, String text, float sp, int colorAttr) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color(context, colorAttr));
        view.setLineSpacing(0, 1.1f);
        return view;
    }

    public static TextView action(Context context, String text, int colorAttr) {
        TextView view = text(context, text, 13, colorAttr);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));
        view.setBackground(rounded(context, R.attr.alrSurface2, 10));
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    public static View spacer(Context context, int heightDp) {
        View view = new View(context);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(context, heightDp)));
        return view;
    }

    /** Text colour that stays readable on top of the given background colour. */
    public static int onColor(int background) {
        double lum = (0.299 * Color.red(background)
                + 0.587 * Color.green(background)
                + 0.114 * Color.blue(background)) / 255.0;
        return lum > 0.6 ? Color.parseColor("#0A0C0E") : Color.parseColor("#FFFFFF");
    }

    public static LinearLayout.LayoutParams margins(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(left, top, right, bottom);
        return lp;
    }
}
