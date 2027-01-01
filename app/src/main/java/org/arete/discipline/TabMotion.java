package org.arete.discipline;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroupOverlay;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Retains transition progress when CalendarActivity rebuilds the page or dock. */
final class TabMotion {
    private static final PathInterpolator EASE = new PathInterpolator(.25f,.12f,.24f,1f);
    private static final int DURATION = 210;
    private int lastTab = -1;
    private ViewGroupOverlay layer;
    private View outgoing, incoming;
    private ValueAnimator transition, slide;
    private float offset, fromX, fromAlpha;

    private Bar activeBar;
    private float center, destination;
    private int barWidth, direction;

    boolean prepare(ScrollView host, int tab, boolean motion) {
        int previous = lastTab;
        lastTab = tab;
        // A data refresh can replace a page partway through a user-initiated change.
        if (tab == previous && transition != null) return true;

        boolean change = motion && previous != tab && previous >= 0 && previous <= 2
            && tab >= 0 && tab <= 2 && host.isAttachedToWindow() && host.isLaidOut()
            && host.getChildCount() == 1 && host.getChildAt(0).isLaidOut();
        if (!change) {
            if (transition != null) transition.end();
            return false;
        }

        // For a second quick tap, carry forward whichever page is more visible.
        boolean retain = transition != null && outgoing.getAlpha() > incoming.getAlpha();
        if (transition != null) {
            transition.removeAllListeners();
            transition.cancel();
            transition = null;
        }
        if (!retain) {
            clearOverlay();
            layer = host.getOverlay();
            outgoing = host.getChildAt(0);
            int y = host.getScrollY();
            host.removeView(outgoing);
            outgoing.setClipBounds(new Rect(0,y,host.getWidth(),y+host.getHeight()));
            outgoing.offsetTopAndBottom(-y);
            layer.add(outgoing);
        }
        int sign = tab > previous ? 1 : -1;
        if (host.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) sign = -sign;
        offset = sign * 10f * host.getResources().getDisplayMetrics().density;
        fromAlpha = outgoing.getAlpha();
        fromX = outgoing.getTranslationX();
        return true;
    }

    void enter(View next) {
        if (outgoing == null) return;
        incoming = next;
        if (transition != null) {
            crossfade((float)transition.getAnimatedValue());
            return;
        }
        transition = ValueAnimator.ofFloat(0f,1f);
        transition.setDuration(DURATION);
        transition.setInterpolator(EASE);
        transition.addUpdateListener(frame -> crossfade((float)frame.getAnimatedValue()));
        transition.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                clearOverlay();
                incoming = null;
                transition = null;
            }
        });
        transition.start();
    }

    private void crossfade(float progress) {
        float remaining = fromAlpha*(1f-progress);
        outgoing.setAlpha(remaining);
        outgoing.setTranslationX(fromX-offset*.55f*progress);
        incoming.setAlpha(1f-remaining);
        incoming.setTranslationX(offset*remaining);
    }

    private void clearOverlay() {
        if (outgoing != null) layer.remove(outgoing);
        outgoing = null;
        layer = null;
    }

    void finish() {
        if (transition != null) transition.end();
        if (slide != null) slide.end();
    }

    LinearLayout bar(Context context, boolean dark, boolean motion) {
        if (!motion) finish();
        return new Bar(context,dark,motion);
    }

    private final class Bar extends LinearLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean motion;
        private float halfWidth, top, bottom;

        Bar(Context context, boolean dark, boolean motion) {
            super(context);
            this.motion = motion;
            setGravity(Gravity.CENTER_VERTICAL);
            paint.setColor(dark ? 0xff36324a : 0xffefecfa);
        }

        @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
            super.onLayout(changed,l,t,r,b);
            for (int i=0;i<getChildCount();i++) {
                View cell = getChildAt(i);
                if (!cell.isSelected()) continue;
                activeBar = this;
                top = cell.getTop();
                bottom = cell.getBottom();
                halfWidth = cell.getWidth()*.5f;
                float target = cell.getLeft()+halfWidth;
                boolean canSlide = motion && barWidth == getWidth() && direction == getLayoutDirection();
                barWidth = getWidth();
                direction = getLayoutDirection();
                if (canSlide && target == destination) return;
                if (slide != null) slide.cancel();
                destination = target;
                if (canSlide && center != target) movePill();
                else center = target;
                return;
            }
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            float radius = (bottom-top)*.5f;
            canvas.drawRoundRect(center-halfWidth,top,center+halfWidth,bottom,radius,radius,paint);
            super.dispatchDraw(canvas);
        }

        @Override protected void onDetachedFromWindow() {
            if (activeBar == this) activeBar = null;
            super.onDetachedFromWindow();
        }
    }

    // A single animated coordinate keeps the pill rigid throughout the slide.
    private void movePill() {
        slide = ValueAnimator.ofFloat(center,destination);
        slide.setDuration(DURATION);
        slide.setInterpolator(EASE);
        slide.addUpdateListener(frame -> {
            center = (float)frame.getAnimatedValue();
            if (activeBar != null) activeBar.invalidate();
        });
        slide.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { slide = null; }
        });
        slide.start();
    }
}
