package org.arete.discipline;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;

/** One actionable control with drag, touch, keyboard, and accessibility entry points. */
final class StartSlider extends View {
    private static final float COMMIT_DISTANCE = .64f;
    private static final long CHEVRON_PERIOD_MS = 1_680L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final Path trackClip = new Path();
    private final float density;
    private final int slop;
    private final boolean animate;
    private final Runnable start;
    private final int[] windowPosition = new int[2];
    private final long animationOrigin = SystemClock.uptimeMillis();

    private Shader frost;
    private float thumbRadius;
    private float progress;
    private float downX;
    private float downY;
    private float downProgress;
    private int pointer = -1;
    private boolean dragging;
    private boolean movedVertically;
    private boolean committed;
    private ValueAnimator travel;

    StartSlider(Context context, boolean animate, Runnable start) {
        this(context, animate, WelcomeArt.font(context, 600), start);
    }

    StartSlider(Context context, boolean animate, Typeface typeface, Runnable start) {
        super(context);
        this.animate = animate;
        this.start = start;
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setFocusable(true);
        setClickable(true);
        setContentDescription("Start");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setMinimumHeight(Math.round(dp(64)));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(typeface);
        labelPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16,
            getResources().getDisplayMetrics()));
        labelPaint.setColor(0xfffff7f4);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int preferredWidth = Math.round(dp(352));
        setMeasuredDimension(resolveSize(preferredWidth, widthMeasureSpec),
            resolveSize(getSuggestedMinimumHeight(), heightMeasureSpec));
    }

    @Override
    protected void onSizeChanged(int width, int height, int previousWidth, int previousHeight) {
        super.onSizeChanged(width, height, previousWidth, previousHeight);
        if (width <= 0 || height <= 0) return;
        float edge = dp(3);
        track.set(edge, edge, width - edge, height - edge);
        float radius = track.height() / 2;
        thumbRadius = Math.max(1, Math.min(dp(22), radius - dp(5)));
        trackClip.reset();
        trackClip.addRoundRect(track, radius, radius, Path.Direction.CW);
        frost = new LinearGradient(0, track.top, width * .85f, track.bottom,
            new int[]{0x4af2f4ff, 0x35e7e7ff, 0x29d0e0f6},
            null, Shader.TileMode.CLAMP);
    }

    private boolean isRtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    private float thumbX() {
        float inset = thumbRadius + dp(7);
        float left = track.left + inset;
        float right = track.right - inset;
        if (right <= left) return track.centerX();
        float position = isRtl() ? 1f - progress : progress;
        return left + (right - left) * position;
    }

    /** Writes the thumb's center in window coordinates for the page reveal. */
    void getRevealCenter(int[] inWindow) {
        getLocationInWindow(windowPosition);
        inWindow[0] = windowPosition[0] + Math.round(thumbX());
        inWindow[1] = windowPosition[1] + Math.round(track.centerY());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (frost == null || track.isEmpty()) return;
        float radius = track.height() / 2;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(frost);
        canvas.drawRoundRect(track, radius, radius, paint);
        paint.setShader(null);

        float x = thumbX();
        float y = track.centerY();
        if (progress > 0) {
            int layer = canvas.save();
            canvas.clipPath(trackClip);
            paint.setColor(0x3abedfff);
            if (isRtl()) canvas.drawRect(x, track.top, track.right, track.bottom, paint);
            else canvas.drawRect(track.left, track.top, x, track.bottom, paint);
            canvas.restoreToCount(layer);
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(isFocused() && !isInTouchMode() ? 2 : 1));
        paint.setColor(isFocused() && !isInTouchMode() ? 0xe6e7ecff : 0x78dce6fa);
        canvas.drawRoundRect(track, radius, radius, paint);

        labelPaint.setAlpha(Math.round(255 * (1f - .78f * progress)));
        float baseline = y - (labelPaint.ascent() + labelPaint.descent()) / 2f;
        canvas.drawText("Start", track.centerX(), baseline, labelPaint);
        drawChevrons(canvas, y);
        drawThumb(canvas, x, y);
    }

    private void drawChevrons(Canvas canvas, float y) {
        boolean animated = animationsEnabled() && !committed && isShown() && hasWindowFocus();
        double phase = animated
            ? (SystemClock.uptimeMillis() - animationOrigin) % CHEVRON_PERIOD_MS / (double) CHEVRON_PERIOD_MS
            : 0;
        float direction = isRtl() ? -1 : 1;
        int count = track.width() < dp(232) ? 2 : 3;
        float firstX = isRtl() ? track.left + dp(18 + 9 * (count - 1))
            : track.right - dp(18 + 9 * (count - 1));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.6f));
        for (int i = 0; i < count; i++) {
            double pulse = .5 + .5 * Math.cos(2 * Math.PI * (phase - i * .17));
            int alpha = animated ? 90 + (int) (150 * pulse * pulse) : 112 + 37 * i;
            alpha = Math.round(alpha * (1 - .85f * progress));
            paint.setColor(alpha << 24 | 0x00f3f6ff);
            float x = firstX + direction * dp(i * 9);
            float tip = x + direction * dp(3.8f);
            canvas.drawLine(x, y - dp(4), tip, y, paint);
            canvas.drawLine(tip, y, x, y + dp(4), paint);
        }
        if (animated) postInvalidateDelayed(32);
    }

    private void drawThumb(Canvas canvas, float x, float y) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x38212b4c);
        canvas.drawCircle(x, y + dp(1.5f), thumbRadius + dp(1), paint);
        paint.setColor(isPressed() ? 0xffdfebfc : 0xfffaf5f3);
        canvas.drawCircle(x, y, thumbRadius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.85f));
        paint.setColor(0xff263655);
        float direction = isRtl() ? -1 : 1;
        float tip = x + direction * dp(6);
        float mid = x + direction * dp(1);
        canvas.drawLine(x - direction * dp(6), y, tip, y, paint);
        canvas.drawLine(mid, y - dp(5), tip, y, paint);
        canvas.drawLine(tip, y, mid, y + dp(5), paint);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(Button.class.getName());
        info.setHintText("Slide or activate to begin");
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || committed) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                stopTravel();
                pointer = event.getPointerId(0);
                downX = event.getX();
                downY = event.getY();
                downProgress = progress;
                dragging = false;
                movedVertically = false;
                setPressed(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                int index = event.findPointerIndex(pointer);
                if (index < 0) return false;
                updateDrag(event.getX(index), event.getY(index));
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) == pointer) release(false);
                return true;
            case MotionEvent.ACTION_UP:
                if (pointer != -1) {
                    updateDrag(event.getX(), event.getY());
                    boolean tap = !dragging && !movedVertically
                        && event.getX() >= 0 && event.getX() <= getWidth()
                        && event.getY() >= 0 && event.getY() <= getHeight();
                    release(tap || dragging && progress >= COMMIT_DISTANCE);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                release(false);
                return true;
            default:
                return true;
        }
    }

    private void updateDrag(float x, float y) {
        float dx = x - downX;
        float dy = y - downY;
        if (!dragging && !movedVertically) {
            if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            } else if (Math.abs(dy) > slop) {
                movedVertically = true;
                setPressed(false);
            }
        }
        if (dragging) {
            float distance = Math.max(1, track.width() - 2 * (thumbRadius + dp(7)));
            float forward = isRtl() ? -dx : dx;
            progress = Math.max(0f, Math.min(1f, downProgress + forward / distance));
            invalidate();
        }
    }

    private void release(boolean activate) {
        pointer = -1;
        dragging = false;
        movedVertically = false;
        setPressed(false);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        if (activate) performClick();
        else animateTo(0f, 210, null);
    }

    @Override
    public boolean performClick() {
        if (committed || !isEnabled()) return false;
        super.performClick();
        committed = true;
        animateTo(1f, 280, start);
        return true;
    }

    private void animateTo(float destination, int duration, Runnable finished) {
        stopTravel();
        if (!animationsEnabled() || progress == destination) {
            progress = destination;
            invalidate();
            if (finished != null) finished.run();
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(progress, destination);
        travel = animator;
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator(1.65f));
        animator.addUpdateListener(frame -> {
            progress = (float) frame.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (travel != animation) return;
                travel = null;
                if (finished != null) finished.run();
            }
        });
        animator.start();
    }

    private void stopTravel() {
        if (travel == null) return;
        ValueAnimator previous = travel;
        travel = null;
        previous.cancel();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        invalidate();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopTravel();
        super.onDetachedFromWindow();
    }

    private boolean animationsEnabled() {
        return animate && ValueAnimator.areAnimatorsEnabled();
    }

    private float dp(float value) {
        return density * value;
    }
}
