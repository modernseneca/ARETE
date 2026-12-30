package org.arete.discipline;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Locale;

/** Seven days of actual local completions, including days before a habit was archived. */
final class WeeklyReview {
    private static final int MATCH = -1, WRAP = -2;
    private static final int DAYS = 7;
    private final Activity host;
    private final int ink, muted, accent, surface, tint;
    private final boolean motion;
    private final Summary week;

    static final class Summary {
        final LocalDate start;
        final int[] tasks = new int[DAYS];
        final int[] checks = new int[DAYS];
        private final HashMap<String, Integer> repetitions = new HashMap<>();
        private int repeatDays;
        private String repeatName;
        int completed, checkedIn, possible, previousTasks;

        Summary(LocalDate today) {
            start = today.minusDays(DAYS - 1);
        }

        void addTask(LocalDate completedOn) {
            // Older backups only have a due date. It cannot tell us when work happened.
            if (completedOn == null) return;
            long index = ChronoUnit.DAYS.between(start, completedOn);
            if (index >= 0 && index < DAYS) {
                tasks[(int) index]++;
                completed++;
            } else if (index < 0 && index >= -DAYS) {
                previousTasks++;
            }
        }

        void addHabit(int day, String id, String name, boolean done) {
            possible++;
            if (!done) return;
            checks[day]++;
            checkedIn++;
            int count = repetitions.getOrDefault(id, 0) + 1;
            repetitions.put(id, count);
            if (count > repeatDays && !name.trim().isEmpty()) {
                repeatDays = count;
                repeatName = name;
            }
        }

        String habitHighlight() {
            return repeatDays < 2 ? "" : "You checked off “" + repeatName + "” on " + repeatDays + " days.";
        }

        int total(int day) {
            return tasks[day] + checks[day];
        }

        int activeDays() {
            int count = 0;
            for (int i = 0; i < DAYS; i++) if (total(i) > 0) count++;
            return count;
        }

        int peak() {
            int best = 0;
            for (int i = 1; i < DAYS; i++) if (total(i) > total(best)) best = i;
            return best;
        }

        String highPoint() {
            int best = peak();
            if (total(best) == 0) return "";
            int tied = 0;
            for (int i = 0; i < DAYS; i++) if (total(i) == total(best)) tied++;
            if (tied == DAYS) return "You made progress every day this week.";
            String name = start.plusDays(best).getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
            String details = quantity(tasks[best], "task");
            if (tasks[best] == 0) details = quantity(checks[best], "habit check-in");
            else if (checks[best] > 0) details += " and " + quantity(checks[best], "habit check-in");
            if (tied > 1) return "On " + tied + " days you logged " + quantity(total(best), "completion") + " each.";
            return name + " led the week with " + details + ".";
        }
    }

    static void show(Activity host, boolean dark) {
        new WeeklyReview(host, dark).open();
    }

    private WeeklyReview(Activity host, boolean dark) {
        this.host = host;
        ink = dark ? 0xfff8f6ff : 0xff182e29;
        muted = dark ? 0xffcac7df : 0xff50605b;
        accent = dark ? 0xffded6ff : 0xff17493e;
        surface = dark ? 0xff141426 : 0xfffbf8f1;
        tint = dark ? 0xff30294b : 0xffdcedde;
        Store store = new Store(host);
        motion = ValueAnimator.areAnimatorsEnabled() && !store.data.optBoolean("reducedMotion")
            && !store.data.optBoolean("batterySaver") && !host.getSystemService(PowerManager.class).isPowerSaveMode();
        week = new Summary(LocalDate.now());
        for (CalendarStore.Entry item : new CalendarStore(host).all()) {
            if (item.done) week.addTask(item.completedOn);
        }
        for (int i = 0; i < DAYS; i++) {
            LocalDate date = week.start.plusDays(i);
            for (JSONObject habit : store.active(date)) {
                String id = habit.optString("id");
                week.addHabit(i, id, habit.optString("name"), store.done(id, date.toString()));
            }
        }
    }

    private void open() {
        Dialog dialog = new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = column();
        sheet.setPadding(dp(22), dp(12), dp(22), dp(16));
        GradientDrawable wash = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{tint, surface, surface});
        wash.setCornerRadius(dp(30));
        sheet.setBackground(wash);
        ScrollView scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = column();
        scroll.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));
        body.setPadding(0, dp(10), 0, dp(16));
        TextView title = label(body, "Your week", 32, ink, true, 0);
        title.setLetterSpacing(-.04f);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        DateTimeFormatter date = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
        label(body, date.format(week.start) + " – " + date.format(week.start.plusDays(DAYS - 1)), 14, muted, false, 3);
        int active = week.activeDays();
        if (active == 0) {
            label(body, "A fresh start", 22, ink, true, 26);
            label(body, "Check off a task or habit to see your last seven days here.", 16, muted, false, 6);
        } else {
            label(body, quantity(week.completed, "task") + "  ·  " + quantity(week.checkedIn, "habit check-in"),
                16, ink, true, 23);
            addChart(body);
            label(body, week.highPoint(), 17, ink, true, 20);
            if (week.previousTasks > 0) {
                label(body, "You finished " + quantity(week.completed, "task") + " this week and "
                    + week.previousTasks + " in the previous seven days.", 14, muted, false, 7);
            }
            if (week.possible > 0) addHabits(body);
        }
        sheet.addView(scroll, new LinearLayout.LayoutParams(MATCH, WRAP, 1f));
        Button close = new Button(host);
        close.setAllCaps(false);
        close.setText("Done");
        close.setTextSize(16);
        close.setTextColor(surface);
        close.setMinHeight(dp(50));
        close.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55797979), rounded(accent, 28), null));
        close.setOnClickListener(v -> dialog.dismiss());
        sheet.addView(close, new LinearLayout.LayoutParams(MATCH, WRAP));
        dialog.setContentView(sheet);
        Window window = dialog.getWindow();
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.38f);
        int width = Math.min(500, host.getResources().getConfiguration().screenWidthDp - 16);
        window.setLayout(dp(width), WRAP);
        dialog.show();
    }

    private void addChart(LinearLayout body) {
        LinearLayout chart = new LinearLayout(host);
        chart.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        chart.setGravity(Gravity.BOTTOM);
        chart.setPadding(0, dp(16), 0, 0);
        body.addView(chart, new LinearLayout.LayoutParams(MATCH, WRAP));
        int peak = week.total(week.peak());
        for (int i = 0; i < DAYS; i++) {
            LinearLayout day = column();
            day.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            LocalDate date = week.start.plusDays(i);
            int count = week.total(i);
            day.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            day.setContentDescription(date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                + ", " + quantity(week.tasks[i], "task") + ", " + quantity(week.checks[i], "habit check-in"));
            TextView value = label(day, Integer.toString(count), 13, ink, true, 0);
            value.setGravity(Gravity.CENTER);
            value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            View bar = new View(host);
            int height = Math.round(dp(84) * count / (float) peak);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(16), height);
            size.topMargin = dp(5);
            day.addView(bar, size);
            bar.setBackground(rounded(accent, 8));
            if (motion && height > 0) {
                bar.setPivotY(height);
                bar.setScaleY(0f);
                bar.animate().scaleY(1f).setStartDelay(35L * i).setDuration(340).start();
            }
            TextView weekday = label(day, date.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                12, muted, false, 7);
            weekday.setGravity(Gravity.CENTER);
            weekday.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            chart.addView(day, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
    }

    private void addHabits(LinearLayout body) {
        label(body, "Habit consistency", 16, ink, true, 19);
        label(body, week.checkedIn + " of " + week.possible + " planned check-ins", 14, muted, false, 4);
        LinearLayout track = new LinearLayout(host);
        track.setBackground(rounded(tint, 5));
        track.setWeightSum(week.possible);
        LinearLayout.LayoutParams trackSize = new LinearLayout.LayoutParams(MATCH, dp(8));
        trackSize.topMargin = dp(11);
        body.addView(track, trackSize);
        View fill = new View(host);
        fill.setBackground(rounded(accent, 5));
        track.addView(fill, new LinearLayout.LayoutParams(0, MATCH, week.checkedIn));
        String highlight = week.habitHighlight();
        if (!highlight.isEmpty()) label(body, highlight, 15, ink, false, 12);
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(host);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private TextView label(LinearLayout parent, String value, int size, int color, boolean medium, int margin) {
        TextView text = new TextView(host);
        text.setText(value);
        text.setTextSize(size);
        text.setTypeface(medium ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.topMargin = dp(margin);
        parent.addView(text, params);
        return text;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private int dp(int value) { return Math.round(host.getResources().getDisplayMetrics().density * value); }
    private static String quantity(int n, String label) { return n + " " + label + (n == 1 ? "" : "s"); }
}
