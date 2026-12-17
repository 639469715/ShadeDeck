package com.shadedeck.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small programmatic design system used by all screens. No AndroidX dependency. */
final class Ui {
    static final int TEXT = 0xFFFFFFFF;
    static final int SUB = 0xCCFFFFFF;
    static final int MUTED = 0x8FFFFFFF;
    static final int FAINT = 0x4DFFFFFF;
    static final int ACCENT = 0xFF92DBFF;
    static final int GOOD = 0xFF69F0B2;
    static final int WARN = 0xFFFFD17A;
    static final int BAD = 0xFFFF8F91;
    static final int FILL = 0x2BFFFFFF;
    static final int FILL_SOFT = 0x17FFFFFF;
    static final int STROKE = 0x35FFFFFF;

    private Ui() {}

    static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    static int dp(Context c, float value) {
        return Math.round(value * density(c));
    }

    static int sp(Context c, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable roundStroke(int color, float radiusPx, int strokeWidthPx, int strokeColor) {
        GradientDrawable g = round(color, radiusPx);
        g.setStroke(strokeWidthPx, strokeColor);
        return g;
    }

    static Drawable ripple(int color, float radiusPx, int rippleColor) {
        GradientDrawable content = round(color, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    static Drawable rippleStroke(int color, float radiusPx, int strokeWidthPx, int strokeColor, int rippleColor) {
        GradientDrawable content = roundStroke(color, radiusPx, strokeWidthPx, strokeColor);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    static TextView tv(Context c, String text, float sizeSp, int color, boolean medium) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setFontFeatureSettings("kern");
        v.setTypeface(Typeface.create("sans-serif", medium ? Typeface.BOLD : Typeface.NORMAL));
        v.setLineSpacing(0f, 1.12f);
        return v;
    }

    static TextView button(Context c, String label, int bg, int fg, float radiusDp,
                           float padH, float padV, float sizeSp) {
        TextView v = tv(c, label, sizeSp, fg, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        v.setBackground(ripple(bg, dp(c, radiusDp), 0x33FFFFFF));
        v.setClickable(true);
        v.setFocusable(true);
        v.setMinHeight(dp(c, 44));
        return v;
    }

    static TextView primaryButton(Context c, String label) {
        return button(c, label, 0xFFF4FAFF, 0xFF101A35, 18, 22, 12, 15);
    }

    static TextView secondaryButton(Context c, String label) {
        return button(c, label, 0x20FFFFFF, TEXT, 18, 20, 12, 14);
    }

    static ImageView iconButton(Context c, int iconRes, int bg, float sizeDp, float iconDp) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(c, iconDp), dp(c, iconDp), dp(c, iconDp), dp(c, iconDp));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp));
        iv.setLayoutParams(lp);
        iv.setBackground(ripple(bg, dp(c, sizeDp / 2f), 0x44FFFFFF));
        iv.setClickable(true);
        iv.setFocusable(true);
        return iv;
    }

    static View space(Context c, int widthDp, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, widthDp), dp(c, heightDp)));
        return v;
    }

    static View flexibleSpace(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return v;
    }

    static LinearLayout horizontal(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout vertical(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lpMatch() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT);
    }

    static LinearLayout.LayoutParams lpMatchWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static void margins(View v, int l, int t, int r, int b) {
        if (v.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            lp.setMargins(l, t, r, b);
        } else if (v.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams) {
            android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) v.getLayoutParams();
            lp.setMargins(l, t, r, b);
        }
    }

    static void setInsetsPadding(View root, int baseL, int baseT, int baseR, int baseB) {
        final int l = baseL, t = baseT, r = baseR, b = baseB;
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t + top, r, b + bottom);
            return insets;
        });
        root.requestApplyInsets();
    }
}
