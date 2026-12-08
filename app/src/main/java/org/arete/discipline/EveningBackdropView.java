package org.arete.discipline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** ARETĒ's white glass and cool gradients fill both system bar areas. */
final class EveningBackdropView extends View {
    private final Paint paint = new Paint(Paint.DITHER_FLAG);
    private Shader base, lavender, blue;

    EveningBackdropView(Context context) {
        super(context);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (width <= 0 || height <= 0) return;
        base = new LinearGradient(0, 0, width, height,
            new int[]{0xfffcfcff, 0xfff9f8ff, 0xffedf2ff, 0xfffafaff},
            new float[]{0f, .30f, .72f, 1f}, Shader.TileMode.CLAMP);
        lavender = new RadialGradient(width * .13f, height * .43f, Math.max(width, height * .46f),
            new int[]{0xa6ded2ff, 0x50e7dbff, 0x00e8dfff},
            new float[]{0f, .54f, 1f}, Shader.TileMode.CLAMP);
        blue = new RadialGradient(width * .96f, height * .66f, Math.max(width, height * .46f),
            new int[]{0x8fc7e4ff, 0x52d7e8ff, 0x00e0efff},
            new float[]{0f, .56f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        for (Shader layer : new Shader[]{base, lavender, blue}) {
            if (layer == null) continue;
            paint.setShader(layer);
            canvas.drawPaint(paint);
        }
    }
}
