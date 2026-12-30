package org.arete.discipline;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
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
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint bloom = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint border = stroke(.045f);
    private final Paint light = stroke(.014f);
    private final Paint sheen = stroke(.013f);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint wave = stroke(.042f);
    private final Path contour = new Path();
    private final float[] xs = new float[POINTS], ys = new float[POINTS];
    private final boolean motion;
    private final ValueAnimator sweep;
    private EveningReview.Playback playback = EveningReview.Playback.IDLE;
    private float phase, microphone;
    private boolean listening, calling;

    EveningOrbView(Context context, boolean motion) {
        super(context);
        this.motion = motion;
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

    void setCallMode(boolean enabled) { calling = enabled; }

    void setPalette(ReviewPalette palette) {
        boolean dark = palette.dark();
        core.setShader(calling ? new LinearGradient(-.5f, -.85f, .45f, .97f, dark
            ? new int[]{0xff8299ec, 0xff423984, 0xff483084, 0xffc79cfa}
            : new int[]{0xff4caa99, 0xff1f6969, 0xff224566, 0xff82a6c7},
            new float[]{0, .36f, .67f, 1}, Shader.TileMode.CLAMP)
            : new RadialGradient(-.26f, .52f, 1.68f,
            dark ? new int[]{0x9bdba2ae, 0x7f916bcf, 0x001c285d}
                 : new int[]{0x90fae8ca, 0xa650d4c7, 0x0071aed7}, null, Shader.TileMode.CLAMP));
        if (calling) glass.setShader(new RadialGradient(-.32f, -.93f, 1.14f,
            new int[]{0xe6ffffff, 0x54f7feff, 0x00ffffff}, new float[]{0, .32f, .77f}, Shader.TileMode.CLAMP));
        wave.setColor(calling ? 0xfffdfdff : palette.ink);
        wave.setStrokeWidth(calling ? .078f : .042f);
        wave.setStrokeCap(Paint.Cap.ROUND);
        halo.setShader(radial(1.69f,dark
            ? new int[]{0x003351b3,0x163554c1,0x475c57d9,0xa27f69ec,0x806e62e8,0x364a68d9,0x004a68d9}
            : new int[]{0x00816de7,0x0aab93ec,0x30b48cf3,0x80a68af1,0x65a78eef,0x29a99aee,0x00aca2ed},
            new float[]{0f,.29f,.46f,.59f,.64f,.77f,1f}));
        bloom.setShader(radial(1.24f,dark
            ? new int[]{0x00add5ff,0x009eaeff,0x476d72ee,0xb69e84ff,0xcbf2f0ff,0x826f87ff,0x007191ff}
            : new int[]{0x00ffffff,0x00ffffff,0x38e9d9ff,0x9ee3d3ff,0xc8ffffff,0x70e6e7ff,0x00dde7ff},
            new float[]{0f,.62f,.73f,.785f,.805f,.84f,1f}));
        border.setShader(new SweepGradient(0,0,dark
            ? new int[]{0xffb699ff,0xff78c9ff,0xffd5b8ff,0xff8c86f6,0xffb699ff}
            : new int[]{0xffafa3fa,0xff91b8eb,0xffc8b6f9,0xffa28ce9,0xffafa3fa},
            new float[]{0f,.24f,.51f,.77f,1f}));
        light.setColor(0xfffcfaff);
        invalidate();
    }

    void setPlayback(EveningReview.Playback state) {
        if (playback == state) return;
        playback = state;
        syncAnimation();
        invalidate();
    }

    void setListening(boolean active) {
        if (listening == active) return;
        listening = active;
        microphone = 0;
        syncAnimation();
        invalidate();
    }

    void inputLevel(float db) {
        if (!listening || !motion || !Float.isFinite(db)) return;
        microphone = .64f * microphone + .36f * Math.max(0, Math.min(1, (db + 3f) / 15f));
        postInvalidateOnAnimation();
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
        if (motion && visible && (listening || playback == EveningReview.Playback.SPEAKING
                || calling && playback == EveningReview.Playback.PREPARING) && ValueAnimator.areAnimatorsEnabled()) {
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
        canvas.drawCircle(0f, 0f, 1f, core);
        if (calling) {
            canvas.drawCircle(0f, 0f, 1f, glass);
            for (int bar = -2; bar <= 2; bar++) {
                float envelope = moving ? .26f * (float) Math.sin(6 * angle + bar) : 0;
                float height = (.115f + .125f * (2 - Math.abs(bar))) * (.86f + microphone + envelope);
                canvas.drawLine(.18f * bar, -height, .18f * bar, height, wave);
            }
        }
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

    private static Shader radial(float radius, int[] colors, float[] stops) {
        return new RadialGradient(0f, 0f, radius, colors, stops, Shader.TileMode.CLAMP);
    }

    private static Paint stroke(float width) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        return paint;
    }
}
