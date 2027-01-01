package org.arete.discipline;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;

/** The airy wash behind Plan and its mirrored counterpart behind You. */
final class MistHeader extends AmbientArtView {
    private final boolean dark, mirror;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF bounds = new RectF();
    private Bitmap wash;

    private final DayTheme phase;

    MistHeader(Context context, boolean dark, boolean mirror) {
        this(context,dark,mirror,null);
    }

    MistHeader(Context context, boolean dark, boolean mirror, DayTheme phase) {
        super(context, allowsMotion(context));
        this.phase = phase;
        this.dark = dark;
        this.mirror = mirror;
    }

    private static boolean allowsMotion(Context context) {
        return context instanceof CalendarActivity && ((CalendarActivity) context).motion();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        // These soft gradients only need a small texture. Never composite layers per frame.
        if (w > 0 && h > 0 && wash == null) wash = createWash();
    }

    private Bitmap createWash() {
        int w = 326, h = mirror ? 261 : 234;
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint p = new Paint(Paint.DITHER_FLAG);
        int state = c.save();
        c.scale(w, h);
        // Keep the same Mist palette across tabs, gently shift its balance over the day.
        boolean warm = phase == DayTheme.MORNING || phase == DayTheme.EVENING;
        mist(c, p, .03f, 0f, warm ? .75f : .62f, .63f, dark ? 0xff884449 :
                phase == DayTheme.EVENING ? 0xffffd2c9 : 0xffffe5bf);
        mist(c, p, .39f, .05f, .57f, .59f, dark ? 0xff663d75 : 0xffecc9ef);
        mist(c, p, .78f, .33f, .488f, .423f, dark ? 0xff483e9d : 0xff9f9bf6);
        mist(c, p, .98f, .16f, phase == DayTheme.DAY ? .64f : .552f, .506f,
                dark ? (phase == DayTheme.NIGHT ? 0xff36478c : 0xff286275) :
                phase == DayTheme.EVENING ? 0xffd3d4ff : 0xffb9f1ff);
        c.restoreToCount(state);

        // A feathered, tilted crescent where the mist catches the light.
        state = c.save();
        c.translate(w * .885f, 144);
        c.rotate(-21);
        c.scale(w * .665f, 86);
        Shader curve = new RadialGradient(0, 0, 1.15f,
            new int[]{0xffffffff, 0xffffffff, 0x60ffffff, 0x00ffffff},
            new float[]{0, .82f, .89f, 1}, Shader.TileMode.CLAMP);
        Shader light = new LinearGradient(0, -1, 0, -.12f, dark ? 0x24ffffff : 0x99ffffff,
            0x00ffffff, Shader.TileMode.CLAMP);
        p.setShader(new ComposeShader(light, curve, PorterDuff.Mode.DST_IN));
        c.drawRect(-1.15f, -1.15f, 1.15f, 0, p);
        c.restoreToCount(state);

        p.setShader(new LinearGradient(0, h * .30f, 0, h * .99f,
            0xffffffff, 0x00ffffff, Shader.TileMode.CLAMP));
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        c.drawRect(0, 0, w, h, p);
        return bitmap;
    }

    private static void mist(Canvas c, Paint p, float x, float y, float rx, float ry, int color) {
        int state = c.save();
        c.translate(x, y);
        c.scale(rx, ry);
        p.setShader(new RadialGradient(0, 0, 1, color, color & 0x00ffffff, Shader.TileMode.CLAMP));
        c.drawRect(-1, -1, 1, 1, p);
        c.restoreToCount(state);
    }

    @Override void drawArt(Canvas c, double seconds) {
        if (wash == null) return;
        float w = getWidth(), h = getHeight();
        float dx = .027f * w * (float) Math.sin(seconds * .39);
        float dy = .023f * h * (float) Math.sin(seconds * .54);
        bounds.set(dx - .03f * w, -.025f * h + dy, dx + 1.03f * w, h);
        int state = c.save();
        if (mirror) c.scale(-1, 1, w * .5f, 0);
        c.drawBitmap(wash, null, bounds, paint);
        c.restoreToCount(state);
    }

    static View orb(Context context, int sizeDp) {
        return new Orb(context, sizeDp);
    }

    /** Decorative Aura mark. Its parent supplies the accessible label and click action. */
    private static final class Orb extends AmbientArtView {
        private final int sizePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Shader spectrum = new SweepGradient(0, 0, new int[]{
            0xff48209e, 0xffae77f5, 0xffffaab5, 0xffffe7d6, 0xff70deff, 0xff655ded, 0xff4c25a4
        }, null);
        private final Shader blue = new RadialGradient(.38f, .68f, 1.07f,
            0xff3255bd, 0x003255bd, Shader.TileMode.CLAMP);
        private final Shader gleam = new RadialGradient(-.32f, -.62f, .59f,
            0xedffffff, 0x00ffffff, Shader.TileMode.CLAMP);
        private final Shader ribbon = new LinearGradient(0, -.30f, 0, .40f,
            new int[]{0x00ffffff, 0x77ffffff, 0x00ffffff},
            new float[]{0, .6f, 1}, Shader.TileMode.CLAMP);
        private final Shader edge = new RadialGradient(0, 0, 1,
            new int[]{0x00ffffff, 0x00ffffff, 0x65ffffff},
            new float[]{0, .87f, 1}, Shader.TileMode.CLAMP);

        Orb(Context context, int sizeDp) {
            super(context, sizeDp >= 36 && allowsMotion(context));
            sizePx = Visuals.dp(context, sizeDp);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(resolveSize(sizePx, widthSpec), resolveSize(sizePx, heightSpec));
        }

        @Override void drawArt(Canvas c, double seconds) {
            float r = Math.min(sizePx, Math.min(getWidth(), getHeight())) * .5f;
            if (r <= 0) return;
            int state = c.save();
            c.translate(getWidth() * .5f, getHeight() * .5f);
            c.scale(r, r);
            int spin = c.save();
            c.rotate(55 + 16 * (float) Math.sin(seconds * 1.12));
            layer(c, spectrum);
            c.restoreToCount(spin);
            layer(c, blue);
            layer(c, gleam);
            c.rotate(-38 + 5 * (float) Math.sin(seconds * 1.12));
            layer(c, ribbon);
            layer(c, edge);
            c.restoreToCount(state);
        }

        private void layer(Canvas canvas, Shader shader) {
            paint.setShader(shader);
            canvas.drawCircle(0, 0, 1, paint);
        }
    }
}
