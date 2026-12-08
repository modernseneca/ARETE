package org.arete.discipline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/** An atmospheric surface for detail sheets with subtle frosted rows. */
final class DetailsArt {
    private DetailsArt() {}

    static Drawable backdrop(Context context,boolean night) {
        return new Aurora(28 * context.getResources().getDisplayMetrics().density,night);
    }

    static Drawable row(Context context,boolean night) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable row = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                night?new int[]{0xea292f51,0xe9232948}:new int[]{0xeefcfcff,0xcff4f5ff});
        row.setCornerRadius(18 * density);
        row.setStroke(Math.max(1, Math.round(density)),night?0xff424a72:0xffdce0f4);
        return row;
    }

    private static final class Aurora extends Drawable {
        private final float radius;
        private final boolean night;
        private final RectF area = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint composite = new Paint();
        private Shader surface;
        private Shader blue;
        private Shader violet;
        private Shader pearl;

        Aurora(float radius,boolean night) {
            this.radius = radius;
            this.night = night;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            area.set(bounds);
            if (area.isEmpty()) {
                surface = null;
                return;
            }

            float width = area.width();
            float height = area.height();
            float band = Math.min(height, width * .87f);
            surface = new LinearGradient(area.left, area.top, area.right, area.bottom,
                    night?new int[]{0xff252646, 0xff1b2039, 0xff151a31}:
                        new int[]{0xffe8edfb, 0xfff7f6ff, 0xfffbfcff},
                    new float[] {0, .46f, 1}, Shader.TileMode.CLAMP);
            blue = glow(.03f, .17f, .93f, .70f, band, night?0x8b314b80:0xa6d7e8fb);
            violet = glow(.97f, .24f, .88f, .71f, band, night?0x97463673:0xa6e3d7fc);
            pearl = glow(.53f, .04f, .70f, .49f, band, night?0x57595797:0xc6ffffff);
        }

        private Shader glow(float x, float y, float horizontal, float vertical, float band, int color) {
            int transparent = color & 0x00ffffff;
            int feather = transparent | ((color >>> 25) << 24);
            RadialGradient light = new RadialGradient(0, 0, 1,
                    new int[] {color, feather, transparent},
                    new float[] {0, .51f, 1}, Shader.TileMode.CLAMP);
            Matrix placement = new Matrix();
            placement.setScale(area.width() * horizontal, band * vertical);
            placement.postTranslate(area.left + area.width() * x, area.top + band * y);
            light.setLocalMatrix(placement);
            return light;
        }

        @Override
        public void draw(Canvas canvas) {
            if (surface == null) return;
            boolean blend = composite.getAlpha() != 255 || composite.getColorFilter() != null;
            int layer = blend ? canvas.saveLayer(area, composite) : -1;
            wash(canvas, surface);
            wash(canvas, blue);
            wash(canvas, violet);
            wash(canvas, pearl);
            paint.setShader(null);
            if (blend) canvas.restoreToCount(layer);
        }

        private void wash(Canvas canvas, Shader color) {
            paint.setShader(color);
            canvas.drawRoundRect(area, radius, radius, paint);
        }

        @Override
        public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
        }

        @Override
        public void setAlpha(int alpha) {
            composite.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return composite.getAlpha();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            composite.setColorFilter(filter);
            invalidateSelf();
        }

        @SuppressWarnings("deprecation")
        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
