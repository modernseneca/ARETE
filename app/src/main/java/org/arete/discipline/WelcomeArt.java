package org.arete.discipline;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.SparseArray;
import android.view.View;

/** Soft gradients shared by the welcome, name, and account steps. */
final class WelcomeArt extends View {
    private static final int GRAIN_SIZE = 96;
    private static final SparseArray<Typeface> TYPEFACES = new SparseArray<>();

    private final boolean nameStep;
    private final boolean dark;
    private final Paint paint = new Paint(Paint.DITHER_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Shader grain;
    private Shader[] atmosphere = new Shader[0];

    WelcomeArt(Context context, boolean nameStep) {
        this(context, nameStep, true);
    }

    WelcomeArt(Context context, boolean nameStep, boolean dark) {
        super(context);
        this.nameStep = nameStep;
        this.dark = dark;
        grain = grain(context.getResources().getDisplayMetrics().density);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static synchronized Typeface font(Context context, int requestedWeight) {
        int weight = Math.max(200, Math.min(800, requestedWeight));
        Typeface face = TYPEFACES.get(weight);
        if (face != null) return face;

        face = new Typeface.Builder(context.getAssets(), "fonts/Manrope.ttf")
            .setFontVariationSettings("'wght' " + weight)
            .setWeight(weight)
            .build();
        if (face == null) {
            String family = weight >= 500 && weight < 650 ? "sans-serif-medium" : "sans-serif";
            face = Typeface.create(family, weight >= 650 ? Typeface.BOLD : Typeface.NORMAL);
        }
        TYPEFACES.put(weight, face);
        return face;
    }

    @Override
    protected void onSizeChanged(int width, int height, int previousWidth, int previousHeight) {
        super.onSizeChanged(width, height, previousWidth, previousHeight);
        if (width == 0 || height == 0) return;

        Shader base = new LinearGradient(0, 0, width * .22f, height,
            dark ? new int[]{0xff15151e, 0xff181820, 0xff13141c}
                 : new int[]{0xfff7f7fc, 0xfffcfcfd, 0xfff7f7ff},
            new float[]{0f, .58f, 1f}, Shader.TileMode.CLAMP);
        Shader lilac = glow(width, height, nameStep ? .92f : .11f, .16f,
            .86f, .43f, dark ? 0x75574690 : 0x99cfc3ff);
        Shader sky = glow(width, height, nameStep ? .24f : .94f, .24f,
            .68f, .36f, dark ? 0x583c548a : 0x82badcf9);
        Shader light = glow(width, height, nameStep ? .28f : .50f, .24f,
            .44f, .20f, dark ? 0x49473e80 : 0xafffffff);
        Shader horizon = glow(width, height, nameStep ? .18f : .78f, 1.06f,
            1.1f, .37f, dark ? 0x4b544292 : 0x77dbd0ff);
        atmosphere = new Shader[]{base, lilac, sky, light, horizon};
    }

    private static Shader glow(int width, int height, float x, float y,
                               float widthRadius, float heightRadius, int color) {
        int rgb = color & 0x00ffffff;
        int fadedAlpha = (color >>> 24) * 43 / 100;
        int dim = (fadedAlpha << 24) | rgb;
        RadialGradient glow = new RadialGradient(0, 0, 1,
            new int[]{color, dim, rgb}, new float[]{0f, .52f, 1f}, Shader.TileMode.CLAMP);
        Matrix stretch = new Matrix();
        stretch.setScale(width * widthRadius, height * heightRadius);
        stretch.postTranslate(width * x, height * y);
        glow.setLocalMatrix(stretch);
        return glow;
    }

    private static Shader grain(float density) {
        int[] pixels = new int[GRAIN_SIZE * GRAIN_SIZE];
        java.util.Random noise = new java.util.Random(43417L);
        for (int i = 0; i < pixels.length; i++) {
            int alpha = noise.nextInt(6) << 24;
            pixels[i] = alpha | (noise.nextBoolean() ? 0x00ffffff : 0);
        }
        Bitmap tile = Bitmap.createBitmap(pixels, GRAIN_SIZE, GRAIN_SIZE, Bitmap.Config.ARGB_8888);
        BitmapShader texture = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        Matrix grainScale = new Matrix();
        float scale = Math.max(1f, density * .75f);
        grainScale.setScale(scale, scale);
        texture.setLocalMatrix(grainScale);
        return texture;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (Shader color : atmosphere) {
            paint.setShader(color);
            canvas.drawPaint(paint);
        }
        paint.setShader(grain);
        canvas.drawPaint(paint);
        paint.setShader(null);
    }
}
