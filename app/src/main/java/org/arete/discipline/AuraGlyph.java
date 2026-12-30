package org.arete.discipline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;

/** Small, decorative voice mark. The enclosing call button owns the tap and label. */
final class AuraGlyph extends AmbientArtView {
    private static final float[] WAVE = {.13f, .28f, .43f, .30f, .15f};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Shader body, glass, rim, halo;

    AuraGlyph(Context context, boolean dark, boolean motion) {
        super(context, motion);
        halo = new RadialGradient(0, 0, 1, dark ? 0x867f94ff : 0x68417e79, 0x0088acce,
            Shader.TileMode.CLAMP);
        body = new LinearGradient(-.5f, -.85f, .45f, .97f, dark
            ? new int[]{0xff8299ec, 0xff423984, 0xff483084, 0xffc79cfa}
            : new int[]{0xff4caa99, 0xff1f6969, 0xff224566, 0xff82a6c7},
            new float[]{0, .36f, .67f, 1}, Shader.TileMode.CLAMP);
        glass = new RadialGradient(-.32f, -.93f, 1.02f,
            new int[]{0xe6ffffff, 0x54f7feff, 0x00ffffff},
            new float[]{0, .32f, .77f}, Shader.TileMode.CLAMP);
        rim = new SweepGradient(0, 0,
            new int[]{0xb7aee0ff, 0xfffcfaff, 0x88d7c6ff, 0xffedffff, 0xb7aee0ff}, null);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override void drawArt(Canvas canvas, double seconds) {
        float size = Math.min(getWidth(), getHeight()) * .5f;
        if (size <= 0) return;
        int save = canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        canvas.scale(size, size);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(halo);
        canvas.drawCircle(0, 0, 1, paint);

        float breath = .86f + .025f * (float) Math.sin(seconds * 1.7);
        canvas.scale(breath, breath);
        paint.setShader(body);
        canvas.drawCircle(0, 0, 1, paint);
        paint.setShader(glass);
        canvas.drawCircle(0, 0, 1, paint);
        int shimmer = canvas.save();
        canvas.rotate((float) ((seconds * 26) % 360));
        paint.setShader(rim);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.054f);
        canvas.drawCircle(0, 0, .975f, paint);
        canvas.restoreToCount(shimmer);

        paint.setShader(null);
        paint.setColor(0xffffffff);
        paint.setStrokeWidth(.12f);
        for (int i = 0; i < WAVE.length; i++) {
            float x = (i - 2) * .214f;
            float height = WAVE[i] * (1f + .24f * (float) Math.sin(seconds * 4.2 - i * 1.5));
            canvas.drawLine(x, -height, x, height, paint);
        }
        canvas.restoreToCount(save);
    }
}
