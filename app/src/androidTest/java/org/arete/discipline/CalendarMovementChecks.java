package org.arete.discipline;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Exercise the actual touch path on an isolated, unlocked emulator after onboarding. */
final class CalendarMovementChecks {
    private final Instrumentation test;
    private final Context context;
    private CalendarActivity activity;
    private View root;
    private String period;
    private Point previous, next;
    private String movement;
    private final ViewTreeObserver.OnDrawListener watch = () -> {
        // Observe the final position after any one-shot pre-draw scroll correction.
        // A press scales the button very slightly. A translated grid or a scroll reset moves it much more.
        if (movement == null) {
            inspect("Previous " + period, previous);
            inspect("Next " + period, next);
        }
    };

    private CalendarMovementChecks(Instrumentation test) {
        this.test = test;
        context = test.getTargetContext();
    }

    static void run(Instrumentation instrumentation) throws Exception {
        new CalendarMovementChecks(instrumentation).exercise();
    }

    private <T> T main(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        test.runOnMainSync(task);
        return task.get();
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Calendar movement: " + message);
    }

    private void exercise() throws Exception {
        check(!WelcomeActivity.isNeeded(context), "finish onboarding before running this check");
        try {
            activity = (CalendarActivity)test.startActivitySync(new Intent(context, CalendarActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(LauncherWidgets.EXTRA_DESTINATION, "agenda"));
            root = main(() -> activity.getWindow().getDecorView());
            LocalDate today = LocalDate.now();
            anchor("week", today);
            touch("Next week");
            touch("Next week");
            touch("Previous week");
            verify("Quick forward / back taps", today.plusWeeks(1));
            tap("Previous week", today);
            LocalDate neighbor = today.plusDays(today.getDayOfWeek() == DayOfWeek.SUNDAY ? -1 : 1);
            tap(day(neighbor), neighbor);
            tap(day(today), today);
            swipe(true, today.plusWeeks(1));
            swipe(false, today);
            unwatch();

            // The agenda shortcut handler accepts a deterministic date without changing the device clock.
            // In a Monday-first calendar these months naturally span four, five, five and six rows.
            LocalDate feb = LocalDate.of(2027, 2, 17);
            test.runOnMainSync(() -> activity.onNewIntent(new Intent()
                .setClassName(context, context.getPackageName() + ".MistLaunch")
                .putExtra(LauncherWidgets.EXTRA_DESTINATION, "agenda")
                .putExtra(LauncherWidgets.EXTRA_EVENT_DAY, feb.toString())));
            settle();
            touch("Show month");
            anchor("month", feb);
            tap("Next month", feb.plusMonths(1));
            swipe(true, feb.plusMonths(2));
            tap("Next month", feb.plusMonths(3));
            for (int i = 4; i <= 7; i++) tap("Next month", feb.plusMonths(i));
            for (int i = 6; i >= 3; i--) tap("Previous month", feb.plusMonths(i));
            LocalDate may = LocalDate.of(2027, 5, 21);
            tap(day(may), may);
            swipe(false, may.minusMonths(1));
            tap("Previous month", may.minusMonths(2));
            swipe(false, may.minusMonths(3));
        } finally {
            if (root != null) unwatch();
            if (activity != null) test.runOnMainSync(activity::finish);
            test.waitForIdleSync();
        }
    }

    private static String day(LocalDate date) {
        return date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL));
    }

    private View find(View v, String label) {
        if (v.getVisibility() != View.VISIBLE) return null;
        CharSequence description = v.getContentDescription();
        if ((description != null && (label.contentEquals(description) || (label + ", entries scheduled").contentEquals(description)))
            || v instanceof TextView text && label.contentEquals(text.getText())) return v;
        if (v instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View child = find(group.getChildAt(i), label);
            if (child != null) return child;
        }
        return null;
    }

    private View require(String label) {
        View v = find(root, label);
        check(v != null, "missing " + label);
        return v;
    }

    private static Point center(View v) {
        int[] xy = new int[2];
        v.getLocationOnScreen(xy);
        return new Point(xy[0] + v.getWidth() / 2, xy[1] + v.getHeight() / 2);
    }

    private void settle() {
        test.waitForIdleSync();
        SystemClock.sleep(540); // Cover the existing tab, grid and pending connection animations.
        test.waitForIdleSync();
    }

    private void anchor(String unit, LocalDate date) throws Exception {
        settle();
        main(() -> {
            period = unit;
            View arrow = require("Next " + period);
            View parent = arrow;
            while (!(parent instanceof ScrollView) && parent.getParent() instanceof View v) parent = v;
            check(parent instanceof ScrollView, "expected the scrollable Plan page");
            // Keep the controls clear of the floating dock. A nonzero offset catches lost scroll.
            int desired = Math.min(parent.getHeight() - activity.d(115), activity.d(unit.equals("week") ? 305 : 500));
            parent.scrollBy(0, center(arrow).y - (center(parent).y - parent.getHeight() / 2) - desired);
            return null;
        });
        test.waitForIdleSync();
        main(() -> {
            previous = center(require("Previous " + period));
            next = center(require("Next " + period));
            check(require(day(date)).isSelected(), "initial " + unit + " selection " + date);
            movement = null;
            root.getViewTreeObserver().addOnDrawListener(watch);
            return null;
        });
    }

    private void unwatch() {
        test.runOnMainSync(() -> root.getViewTreeObserver().removeOnDrawListener(watch));
    }

    private void inspect(String label, Point anchor) {
        View control = find(root, label);
        if (control == null) {
            movement = label + " disappeared during navigation";
            return;
        }
        Point actual = center(control);
        if (Math.abs(actual.x - anchor.x) > 2 || Math.abs(actual.y - anchor.y) > 2)
            movement = label + " jumped from " + anchor + " to " + actual;
    }

    private void verify(String action, LocalDate expected) throws Exception {
        settle();
        main(() -> {
            check(movement == null, action + " — " + movement);
            check(require(day(expected)).isSelected(), action + " expected " + expected);
            check(previous.equals(center(require("Previous " + period)))
                && next.equals(center(require("Next " + period))), action + " changed the settled arrow coordinates");
            return null;
        });
    }

    private void tap(String label, LocalDate expected) throws Exception {
        touch(label);
        verify(label, expected);
    }

    private void touch(String label) throws Exception {
        Point at = main(() -> {
            View v = require(label);
            Rect visible = new Rect();
            check(activity.hasWindowFocus() && v.getGlobalVisibleRect(visible), label + " must be visible");
            return center(v);
        });
        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN, at.x, at.y);
        send(down, MotionEvent.ACTION_UP, at.x, at.y);
    }

    private void swipe(boolean forward, LocalDate expected) throws Exception {
        // Swipe through the date cells with real pointer events, not a direct call to moveDate.
        Point from = forward ? next : previous, to = forward ? previous : next;
        int y = from.y - activity.d(50);
        long down = SystemClock.uptimeMillis();
        for (int step = 0; step <= 8; step++) {
            if (step != 0) SystemClock.sleep(16);
            int action = step == 0 ? MotionEvent.ACTION_DOWN : step == 8 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            send(down, action, from.x + (to.x - from.x) * (step + 1) / 10f, y);
        }
        verify((forward ? "Forward " : "Backward ") + period + " swipe", expected);
    }

    private void send(long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { test.sendPointerSync(event); }
        finally { event.recycle(); }
    }
}
