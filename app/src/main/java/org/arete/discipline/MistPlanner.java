package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Three small, independent views of the user's existing planner. */
final class MistPlanner {
    private static final int[] DAYS = {R.id.mist_day_0, R.id.mist_day_1, R.id.mist_day_2, R.id.mist_day_3,
        R.id.mist_day_4, R.id.mist_day_5, R.id.mist_day_6};
    private static final int[] ROWS = {R.id.mist_task_0, R.id.mist_task_1, R.id.mist_task_2};
    private static final int[] NAMES = {R.id.mist_task_name_0, R.id.mist_task_name_1, R.id.mist_task_name_2};
    private static final int[] TICKS = {R.id.mist_task_tick_0, R.id.mist_task_tick_1, R.id.mist_task_tick_2};
    private static final String SELECTED = "selected", OBSERVED = "observed", HABIT = "habit";
    private static final String RECENT = "recent", RECENT_DAY = "recentDate";
    private static final int SPAN = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;

    private MistPlanner() {}

    static RemoteViews render(Context c, int id, String kind, ZonedDateTime now, boolean dark,
                              int width, int height, boolean preview) {
        return switch (kind) {
            case "week" -> week(c, id, now, dark, width, height, preview);
            case "tasks" -> tasks(c, id, now.toLocalDate(), dark, width, height, preview);
            case "habit" -> habit(c, id, now.toLocalDate(), dark, width, height, preview);
            default -> throw new IllegalArgumentException("Unknown planner widget");
        };
    }

    /** Reject yesterday's pending intents and repeated deliveries of the same state change. */
    static void act(Context c, int id, String action, String value) {
        if (value == null || value.isEmpty()) return;
        LocalDate today = LocalDate.now();
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        if ("selectDay".equals(action)) {
            LocalDate selected = date(value);
            if (selected != null && monday(selected).equals(monday(today))) {
                prefs.edit().putString(SELECTED, value).putString(OBSERVED, today.toString()).apply();
            }
            return;
        }
        String[] fields = value.split("\\|", 3);
        if (!today.toString().equals(fields[0])) return;
        if (fields.length == 2 && "habitNext".equals(action)) {
            List<JSONObject> list = new Store(c).active(today);
            if (list.size() < 2) return;
            int current = index(list, prefs.getString(HABIT, ""));
            if (!fields[1].equals(list.get(current).optString("id"))) return;
            String next = list.get((current + 1) % list.size()).optString("id");
            prefs.edit().putString(HABIT, next).apply();
            return;
        }
        if (fields.length != 3 || fields[2].isEmpty() || !("1".equals(fields[1]) || "0".equals(fields[1]))) return;
        boolean expected = "1".equals(fields[1]);
        String target = fields[2];
        if ("task".equals(action)) {
            if (new CalendarStore(c).toggleWidgetTask(target, today, expected)) {
                prefs.edit().putString(RECENT_DAY, fields[0]).putString(RECENT, target).apply();
            }
        } else if ("checkin".equals(action)) {
            Store tracker = new Store(c);
            List<JSONObject> list = tracker.active(today);
            if (list.isEmpty() || !target.equals(list.get(index(list, prefs.getString(HABIT, ""))).optString("id"))) return;
            if (tracker.done(target, fields[0]) == expected) tracker.toggle(target, fields[0]);
        }
    }

    private static int index(List<JSONObject> list, String selected) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).optString("id").equals(selected)) return i;
        return 0;
    }

    private static LocalDate date(String text) {
        try { return LocalDate.parse(text); }
        catch (DateTimeParseException invalid) { return null; }
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static String state(LocalDate today, boolean checked, String target) {
        return today + (checked ? "|1|" : "|0|") + target;
    }

    private static void background(RemoteViews view, int id, int res) {
        view.setInt(id, "setBackgroundResource", res);
    }

    private static void size(RemoteViews view, int id, int sp) {
        view.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp);
    }

    private static void pad(Context c, RemoteViews view, int id, int x, int y) {
        float density = c.getResources().getDisplayMetrics().density;
        int h = Math.round(x * density), v = Math.round(y * density);
        view.setViewPadding(id, h, v, h, v);
    }

    private static boolean compact(Context c, int height) {
        return height < 158 || c.getResources().getConfiguration().fontScale > 1.18f;
    }

    private static RemoteViews week(Context c, int id, ZonedDateTime now, boolean dark,
                                    int width, int height, boolean preview) {
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.mist_week);
        boolean small = compact(c, height);
        background(view, R.id.mist_week_root, MistWidgets.panel(dark));
        pad(c, view, R.id.mist_week_root, width < 300 ? 9 : 14, small ? 6 : 11);
        LocalDate today = preview ? LocalDate.of(2027, 1, 6) : now.toLocalDate();
        LocalDate first = monday(today), selected = today;
        if (!preview) {
            SharedPreferences prefs = MistWidgets.prefs(c, id);
            if (today.toString().equals(prefs.getString(OBSERVED, ""))) {
                LocalDate last = date(prefs.getString(SELECTED, ""));
                if (last != null && monday(last).equals(first)) selected = last;
            }
        }
        Locale locale = Locale.getDefault();
        String dayKey = selected.toString();
        int ink = MistWidgets.ink(dark), muted = MistWidgets.muted(dark);
        view.setTextViewText(R.id.mist_week_month, selected.getMonth().getDisplayName(TextStyle.FULL, locale));
        view.setTextColor(R.id.mist_week_month, ink);
        size(view, R.id.mist_week_month, small ? 18 : 22);
        view.setTextViewText(R.id.mist_week_reset, today.equals(selected) ? "This week" : "Today");
        view.setTextColor(R.id.mist_week_reset, dark ? 0xffeee9ff : 0xff5e498f);
        background(view, R.id.mist_week_reset, dark ? R.drawable.mist_plan_badge_night : R.drawable.mist_plan_badge);
        if (!preview) {
            view.setOnClickPendingIntent(R.id.mist_week_month, MistWidgets.open(c, id, "agenda", dayKey));
            view.setOnClickPendingIntent(R.id.mist_week_reset, today.equals(selected)
                ? MistWidgets.open(c, id, "agenda", dayKey) : MistWidgets.action(c, id, "selectDay", today.toString()));
        }
        for (int i = 0; i < 7; i++) {
            int cell = DAYS[i];
            LocalDate day = first.plusDays(i);
            boolean chosen = selected.equals(day);
            String weekday = day.getDayOfWeek().getDisplayName(TextStyle.NARROW, locale);
            SpannableString text = new SpannableString(weekday + "\n" + day.getDayOfMonth());
            int start = weekday.length() + 1;
            int tint = chosen ? (dark ? 0xff302648 : 0xffffffff) : ink;
            text.setSpan(new ForegroundColorSpan(chosen ? tint : muted), 0, weekday.length(), SPAN);
            text.setSpan(new RelativeSizeSpan(1.32f), start, text.length(), SPAN);
            text.setSpan(new StyleSpan(Typeface.BOLD), start, text.length(), SPAN);
            size(view, cell, small ? 11 : 12);
            view.setTextColor(cell, tint);
            view.setTextViewText(cell, text);
            background(view, cell, chosen ? (dark ? R.drawable.mist_plan_pill_night : R.drawable.mist_plan_pill)
                : android.R.color.transparent);
            view.setContentDescription(cell, day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale))
                + (chosen ? ", selected" : ""));
            if (!preview) view.setOnClickPendingIntent(cell, MistWidgets.action(c, id, "selectDay", day.toString()));
        }
        Appointment next = preview ? new Appointment("", "Design review", "10:30 – 11:00  ·  Studio", 0, 0, false)
            : appointment(c, now, selected);
        String title = next == null ? "No events" : next.title;
        String detail = next == null ? "＋ Add an event" : next.detail;
        boolean single = height < 115 || c.getResources().getConfiguration().fontScale > 1.45f;
        view.setTextViewText(R.id.mist_week_title, single ? title + "  ·  " + detail : title);
        view.setTextColor(R.id.mist_week_title, ink);
        size(view, R.id.mist_week_title, small ? 14 : 16);
        view.setTextViewText(R.id.mist_week_detail, detail);
        view.setTextColor(R.id.mist_week_detail, muted);
        size(view, R.id.mist_week_detail, small ? 12 : 13);
        view.setViewVisibility(R.id.mist_week_detail, single ? View.GONE : View.VISIBLE);
        view.setContentDescription(R.id.mist_week_appointment, title + ", " + detail);
        if (!preview) {
            boolean local = next != null && !next.id.isEmpty();
            view.setOnClickPendingIntent(R.id.mist_week_appointment, MistWidgets.open(c, id,
                next == null ? "addEvent" : local ? "reminder" : "agenda", local ? next.id : dayKey));
        }
        return view;
    }

    static final class Appointment {
        final String id, title, detail;
        final long start, end;
        final boolean allDay;

        Appointment(String id, String title, String detail, long start, long end, boolean allDay) {
            this.id = id;
            this.title = title;
            this.detail = detail;
            this.start = start;
            this.end = end;
            this.allDay = allDay;
        }

        int rank(long now) {
            if (allDay) return 1;
            return start >= now || end > now ? 0 : 2;
        }
    }

    static Appointment appointment(Context c, ZonedDateTime now, LocalDate date) {
        DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a");
        List<Appointment> events = new ArrayList<>();
        for (CalendarStore.Entry entry : new CalendarStore(c).on(date)) {
            if (!entry.event) continue;
            boolean allDay = entry.start == null;
            long start = date.atTime(allDay ? LocalTime.MIN : entry.start).atZone(now.getZone()).toInstant().toEpochMilli();
            long end = entry.end == null ? start : date.atTime(entry.end).atZone(now.getZone()).toInstant().toEpochMilli();
            events.add(new Appointment(entry.id, entry.title, when(clock, entry.start, entry.end), start, end, allDay));
        }
        Set<Long> linked = LifeConnections.selectedCalendars(c);
        if (!linked.isEmpty()) {
            for (DeviceCalendar.Occurrence item : new DeviceCalendar(c).on(date, now.getZone(), linked)) {
                String timing = when(clock, item.start, item.end);
                if (!item.allDay && item.startDate.isBefore(date)) timing = "Until " + clock.format(item.end);
                if (!item.allDay && item.endDate.isAfter(date)) timing = item.startDate.isBefore(date)
                    ? "All day" : "From " + clock.format(item.start);
                events.add(new Appointment("", item.title, timing + (item.location.isEmpty() ? "" : "  ·  " + item.location),
                    item.beginMillis, item.endMillis, item.allDay));
            }
        }
        long instant = date.equals(now.toLocalDate()) ? now.toInstant().toEpochMilli() : Long.MIN_VALUE;
        return events.stream().min(Comparator.comparingInt((Appointment a) -> a.rank(instant))
            .thenComparingLong(a -> a.rank(instant) == 2 ? -a.start : a.start)).orElse(null);
    }

    private static String when(DateTimeFormatter clock, LocalTime start, LocalTime end) {
        if (start == null) return "All day";
        return clock.format(start) + (end == null || start.equals(end) ? "" : " – " + clock.format(end));
    }

    private static RemoteViews tasks(Context c, int id, LocalDate today, boolean dark, int width, int height,
                                     boolean preview) {
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.mist_tasks);
        boolean small = compact(c, height);
        background(view, R.id.mist_tasks_root, dark ? R.drawable.mist_plan_plum_night : R.drawable.mist_plan_plum);
        pad(c, view, R.id.mist_tasks_root, width < 260 ? 9 : 14, small ? 7 : 12);
        List<CalendarStore.Entry> all = new ArrayList<>();
        if (preview) {
            for (String title : new String[]{"Send the proposal", "Call Leo", "Collect the samples"}) {
                all.add(new CalendarStore.Entry("", title, today, null, null, "", false, all.isEmpty()));
            }
        } else {
            for (CalendarStore.Entry entry : new CalendarStore(c).on(today)) if (!entry.event) all.add(entry);
        }
        int done = 0;
        for (CalendarStore.Entry task : all) if (task.done) done++;
        view.setTextViewText(R.id.mist_task_title, "Today");
        size(view, R.id.mist_task_title, small ? 18 : 22);
        view.setTextViewText(R.id.mist_task_count, all.isEmpty() ? "To-do" : done + " of " + all.size() + " done");
        if (!preview) view.setOnClickPendingIntent(R.id.mist_task_header, MistWidgets.open(c, id, "todo", today.toString()));
        int limit = height < 115 ? 1 : height < 143 || c.getResources().getConfiguration().fontScale > 1.35f ? 2 : 3;
        if (all.size() > limit) {
            // Preserve an immediate Undo target, even when several open items are waiting.
            SharedPreferences prefs = MistWidgets.prefs(c, id);
            String recent = today.toString().equals(prefs.getString(RECENT_DAY, "")) ? prefs.getString(RECENT, "") : "";
            all.sort(Comparator.comparing((CalendarStore.Entry e) -> !e.id.equals(recent))
                .thenComparing(e -> e.done).thenComparing(e -> !e.important));
        }
        for (int i = 0; i < ROWS.length; i++) {
            int row = ROWS[i];
            boolean add = i == all.size();
            boolean visible = i <= all.size() && i < limit;
            view.setViewVisibility(row, visible ? View.VISIBLE : View.GONE);
            if (!visible) continue;
            CalendarStore.Entry item = add ? null : all.get(i);
            boolean checked = !add && item.done;
            String name = add ? "Add a task" : item.title;
            SpannableString title = new SpannableString(name);
            if (checked) title.setSpan(new StrikethroughSpan(), 0, title.length(), SPAN);
            view.setTextViewText(NAMES[i], title);
            view.setTextColor(NAMES[i], checked ? 0xffe0d9ee : 0xfffffaff);
            size(view, NAMES[i], small ? 14 : 15);
            background(view, row, checked ? R.drawable.mist_plan_checked : R.drawable.mist_plan_row);
            view.setImageViewBitmap(TICKS[i], tick(checked, add));
            view.setContentDescription(row, add ? name : (checked ? "Reopen " : "Complete ") + name);
            if (!preview) view.setOnClickPendingIntent(row, add ? MistWidgets.open(c, id, "addTask", today.toString())
                : MistWidgets.action(c, id, "task", state(today, checked, item.id)));
        }
        return view;
    }

    private static Bitmap tick(boolean checked, boolean add) {
        Bitmap icon = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(icon);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(checked ? 0xffdac9fc : 0xffe3daef);
        p.setStrokeWidth(4.5f);
        p.setStyle(checked ? Paint.Style.FILL : Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        if (add) {
            canvas.drawLine(12, 32, 52, 32, p);
            canvas.drawLine(32, 12, 32, 52, p);
        } else {
            canvas.drawCircle(32, 32, 28, p);
            if (checked) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(0xff30234c);
                Path check = new Path();
                check.moveTo(18, 32);
                check.lineTo(28, 42);
                check.lineTo(46, 22);
                canvas.drawPath(check, p);
            }
        }
        return icon;
    }

    private static RemoteViews habit(Context c, int id, LocalDate today, boolean dark, int width, int height,
                                     boolean preview) {
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.mist_habit);
        boolean small = compact(c, height) || width < 140;
        background(view, R.id.mist_habit_root, dark ? R.drawable.mist_plan_leaf_night : R.drawable.mist_plan_leaf);
        pad(c, view, R.id.mist_habit_root, small ? 7 : 11, small ? 6 : 11);
        String name = "Walk outside", habitId = "";
        boolean multiple = false, done = false;
        boolean[] days = {true, true, false, true, false, false, false};
        if (!preview) {
            Store store = new Store(c);
            List<JSONObject> active = store.active(today);
            multiple = active.size() > 1;
            if (!active.isEmpty()) {
                JSONObject chosen = active.get(index(active, MistWidgets.prefs(c, id).getString(HABIT, "")));
                name = chosen.optString("name", "Habit");
                habitId = chosen.optString("id");
                done = store.done(habitId, today.toString());
            } else name = "Daily habit";
            LocalDate first = monday(today);
            for (int i = 0; i < 7; i++) {
                LocalDate day = first.plusDays(i);
                days[i] = !habitId.isEmpty() && !day.isAfter(today) && store.done(habitId, day.toString());
            }
        }
        boolean empty = !preview && habitId.isEmpty();
        int count = 0;
        for (boolean logged : days) if (logged) count++;
        view.setTextViewText(R.id.mist_habit_name, name + (multiple ? "  ›" : ""));
        view.setTextColor(R.id.mist_habit_name, dark ? 0xffecfaf3 : 0xff193a34);
        size(view, R.id.mist_habit_name, small ? 13 : 15);
        view.setContentDescription(R.id.mist_habit_switch, name + (multiple ? ", show next habit" : ", open habits"));
        view.setImageViewBitmap(R.id.mist_habit_dots, dots(days, dark));
        view.setViewVisibility(R.id.mist_habit_dots, height < 127 || c.getResources().getConfiguration().fontScale > 1.3f
            ? View.GONE : View.VISIBLE);
        view.setImageViewBitmap(R.id.mist_habit_progress, ring(count, dark));
        view.setContentDescription(R.id.mist_habit_progress, count + " of 7 days this week. Open habits");
        view.setTextViewText(R.id.mist_habit_log, empty ? "＋ Add habit" : done ? "✓ Logged · Undo" : "＋ Log today");
        view.setTextColor(R.id.mist_habit_log, dark ? 0xff163e34 : 0xffffffff);
        background(view, R.id.mist_habit_log, dark ? R.drawable.mist_plan_log_night : R.drawable.mist_plan_log);
        size(view, R.id.mist_habit_log, small ? 12 : 14);
        if (!preview) {
            view.setOnClickPendingIntent(R.id.mist_habit_switch, multiple
                ? MistWidgets.action(c, id, "habitNext", today + "|" + habitId)
                : MistWidgets.open(c, id, "habits", ""));
            view.setOnClickPendingIntent(R.id.mist_habit_progress, MistWidgets.open(c, id, "habits", ""));
            view.setOnClickPendingIntent(R.id.mist_habit_log, empty ? MistWidgets.open(c, id, "addHabit", "")
                : MistWidgets.action(c, id, "checkin", state(today, done, habitId)));
        }
        return view;
    }

    private static Bitmap dots(boolean[] days, boolean dark) {
        Bitmap dots = Bitmap.createBitmap(196, 20, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(dots);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 7; i++) {
            p.setColor(days[i] ? (dark ? 0xff93dac0 : 0xff538d78) : (dark ? 0xff49645e : 0xffcfdbd7));
            canvas.drawCircle(11 + i * 29, 10, 9, p);
        }
        return dots;
    }

    private static Bitmap ring(int count, boolean dark) {
        Bitmap icon = Bitmap.createBitmap(288, 288, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(icon);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(dark ? 0xff39574f : 0xffd7e6e0);
        p.setStrokeWidth(21);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawCircle(144, 144, 127, p);
        p.setColor(dark ? 0xff9ee2c9 : 0xff50917e);
        if (count > 0) canvas.drawArc(17, 17, 271, 271, -90, 360f * count / 7, false, p);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setTextSize(77);
        p.setColor(dark ? 0xfff4fffa : 0xff1e3334);
        canvas.drawText(count + " / 7", 144, 144 - (p.ascent() + p.descent()) / 2, p);
        return icon;
    }
}
