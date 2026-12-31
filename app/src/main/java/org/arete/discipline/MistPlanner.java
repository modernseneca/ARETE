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
        if ("weekTask".equals(action)) {
            weekToggle(c,prefs,today,value);
            return;
        }
        if ("selectDay".equals(action)) {
            LocalDate selected = "today".equals(value) ? today : date(value);
            if (selected != null && monday(selected).equals(monday(today))) {
                prefs.edit().putString(SELECTED, selected.toString()).putString(OBSERVED, today.toString()).apply();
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


    private static final int[] LETTERS = {R.id.mist_weekday_0, R.id.mist_weekday_1, R.id.mist_weekday_2,
        R.id.mist_weekday_3, R.id.mist_weekday_4, R.id.mist_weekday_5, R.id.mist_weekday_6};
    private static final int[] NUMBERS = {R.id.mist_date_0, R.id.mist_date_1, R.id.mist_date_2,
        R.id.mist_date_3, R.id.mist_date_4, R.id.mist_date_5, R.id.mist_date_6};

    private static void actions(Context c, RemoteViews view, int id, LocalDate day, boolean dark, boolean preview) {
        background(view, R.id.mist_action_call, dark ? R.drawable.mist_plan_pill_night : R.drawable.mist_plan_pill);
        background(view, R.id.mist_action_add, dark ? R.drawable.mist_add_bg_night : R.drawable.mist_add_bg);
        view.setTextColor(R.id.mist_action_call_text, dark ? 0xff242039 : 0xffffffff);
        view.setTextColor(R.id.mist_action_add_text, MistWidgets.ink(dark));
        view.setImageViewResource(R.id.mist_action_call_icon, dark ? R.drawable.mist_wave_night : R.drawable.mist_wave);
        view.setImageViewResource(R.id.mist_action_add_icon, dark ? R.drawable.mist_plus_night : R.drawable.mist_plus);
        view.setContentDescription(R.id.mist_action_call, "Call Aura");
        view.setContentDescription(R.id.mist_action_add, day == null ? "Add task for today" : "Add task for " + day.format(DateTimeFormatter.ofPattern("EEEE d MMMM")));
        if (!preview) {
            view.setOnClickPendingIntent(R.id.mist_action_call, MistWidgets.open(c,id,"callAura",""));
            view.setOnClickPendingIntent(R.id.mist_action_add, MistWidgets.open(c,id,"addTask",day == null ? "" : day.toString()));
        }
    }

    private static LocalDate selectedDay(SharedPreferences prefs, LocalDate today) {
        if (!today.toString().equals(prefs.getString(OBSERVED, ""))) return today;
        LocalDate last = date(prefs.getString(SELECTED, ""));
        return last != null && monday(last).equals(monday(today)) ? last : today;
    }

    private static void weekToggle(Context c, SharedPreferences prefs, LocalDate today, String value) {
        // Bind state to the render date AND the selected date. Ignore a late tap after changing days.
        String[] args = value.split("\\|", 4);
        if (args.length != 4 || !args[0].equals(today.toString()) || args[3].isEmpty()
                || !("0".equals(args[2]) || "1".equals(args[2]))) return;
        LocalDate selected = selectedDay(prefs,today);
        if (!selected.toString().equals(args[1])) return;
        boolean undo = "1".equals(args[2]);
        if (new CalendarStore(c).toggleWidgetTask(args[3], today, selected, undo)) {
            prefs.edit().putString(RECENT_DAY, today.toString()).putString(RECENT, undo ? "" : args[3]).apply();
        }
    }

    private static int textSize(Context c,int natural,int maxDp) {
        return Math.min(natural, Math.max(8, (int)(maxDp/c.getResources().getConfiguration().fontScale)));
    }

    static int capacity(int height) {
        return height >= 310 ? 5 : height >= 222 ? 3 : 1;
    }

    private static RemoteViews week(Context c, int id, ZonedDateTime now, boolean dark,
                                    int width, int height, boolean preview) {
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.mist_week);
        boolean header = height >= 148, letters = height >= 132;
        int rows = capacity(height);
        background(view, R.id.mist_week_root, MistWidgets.panel(dark));
        int y = height < 165 ? 4 : height < 230 ? 8 : 12;
        pad(c, view, R.id.mist_week_root, width < 260 ? 8 : 15, y);
        LocalDate today = preview ? LocalDate.of(2026, 12, 31) : now.toLocalDate();
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        LocalDate first = monday(today), selected = preview ? today : selectedDay(prefs,today);
        Locale locale = Locale.getDefault();
        String dayKey = selected.toString();
        String recent = !preview && today.toString().equals(prefs.getString(RECENT_DAY, "")) ? prefs.getString(RECENT, "") : "";
        List<Appointment> entries = preview ? samples() : schedule(c,now,selected,true,recent);
        Appointment undo = !entries.isEmpty() && entries.get(0).undo ? entries.get(0) : null;
        if (undo != null) entries.remove(0);
        int ink = MistWidgets.ink(dark), muted = MistWidgets.muted(dark);
        int remaining = Math.max(0,entries.size()-rows);
        boolean narrow = width < 285 || c.getResources().getConfiguration().fontScale > 1.2f;
        String label = "Day ahead";
        if (remaining > 0) label += narrow ? "  +" + remaining : "   +" + remaining + " more";
        SpannableString title = new SpannableString(label);
        if (remaining > 0) {
            title.setSpan(new ForegroundColorSpan(MistWidgets.accent(dark)),9,label.length(),SPAN);
            title.setSpan(new RelativeSizeSpan(.72f),9,label.length(),SPAN);
        }
        view.setViewVisibility(R.id.mist_week_header,header ? View.VISIBLE : View.GONE);
        view.setTextViewText(R.id.mist_week_month,title);
        view.setTextColor(R.id.mist_week_month,ink);
        size(view,R.id.mist_week_month,textSize(c,narrow ? 15 : 18,narrow ? 16 : 20));
        String stamp = selected.format(DateTimeFormatter.ofPattern(narrow ? "d MMM" : "EEE, d MMM",locale));
        view.setTextViewText(R.id.mist_week_reset, undo != null ? "Undo" : today.equals(selected) ? stamp : "Today");
        size(view,R.id.mist_week_reset,textSize(c,12,14));
        view.setTextColor(R.id.mist_week_reset,MistWidgets.accent(dark));
        view.setContentDescription(R.id.mist_week_month,"Open agenda for " + stamp);
        view.setContentDescription(R.id.mist_week_reset,undo != null ? "Undo completion of " + undo.title :
            today.equals(selected) ? "Open calendar for " + stamp : "Return to today");
        if (!preview) {
            view.setOnClickPendingIntent(R.id.mist_week_month,MistWidgets.open(c,id,"agenda",dayKey));
            view.setOnClickPendingIntent(R.id.mist_week_reset,undo != null
                ? MistWidgets.action(c,id,"weekTask",today+"|"+dayKey+"|1|"+undo.id)
                : today.equals(selected) ? MistWidgets.open(c,id,"agenda",dayKey)
                : MistWidgets.action(c,id,"selectDay","today"));
        }
        for (int i=0; i<7; i++) {
            LocalDate day = first.plusDays(i);
            boolean chosen = selected.equals(day);
            view.setViewVisibility(LETTERS[i],letters ? View.VISIBLE : View.GONE);
            view.setTextViewText(LETTERS[i],day.getDayOfWeek().getDisplayName(TextStyle.NARROW,locale));
            view.setTextColor(LETTERS[i],chosen ? MistWidgets.accent(dark) : muted);
            size(view,LETTERS[i],textSize(c,11,13));
            view.setTextViewText(NUMBERS[i],String.valueOf(day.getDayOfMonth()));
            view.setTextColor(NUMBERS[i],chosen ? (dark ? 0xff302648 : 0xffffffff) : ink);
            size(view,NUMBERS[i],textSize(c,14,18));
            background(view,NUMBERS[i], chosen ? (dark ? R.drawable.mist_plan_pill_night : R.drawable.mist_plan_pill)
                : android.R.color.transparent);
            view.setContentDescription(DAYS[i],day.format(DateTimeFormatter.ofPattern("EEEE d MMMM",locale))
                + (chosen ? ", selected" : ""));
            if (!preview) view.setOnClickPendingIntent(DAYS[i], MistWidgets.action(c,id,"selectDay",day.toString()));
        }
        view.removeAllViews(R.id.mist_week_rows);
        int count = Math.max(1,Math.min(rows,entries.size()));
        int room = (height - 2*y - 44 - (header ? 26 : 0) - (letters ? 44 : 28))/count;
        for (int i=0;i<count;i++) {
            Appointment item = entries.isEmpty() ? null : entries.get(i);
            RemoteViews row = new RemoteViews(c.getPackageName(),R.layout.mist_week_row);
            boolean task = item != null && item.task;
            String name = item == null ? "Nothing planned" : item.title;
            String detail = item == null ? "+ Event" : item.shortTime;
            row.setTextViewText(R.id.mist_week_title,name);
            row.setTextColor(R.id.mist_week_title,ink);
            size(row,R.id.mist_week_title,textSize(c,narrow ? 13 : 15,room >= 48 ? 19 : 16));
            row.setInt(R.id.mist_week_title,"setMaxLines",room >= 54 ? 2 : 1);
            row.setTextViewText(R.id.mist_week_detail,detail);
            row.setTextColor(R.id.mist_week_detail, item == null ? MistWidgets.accent(dark) : muted);
            size(row,R.id.mist_week_detail,textSize(c,12,14));
            if (!header && undo != null && i == 0) {
                row.setViewVisibility(R.id.mist_week_undo, View.VISIBLE);
                row.setTextColor(R.id.mist_week_undo, MistWidgets.accent(dark));
                size(row,R.id.mist_week_undo,textSize(c,13,15));
                row.setContentDescription(R.id.mist_week_undo,"Undo completion of " + undo.title);
                row.setOnClickPendingIntent(R.id.mist_week_undo,
                    MistWidgets.action(c,id,"weekTask",today+"|"+dayKey+"|1|"+undo.id));
                if (narrow) row.setViewVisibility(R.id.mist_week_detail,View.GONE);
            }
            row.setImageViewResource(R.id.mist_week_mark,
                task ? (dark ? R.drawable.mist_agenda_task_night : R.drawable.mist_agenda_task)
                : (dark ? R.drawable.mist_agenda_event_night : R.drawable.mist_agenda_event));
            row.setContentDescription(R.id.mist_week_appointment,item == null ? "Add an event" : name + ", " + item.detail);
            if (!preview) {
                boolean local = item != null && !item.id.isEmpty();
                android.app.PendingIntent open = MistWidgets.open(c,id,item == null ? "addEvent" : local ? "reminder" : "agenda",
                    local ? item.id : dayKey);
                if (task) {
                    android.app.PendingIntent toggle = MistWidgets.action(c,id,"weekTask",
                        today+"|"+dayKey+"|0|"+item.id);
                    row.setOnClickPendingIntent(R.id.mist_week_mark,toggle);
                    row.setContentDescription(R.id.mist_week_mark,"Complete "+name);
                }
                row.setOnClickPendingIntent(R.id.mist_week_appointment,open);
            }
            view.addView(R.id.mist_week_rows,row);
        }
        actions(c,view,id,today.equals(selected) ? null : selected,dark,preview);
        return view;
    }

    static final class Appointment {
        final String id, title, detail, shortTime;
        final long start, end;
        final boolean allDay, task, undo;

        Appointment(String id,String title,String detail,String shortTime,long start,long end,
                    boolean allDay,boolean task,boolean undo) {
            this.id=id; this.title=title; this.detail=detail; this.shortTime=shortTime;
            this.start=start; this.end=end; this.allDay=allDay; this.task=task; this.undo=undo;
        }
        int rank(long now) {
            if (undo) return -1;
            if (allDay) return 1;
            return task || start >= now || end > now ? 0 : 2;
        }
    }

    private static List<Appointment> samples() {
        List<Appointment> items = new ArrayList<>();
        String[] titles = {"Client meeting","Call Leo","Review the lease","Pick up groceries","Dinner with family"};
        String[] times = {"17:00","17:45","18:30","19:15","20:00"};
        for(int i=0;i<titles.length;i++)
            items.add(new Appointment("",titles[i],times[i],times[i],0,0,false,i>0&&i<4,false));
        return items;
    }

    static Appointment appointment(Context c, ZonedDateTime now, LocalDate date) {
        List<Appointment> events=schedule(c,now,date,false,"");
        return events.isEmpty() ? null : events.get(0);
    }

    private static List<Appointment> schedule(Context c, ZonedDateTime now, LocalDate date, boolean tasks, String recent) {
        DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a");
        List<Appointment> events = new ArrayList<>();
        for (CalendarStore.Entry entry : new CalendarStore(c).on(date)) {
            boolean undo = !entry.event && entry.done && entry.id.equals(recent);
            if (!entry.event && (!tasks || entry.done && !undo)) continue;
            boolean allDay = entry.start == null;
            long start = date.atTime(allDay ? LocalTime.MIN : entry.start).atZone(now.getZone()).toInstant().toEpochMilli();
            long end = entry.end == null ? start : date.atTime(entry.end).atZone(now.getZone()).toInstant().toEpochMilli();
            String shortTime = allDay ? (entry.event ? "All day" : "Anytime") : clock.format(entry.start);
            events.add(new Appointment(entry.id,entry.title,entry.event ? when(clock,entry.start,entry.end) : shortTime,
                shortTime,start,end,allDay,!entry.event,undo));
        }
        Set<Long> linked = LifeConnections.selectedCalendars(c);
        if (!linked.isEmpty()) {
            for (DeviceCalendar.Occurrence item : new DeviceCalendar(c).on(date, now.getZone(), linked)) {
                String timing = when(clock, item.start, item.end);
                String shortTime = item.allDay || item.start == null ? "All day" : clock.format(item.start);
                if (!item.allDay && item.startDate.isBefore(date)) {
                    timing = "Until " + clock.format(item.end);
                    shortTime = timing;
                }
                if (!item.allDay && item.endDate.isAfter(date)) {
                    timing = item.startDate.isBefore(date) ? "All day" : "From " + clock.format(item.start);
                    if (item.startDate.isBefore(date)) shortTime = "All day";
                }
                events.add(new Appointment("",item.title,timing + (item.location.isEmpty() ? "" : "  ·  " + item.location),
                    shortTime,item.beginMillis,item.endMillis,item.allDay,false,false));
            }
        }
        long instant = date.equals(now.toLocalDate()) ? now.toInstant().toEpochMilli() : Long.MIN_VALUE;
        events.sort(Comparator.comparingInt((Appointment a) -> a.rank(instant))
            .thenComparingLong(a -> a.rank(instant)==2 ? -a.start : a.start));
        return events;
    }

    private static String when(DateTimeFormatter clock, LocalTime start, LocalTime end) {
        if (start == null) return "All day";
        return clock.format(start) + (end == null || start.equals(end) ? "" : " – " + clock.format(end));
    }

    private static RemoteViews tasks(Context c, int id, LocalDate today, boolean dark, int width, int height,
                                     boolean preview) {
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.mist_tasks);
        float scale = c.getResources().getConfiguration().fontScale;
        boolean compact = height < 148 || width < 260;
        int horizontal = width < 260 ? 10 : 15;
        int vertical = height < 135 ? 5 : height < 165 ? 9 : 14;
        background(view, R.id.mist_tasks_root, dark ? R.drawable.mist_plan_plum_night : R.drawable.mist_plan_plum);
        pad(c, view, R.id.mist_tasks_root, horizontal, vertical);
        DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a");
        List<CalendarStore.Entry> all = new ArrayList<>();
        if (preview) {
            all.add(new CalendarStore.Entry("sample-a", "Call Leo", today, LocalTime.of(17, 45), null, "", false, false));
            all.add(new CalendarStore.Entry("sample-b", "Review the lease", today, LocalTime.of(18, 30), null, "", false, false));
            all.add(new CalendarStore.Entry("sample-c", "Pick up groceries", today, LocalTime.of(19, 15), null, "", false, false));
            all.add(new CalendarStore.Entry("sample-d", "Send the invoice", today, null, null, "", false, true));
        } else {
            for (CalendarStore.Entry item : new CalendarStore(c).on(today)) if (!item.event) all.add(item);
        }

        // Match Today's first choice and priorities, but only show tasks that can be toggled today.
        String first = preview ? "" : c.getSharedPreferences("arete_planning", Context.MODE_PRIVATE).getString("firstTask", "");
        List<CalendarStore.Entry> open = new LivingPlan(all, null, today.atTime(LocalTime.now())
            .atZone(java.time.ZoneId.systemDefault()), first, clock).open;
        int done = all.size() - open.size();
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        String recent = today.toString().equals(prefs.getString(RECENT_DAY, "")) ? prefs.getString(RECENT, "") : "";
        CalendarStore.Entry undo = null;
        for (CalendarStore.Entry task : all) if (task.done && recent.equals(task.id)) undo = task;

        int ink = MistWidgets.ink(dark), muted = MistWidgets.muted(dark), accent = MistWidgets.accent(dark);
        boolean narrow = width / scale < 266;
        String title = width / scale < 225 ? "One thing" : "One thing at a time";
        view.setTextViewText(R.id.mist_task_title, title);
        view.setTextColor(R.id.mist_task_title, ink);
        size(view, R.id.mist_task_title, taskSp(narrow ? 15 : 17, scale, 19));
        String counter = done + " of " + all.size() + " done";
        view.setTextViewText(R.id.mist_task_count, all.isEmpty() ? "Today" : narrow ? done + " / " + all.size() : counter);
        view.setTextColor(R.id.mist_task_count, accent);
        size(view, R.id.mist_task_count, taskSp(12, scale, 15));
        view.setContentDescription(R.id.mist_task_header, "Open today's tasks, " + counter);
        if (!preview) view.setOnClickPendingIntent(R.id.mist_task_header, MistWidgets.open(c, id, "todo", ""));
        view.setImageViewBitmap(R.id.mist_task_progress, progress(width - 2 * horizontal, done, all.size(), dark));
        view.setViewVisibility(R.id.mist_task_progress, height < 133 || all.isEmpty() ? View.GONE : View.VISIBLE);

        // Completing a task advances focus. Keep Undo independently reachable without hiding the new task.
        boolean showUndo = undo != null && !open.isEmpty();
        view.setViewVisibility(R.id.mist_task_count, showUndo ? View.GONE : View.VISIBLE);
        view.setViewVisibility(R.id.mist_task_undo, showUndo ? View.VISIBLE : View.GONE);
        if (showUndo) {
            view.setTextViewText(R.id.mist_task_undo, "Undo");
            view.setTextColor(R.id.mist_task_undo, accent);
            size(view, R.id.mist_task_undo, taskSp(14, scale, 17));
            background(view, R.id.mist_task_undo, dark ? R.drawable.mist_plan_badge_night : R.drawable.mist_plan_badge);
            view.setContentDescription(R.id.mist_task_undo, "Undo completion of " + undo.title);
            if (!preview) view.setOnClickPendingIntent(R.id.mist_task_undo,
                MistWidgets.action(c, id, "task", state(today, true, undo.id)));
        }
        int limit = height >= 270 ? 3 : height >= 220 ? 2 : 1;
        int rows = Math.max(1, Math.min(limit, open.size()));
        int room = height - 2 * vertical - 83 - (rows - 1) * 44;
        boolean detail = room >= (scale > 1.25f ? 51 : 42);
        boolean multiline = room >= (scale > 1.25f ? 81 : 69);
        for (int i = 0; i < ROWS.length; i++) {
            int target = ROWS[i];
            view.setViewVisibility(target, i < rows ? View.VISIBLE : View.GONE);
            if (i >= rows) continue;
            CalendarStore.Entry item = !open.isEmpty() ? open.get(i) : undo != null ? undo
                : all.isEmpty() ? null : all.get(all.size() - 1);
            boolean add = item == null;
            boolean checked = !add && item.done;
            String name = add ? "Add a task" : item.title;
            SpannableString label = new SpannableString(name);
            if (checked) label.setSpan(new StrikethroughSpan(), 0, label.length(), SPAN);
            view.setTextViewText(NAMES[i], label);
            view.setTextColor(NAMES[i], checked ? muted : ink);
            size(view, NAMES[i], taskSp(i > 0 ? 15 : compact ? 17 : 20, scale, i > 0 ? 19 : 23));
            view.setImageViewBitmap(TICKS[i], tick(checked, add, accent, dark));
            view.setContentDescription(target, add ? name : (checked ? "Reopen " : "Complete ") + name);
            if (i == 0) {
                String at = add || item.start == null ? "Today" : "Today at " + clock.format(item.start);
                String note = add ? "Nothing planned yet" : checked ? "All done · Tap the check to undo"
                    : at + "  ·  " + open.size() + " left";
                view.setInt(NAMES[i], "setMaxLines", multiline ? 2 : 1);
                view.setViewVisibility(R.id.mist_task_detail, detail ? View.VISIBLE : View.GONE);
                view.setTextViewText(R.id.mist_task_detail, note);
                view.setTextColor(R.id.mist_task_detail, muted);
                size(view, R.id.mist_task_detail, taskSp(12, scale, 15));
            }
            if (!preview) {
                int body = i == 0 ? R.id.mist_task_body : NAMES[i];
                view.setOnClickPendingIntent(target, add ? MistWidgets.open(c, id, "addTask", "")
                    : MistWidgets.action(c, id, "task", state(today, checked, item.id)));
                view.setOnClickPendingIntent(body, add ? MistWidgets.open(c, id, "addTask", "")
                    : MistWidgets.open(c, id, "reminder", item.id));
            }
        }
        actions(c, view, id, null, dark, preview);
        return view;
    }

    private static int taskSp(int preferred, float scale, int limit) {
        return Math.max(8, Math.min(preferred, (int) (limit / Math.max(1f, scale))));
    }

    private static Bitmap progress(int width, int done, int total, boolean dark) {
        int pixels = Math.max(100, Math.min(1200, width)) * 3;
        Bitmap bar = Bitmap.createBitmap(pixels, 12, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bar);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int background = dark ? 0xff504b65 : 0xffded9ec, fill = MistWidgets.accent(dark);
        // Once the row is dense, a continuous fraction is clearer than hairline segments.
        if (total > Math.min(16, pixels / 42)) {
            p.setColor(background);
            canvas.drawRoundRect(0, 0, pixels, 12, 6, 6, p);
            p.setColor(fill);
            canvas.drawRoundRect(0, 0, pixels * (done / (float) total), 12, 6, 6, p);
        } else {
            float step = (pixels + 12f) / Math.max(1, total);
            for (int n = 0; n < total; n++) {
                p.setColor(n < done ? fill : background);
                canvas.drawRoundRect(n * step, 0, (n + 1) * step - 12, 12, 6, 6, p);
            }
        }
        return bar;
    }

    private static Bitmap tick(boolean checked, boolean add, int accent, boolean dark) {
        Bitmap icon = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(icon);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(accent);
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
                p.setColor(dark ? 0xff30234c : 0xffffffff);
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
        float scale = c.getResources().getConfiguration().fontScale;
        boolean small = height < 148 || width < 140 || scale > 1.18f;
        background(view, R.id.mist_habit_root, dark ? R.drawable.mist_plan_leaf_night : R.drawable.mist_plan_leaf);
        pad(c, view, R.id.mist_habit_root, Math.max(small ? 7 : 11, (width - 226) / 2), small ? 5 : 11);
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
        size(view, R.id.mist_habit_name, taskSp(small ? 13 : 15, scale, 19));
        view.setContentDescription(R.id.mist_habit_switch, name + (multiple ? ", show next habit" : ", open habits"));
        view.setImageViewBitmap(R.id.mist_habit_dots, dots(days, dark));
        view.setViewVisibility(R.id.mist_habit_dots, height < 127 || scale > 1.3f
            ? View.GONE : View.VISIBLE);
        view.setImageViewBitmap(R.id.mist_habit_progress, ring(count, dark));
        view.setContentDescription(R.id.mist_habit_progress, count + " of 7 days this week. Open habits");
        boolean shortLabel = width / scale < 121;
        String log = empty ? (shortLabel ? "Add habit" : "＋ Add habit") : done
            ? (shortLabel ? "Undo" : "✓ Logged · Undo") : (shortLabel ? "Log today" : "＋ Log today");
        view.setTextViewText(R.id.mist_habit_log, log);
        view.setContentDescription(R.id.mist_habit_log, empty ? "Add habit" : (done ? "Undo " : "Log ") + name);
        view.setTextColor(R.id.mist_habit_log, dark ? 0xff163e34 : 0xffffffff);
        background(view, R.id.mist_habit_log, dark ? R.drawable.mist_plan_log_night : R.drawable.mist_plan_log);
        size(view, R.id.mist_habit_log, taskSp(small ? 12 : 14, scale, width < 136 ? 15 : 17));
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
