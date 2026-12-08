package org.arete.discipline;

import android.content.Context;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ScrollView;

/** Gives horizontal page gestures priority only after the user's intent is clear. */
final class PageScroll extends ScrollView {
    interface Navigation {
        boolean canStartSwipe(PageScroll source, float x, float y);
        boolean hasPage(PageScroll source, int direction);
        void previewSwipe(PageScroll source, float translation);
        void finishSwipe(PageScroll source, int direction);
    }

    private final Navigation navigation;
    private final int slop, edgeInset, minSwipe;
    private final int[] location = new int[2];
    private boolean tracking, dragging, leaving;
    private float startX, startY;

    PageScroll(Context context, Navigation navigation) {
        super(context);
        this.navigation = navigation;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        edgeInset = Visuals.dp(context, 24);
        minSwipe = Visuals.dp(context, 54);
        setClipToPadding(false);
        setVerticalScrollBarEnabled(false);
    }

    void setLeaving() {
        leaving = true;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (leaving) return true;
        int action = event.getActionMasked();
        float x = event.getRawX();
        float y = event.getRawY();
        if (action == MotionEvent.ACTION_DOWN) {
            getLocationOnScreen(location);
            startX = x;
            startY = y;
            dragging = false;
            tracking = x > location[0] + edgeInset && x < location[0] + getWidth() - edgeInset
                && navigation.canStartSwipe(this, x, y);
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            tracking = false;
            if (dragging) navigation.previewSwipe(this, 0);
        } else if (action == MotionEvent.ACTION_MOVE && tracking) {
            float dx = x - startX;
            float dy = y - startY;
            if (!dragging) {
                if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    dragging = true;
                } else if (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) {
                    tracking = false;
                }
            }
            if (dragging) {
                boolean adjacent = navigation.hasPage(this, directionFor(dx));
                navigation.previewSwipe(this, dx * (adjacent ? .82f : .16f));
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean consumed = dragging;
            if (consumed) {
                float distance = x - startX;
                int direction = directionFor(distance);
                float threshold = Math.max(minSwipe, getWidth() * .17f);
                boolean commits = tracking && action == MotionEvent.ACTION_UP
                    && Math.abs(distance) >= threshold && navigation.hasPage(this, direction);
                navigation.finishSwipe(this, commits ? direction : 0);
            }
            tracking = dragging = false;
            if (consumed) return true;
        }
        return dragging || super.dispatchTouchEvent(event);
    }

    private int directionFor(float horizontalDistance) {
        return horizontalDistance < 0 ? 1 : -1;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (navigation.hasPage(this, -1)) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT);
        }
        if (navigation.hasPage(this, 1)) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT);
        }
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        int direction = 0;
        if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId()) direction = -1;
        if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.getId()) direction = 1;
        if (direction != 0 && navigation.hasPage(this, direction)) {
            navigation.finishSwipe(this, direction);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
