package org.arete.discipline;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;

/** Low-frequency decorative motion, suspended while covered or scrolled out of view. */
abstract class AmbientArtView extends View {
    private final boolean motion;
    private final Rect visibleArea = new Rect();
    private final ViewTreeObserver.OnScrollChangedListener scrollListener = this::updateVisibility;
    private boolean onScreen;

    AmbientArtView(Context context, boolean motion) {
        super(context);
        this.motion = motion;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (motion) getViewTreeObserver().addOnScrollChangedListener(scrollListener);
    }

    @Override protected void onDetachedFromWindow() {
        if (motion) getViewTreeObserver().removeOnScrollChangedListener(scrollListener);
        onScreen = false;
        super.onDetachedFromWindow();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) updateVisibility();
        else onScreen = false;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        updateVisibility();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        updateVisibility();
    }

    private void updateVisibility() {
        boolean visible = isAttachedToWindow() && hasWindowFocus() && getWindowVisibility() == VISIBLE
            && isShown() && getLocalVisibleRect(visibleArea);
        if (visible && !onScreen) invalidate();
        onScreen = visible;
    }

    @Override protected final void onDraw(Canvas canvas) {
        boolean moving = motion && ValueAnimator.areAnimatorsEnabled();
        // Share a clock so a new view after a check-off continues the existing motion.
        drawArt(canvas, moving ? SystemClock.uptimeMillis() * .001 : 0);
        if (moving && onScreen) postInvalidateDelayed(48);
    }

    abstract void drawArt(Canvas canvas, double seconds);
}
