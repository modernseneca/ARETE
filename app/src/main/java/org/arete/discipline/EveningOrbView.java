package org.arete.discipline;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;

/** A thin ring at rest. Its contour and travelling light move during playback. */
final class EveningOrbView extends View {
    private static final float TAU = (float) (2 * Math.PI);
    private static final int POINTS = 80;
    private final Paint halo = radial(1.69f,
        new int[]{0x00816de7,0x0aab93ec,0x30b48cf3,0x80a68af1,0x65a78eef,0x29a99aee,0x00aca2ed},
        new float[]{0f,.29f,.46f,.59f,.64f,.77f,1f});
    private final Paint bloom = radial(1.24f,
        new int[]{0x00ffffff,0x00ffffff,0x38e9d9ff,0x9ee3d3ff,0xc8ffffff,0x70e6e7ff,0x00dde7ff},
        new float[]{0f,.62f,.73f,.785f,.805f,.84f,1f});
    private final Paint border = stroke(.045f, true);
    private final Paint light = stroke(.014f, false);
    private final Paint sheen = stroke(.013f, false);
    private final Path contour = new Path();
    private final float[] xs = new float[POINTS], ys = new float[POINTS];
    private final boolean motion;
    private final ValueAnimator sweep;
    private EveningReview.Playback playback = EveningReview.Playback.IDLE;
    private float phase;

    EveningOrbView(Context context, boolean motion) {
        super(context);
        this.motion = motion;
        light.setColor(0xfffcfaff);
        sheen.setShader(new SweepGradient(0, 0,
            new int[]{0x00ffffff, 0x00ffffff, 0xfffefeff, 0x40c7faff, 0x00ffffff},
            new float[]{0f,.18f,.30f,.46f,1f}));
        for (int i = 0; i < POINTS; i++) {
            float angle = TAU * i / POINTS;
            xs[i] = (float) Math.cos(angle);
            ys[i] = (float) Math.sin(angle);
        }
        sweep = ValueAnimator.ofFloat(0f, 1f);
        sweep.setDuration(3800);
        sweep.setRepeatCount(ValueAnimator.INFINITE);
        sweep.setInterpolator(new LinearInterpolator());
        sweep.addUpdateListener(animation -> {
            phase = (float) animation.getAnimatedValue();
            invalidate();
        });
    }

    void setPlayback(EveningReview.Playback state) {
        if (playback == state) return;
        playback = state;
        syncAnimation();
        invalidate();
    }

    @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        sweep.cancel();
        phase = 0;
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        syncAnimation();
    }

    @Override protected void onVisibilityChanged(View view, int visibility) {
        super.onVisibilityChanged(view, visibility);
        syncAnimation();
    }

    private void syncAnimation() {
        if (sweep == null) return;
        boolean visible = isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE;
        if (motion && visible && playback == EveningReview.Playback.SPEAKING && ValueAnimator.areAnimatorsEnabled()) {
            if (!sweep.isStarted()) sweep.start();
        } else if (sweep.isStarted()) {
            sweep.cancel();
            phase = 0;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float radius = Math.min(getWidth(), getHeight()) * .293f;
        if (radius <= 0) return;
        boolean moving = sweep.isStarted();
        float angle = phase * TAU;
        float pulse = moving ? (float) Math.sin(angle * 3f) : 0;
        int scene = canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        float scale = radius * (1f + .042f * pulse);
        canvas.scale(scale, scale);
        halo.setAlpha(moving ? 235 + Math.round(16f * pulse) : 219);
        canvas.drawCircle(0f, 0f, 1.69f, halo);
        if (moving) canvas.rotate(360f * phase);
        canvas.drawCircle(0f, 0f, 1.24f, bloom);
        if (moving) {
            contour.reset();
            for (int i = 0; i < POINTS; i++) {
                float pointAngle = TAU * i / POINTS;
                float bend = 1f + .038f * (float) Math.sin(pointAngle * 3f + angle)
                    + .015f * (float) Math.sin(pointAngle * 5f - angle * 2f);
                if (i == 0) contour.moveTo(xs[i] * bend, ys[i] * bend);
                else contour.lineTo(xs[i] * bend, ys[i] * bend);
            }
            contour.close();
            canvas.drawPath(contour, border);
            canvas.drawPath(contour, light);
            canvas.drawPath(contour, sheen);
        } else {
            canvas.drawCircle(0f, 0f, 1f, border);
            canvas.drawCircle(0f, 0f, 1f, light);
        }
        canvas.restoreToCount(scene);
    }

    private static Paint radial(float radius, int[] colors, float[] stops) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        paint.setShader(new RadialGradient(0f, 0f, radius, colors, stops, Shader.TileMode.CLAMP));
        return paint;
    }

    private static Paint stroke(float width, boolean colored) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        if (colored) paint.setShader(new SweepGradient(0, 0,
            new int[]{0xffafa3fa,0xff91b8eb,0xffc8b6f9,0xffa28ce9,0xffafa3fa},
            new float[]{0f,.24f,.51f,.77f,1f}));
        return paint;
    }
}
