package com.shadedeck.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Soft aurora backdrop inspired by a modern control centre. Drawn locally, no bitmap. */
final class DeckBackgroundView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int w, h;

    DeckBackgroundView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        this.w = w;
        this.h = h;
        paint.setShader(new LinearGradient(0, 0, w * 0.7f, h,
                new int[]{0xFF281C68, 0xFF162958, 0xFF0D1734, 0xFF091125},
                new float[]{0f, 0.34f, 0.70f, 1f}, Shader.TileMode.CLAMP));
    }

    private void blob(Canvas c, float cx, float cy, float radius, int inner, int outer) {
        glow.setShader(new RadialGradient(cx, cy, radius, new int[]{inner, outer, Color.TRANSPARENT},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, glow);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (w == 0 || h == 0) return;
        paint.setAlpha(255);
        canvas.drawRect(0, 0, w, h, paint);
        blob(canvas, w * 0.10f, h * 0.13f, w * 0.92f, 0xB35B4DFF, 0x335B4DFF);
        blob(canvas, w * 0.93f, h * 0.33f, w * 0.84f, 0x88405CB9, 0x223B72FF);
        blob(canvas, w * 0.66f, h * 0.83f, w * 1.04f, 0x7A27A1A5, 0x182D9C9A);
        blob(canvas, w * 0.05f, h * 0.81f, w * 0.58f, 0x553F6F9F, 0x133F6F9F);
        // Gentle vertical vignette keeps cards legible on very bright displays.
        glow.setShader(new LinearGradient(0, h * 0.58f, 0, h,
                new int[]{Color.TRANSPARENT, 0x6B071023}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, h * 0.5f, w, h, glow);
    }
}
