package org.arete.discipline;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.time.LocalTime;
import java.util.Random;

/** A local-time sky over four contours. All art is drawn on the device. */
final class DayLandscape extends AmbientArtView {
    // Heights sampled along each ridge, from the most distant to the closest.
    private static final float[][] RIDGES = {
        {.46f, .50f, .49f, .52f, .58f, .53f, .49f, .52f, .47f, .43f},
        {.41f, .46f, .56f, .58f, .61f, .59f, .56f, .50f, .49f, .52f},
        {.50f, .57f, .58f, .65f, .66f, .64f, .60f, .58f, .51f, .54f},
        {.60f, .62f, .64f, .66f, .74f, .76f, .72f, .70f, .65f, .62f}
    };
    private static final Bitmap GRAIN = makeGrain();
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;

    private final boolean dark;
    private final int paper;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint grain = new Paint();
    private final Path[] hills = new Path[RIDGES.length];
    private final Path moon = new Path();
    private final int[] colors;
    private final Shader glow;
    private final Shader mist;
    private final float[] stars;
    private Shader sky, fade;
    private float sunX, sunY, radius;
    private long minute = -1;

    DayLandscape(Context context, DailyReviewData.Period period, boolean dark, boolean motion, int paper) {
        super(context, motion);
        this.dark = dark;
        this.paper = paper;
        colors = colors(period, dark);
        glow = new RadialGradient(0, 0, 1,
            new int[]{colors[3], colors[3] & 0x68ffffff, colors[3] & 0x00ffffff},
            new float[]{0f, .38f, 1f}, CLAMP);
        mist = new RadialGradient(0, 0, 1, dark ? 0x37cbbdff : 0x6afff6df, 0x00ffffff, CLAMP);
        grain.setShader(new BitmapShader(GRAIN, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        grain.setAlpha(dark ? 145 : 232);
        stars = period == DailyReviewData.Period.EVENING ? constellation() : null;
    }

    private static int[] colors(DailyReviewData.Period period, boolean dark) {
        // Sky at the top, mid-sky, horizon, light source, then four atmospheric layers.
        return switch (period) {
            case MORNING -> dark
                ? new int[]{0xff122934, 0xff33505c, 0xffdb916c, 0xffffce95,
                    0xac94635e, 0xd062565b, 0xe135454b, 0xff1a3539}
                : new int[]{0xffabc9c5, 0xfff7dfba, 0xffffb587, 0xfffff1b1,
                    0xafdf9173, 0xce9b8f79, 0xdd5c8179, 0xff345d57};
            case AFTERNOON -> dark
                ? new int[]{0xff121d3e, 0xff304b79, 0xffcf9d93, 0xfff9dcaf,
                    0xad887ca0, 0xcd515e85, 0xdc364365, 0xff192c49}
                : new int[]{0xffa9c8ef, 0xffd6e9ff, 0xffffd8a2, 0xffffefba,
                    0xafcfa694, 0xcf9397c2, 0xe063789d, 0xff365270};
            case EVENING -> dark
                ? new int[]{0xff0f1739, 0xff333067, 0xffaf7d9e, 0xffbbb4ff,
                    0xbc806799, 0xdd544777, 0xef393460, 0xff211e41}
                : new int[]{0xffaeb8eb, 0xffd8ccf4, 0xfff9c6b8, 0xffffdfeb,
                    0xbab896b8, 0xd18a7d9e, 0xe35e5b87, 0xff403e68};
        };
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= 0 || height <= 0) return;
        sky = new LinearGradient(0, 0, 0, height * .63f, new int[]{colors[0], colors[1], colors[2]},
            new float[]{0, .50f, 1}, CLAMP);
        int rgb = paper & 0x00ffffff;
        fade = new LinearGradient(0, height * .56f, 0, height,
            new int[]{rgb, rgb | 0x49000000, rgb | 0xdc000000, paper},
            new float[]{0, .35f, .85f, 1}, CLAMP);
        for (int layer = 0; layer < hills.length; layer++) {
            hills[layer] = ridge(RIDGES[layer], layer, width, height);
        }
        radius = Math.min(width * .095f, height * .104f);
        // Subtract an offset disk to keep the sky visible through the crescent.
        if (stars != null) {
            moon.rewind();
            moon.addCircle(0, 0, radius * .82f, Path.Direction.CW);
            Path cutout = new Path();
            cutout.addCircle(radius * .37f, -radius * .23f, radius * .75f, Path.Direction.CW);
            moon.op(cutout, Path.Op.DIFFERENCE);
        }
        minute = -1;
    }

    private static Path ridge(float[] heights, int layer, int width, int height) {
        Path path = new Path();
        path.moveTo(0, height);
        Random noise = new Random(43417L + layer);
        double detail = 0;
        // Fixed sampling keeps the ridgelines stable across screen densities.
        int samples = Math.min(width, 900);
        for (int i = 0; i <= samples; i++) {
            float x = (float) i / samples;
            float index = x * (heights.length - 1);
            int left = Math.min((int) index, heights.length - 2);
            double blend = (1 - Math.cos((index - left) * Math.PI)) * .5;
            double y = heights[left] + (heights[left + 1] - heights[left]) * blend;
            detail = detail * .948 + (noise.nextFloat() - .5) * .004;
            double slope = Math.sin(41 * x + layer) * .005 + Math.sin(92 * x + layer) * .002;
            path.lineTo(width * x, (float) ((y + slope + detail) * height));
        }
        path.lineTo(width, height);
        path.close();
        return path;
    }

    private static Bitmap makeGrain() {
        int size = 112;
        int[] pixels = new int[size * size];
        Random noise = new Random(6594L);
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = (noise.nextInt(17) << 24) | (noise.nextBoolean() ? 0x00ffffff : 0);
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }

    private static float[] constellation() {
        Random random = new Random(761L);
        float[] dots = new float[48 * 3];
        for (int i = 0; i < dots.length; i += 3) {
            dots[i] = random.nextFloat();
            dots[i + 1] = random.nextFloat() * .5f;
            dots[i + 2] = .45f + random.nextFloat() * .8f;
        }
        return dots;
    }

    private void positionLight() {
        long current = System.currentTimeMillis() / 60_000;
        if (minute == current) return;
        minute = current;
        float hour = LocalTime.now().toSecondOfDay() / 3600f;
        // Art direction follows the local day, without requesting location or estimating sunrise.
        float elapsed = stars == null ? (hour - 5) / 12 : ((hour + 7) % 24) / 12;
        elapsed = Math.max(0, Math.min(1, elapsed));
        sunX = getWidth() * (.73f - .43f * elapsed);
        sunY = getHeight() * (.509f - .088f * (float) Math.sin(Math.PI * elapsed));
    }

    @Override void drawArt(Canvas canvas, double seconds) {
        if (sky == null) return;
        positionLight();
        int w = getWidth(), h = getHeight();
        paint.setShader(sky);
        paint.setAlpha(255);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        if (stars != null) {
            for (int i = 0; i < stars.length; i += 3) {
                int alpha = (dark ? 153 : 181) + (int) (50 * Math.sin(seconds * 1.2 + i));
                paint.setColor(alpha << 24 | 0x00fffafd);
                canvas.drawCircle(w * stars[i], h * stars[i + 1], h * .0028f * stars[i + 2], paint);
            }
        }
        float pulse = (float) Math.sin(seconds * .74);
        float beam = radius * (stars == null ? 4.0f : 2.1f) * (1f + .045f * pulse);
        wash(canvas, glow, sunX, sunY, beam, beam, dark ? 161 : 230);
        paint.setColor(stars == null ? 0xfffffce3 : 0xfffff9f3);
        if (stars == null) {
            canvas.drawCircle(sunX, sunY, radius, paint);
        } else {
            int save = canvas.save();
            canvas.translate(sunX, sunY);
            canvas.drawPath(moon, paint);
            canvas.restoreToCount(save);
        }
        float breeze = (float) Math.sin(seconds * .19);
        wash(canvas, mist, w * (.31f + .12f * breeze), h * .354f, w * .33f, h * .046f, 171);
        wash(canvas, mist, w * (.75f - .08f * breeze), h * .456f, w * .29f, h * .039f, 111);
        for (int i = 0; i < hills.length; i++) {
            paint.setColor(colors[4 + i]);
            canvas.drawPath(hills[i], paint);
            if (i == 1) wash(canvas, mist, w * (.48f + .18f * breeze), h * .61f, w * .62f, h * .085f, 156);
        }
        canvas.drawRect(0, 0, w, h, grain);
        paint.setAlpha(255);
        paint.setShader(fade);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    private void wash(Canvas canvas, Shader shader, float x, float y, float rx, float ry, int alpha) {
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(rx, ry);
        paint.setShader(shader);
        paint.setAlpha(alpha);
        canvas.drawRect(-1, -1, 1, 1, paint);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }
}
