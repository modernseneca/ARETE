package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Three small, independent views of the user's existing planner. */
final class MistPlanner {
    private static final int[] DAYS = {R.id.mist_day_0, R.id.mist_day_1, R.id.mist_day_2, R.id.mist_day_3,
        R.id.mist_day_4, R.id.mist_day_5, R.id.mist_day_6};
    private static final String SELECTED = "selected", OBSERVED = "observed";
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
            if (inStrip(prefs, today, selected)) {
                prefs.edit().putString(SELECTED, selected.toString()).putString(OBSERVED, today.toString()).apply();
            }
            return;
        }
        String[] fields = value.split("\\|", 3);
        if (!today.toString().equals(fields[0])) return;
        if ("habitPage".equals(action) || "taskPage".equals(action)) {
            if (fields.length != 2) return;
            try {
                int page = Integer.parseInt(fields[1]);
                if (page >= 0) prefs.edit().putInt(action, page).putString(action + "Date", fields[0]).apply();
            } catch (NumberFormatException ignored) { /* Outdated shortcut. */ }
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
            for (JSONObject habit : tracker.active(today)) {
                if (!target.equals(habit.optString("id"))) continue;
                if (tracker.done(target, fields[0]) == expected) tracker.toggle(target, fields[0]);
                return;
            }
        }
    }

    // Each placed copy has its own page. Resizing clamps to the new end and midnight resets to page one.
    private static int page(Context c, int id, RemoteViews view, int button, String action,
                            LocalDate today, int pages, boolean dark, boolean preview) {
        view.setViewVisibility(button, pages > 1 ? View.VISIBLE : View.GONE);
        if (pages <= 1) return 0;
        SharedPreferences prefs = MistWidgets.prefs(c,id);
        int page = !preview && today.toString().equals(prefs.getString(action + "Date", ""))
            ? Math.max(0, Math.min(pages - 1, prefs.getInt(action,0))) : 0;
        view.setTextViewText(button, (page + 1) + "/" + pages + "  ›");
        size(view,button,textSize(c,13,15));
        view.setTextColor(button,MistWidgets.accent(dark));
        int next = (page + 1) % pages;
        view.setContentDescription(button,"Page " + (page + 1) + " of " + pages + ". Show page " + (next + 1));
        if (!preview) view.setOnClickPendingIntent(button,MistWidgets.action(c,id,action,today+"|"+next));
        return page;
    }

    private static LocalDate date(String text) {
        try { return LocalDate.parse(text); }
        catch (DateTimeParseException invalid) { return null; }
    }

    private static int stripRadius(SharedPreferences prefs) {
        return prefs.getInt("days",5) == 7 ? 3 : 2;
    }

    private static boolean inStrip(SharedPreferences prefs, LocalDate today, LocalDate day) {
        return day != null && Math.abs(day.toEpochDay()-today.toEpochDay()) <= stripRadius(prefs);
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

    private static void brief(Context c, RemoteViews view, int id, ZonedDateTime now, boolean dark,
                              int width, boolean preview) {
        DailyReviewData.Period period = DailyReviewData.Period.at(now);
        view.setViewVisibility(R.id.mist_action_brief,View.VISIBLE);
        view.setImageViewBitmap(R.id.mist_action_brief, briefIcon(period, dark));
        view.setContentDescription(R.id.mist_action_brief, "Read " + period.title.replace("review","brief"));
        if (!preview) view.setOnClickPendingIntent(R.id.mist_action_brief, MistWidgets.open(c,id,"dailyBrief",""));
        // Keep the wording legible when the launcher only allows a narrow slot.
        int icons = width >= 272 ? View.VISIBLE : View.GONE;
        view.setViewVisibility(R.id.mist_action_add_icon, icons);
        view.setViewVisibility(R.id.mist_action_call_icon, icons);
    }

    private static Bitmap briefIcon(DailyReviewData.Period period, boolean dark) {
        Bitmap icon = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(icon);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int fill = switch (period) {
            case MORNING -> dark ? 0xff674b49 : 0xffffdfc7;
            case AFTERNOON -> dark ? 0xff304e66 : 0xffd0eafb;
            case EVENING -> dark ? 0xff50486b : 0xffded9fe;
        };
        int ink = switch (period) {
            case MORNING -> dark ? 0xffffd6b7 : 0xff8b472a;
            case AFTERNOON -> dark ? 0xffc9eaff : 0xff25506e;
            case EVENING -> dark ? 0xffe4dcff : 0xff514184;
        };
        paint.setColor(fill);
        canvas.drawCircle(60, 60, 60, paint);
        paint.setColor(ink);
        if (period == DailyReviewData.Period.EVENING) {
            canvas.drawCircle(58,62,29,paint);
            paint.setColor(fill);
            canvas.drawCircle(70,51,26,paint);
            paint.setColor(ink);
            canvas.drawCircle(79,43,5,paint);
        } else {
            boolean dawn = period == DailyReviewData.Period.MORNING;
            int y = dawn ? 71 : 60;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(6);
            if (dawn) {
                canvas.drawArc(39,y-21,81,y+21,180,180,true,paint);
                canvas.drawLine(28,y,92,y,paint);
                canvas.drawLine(43,y+13,77,y+13,paint);
            } else canvas.drawCircle(60,y,16,paint);
            for(int angle=dawn ? 210 : 0; angle<360; angle+=dawn ? 30 : 45) {
                float x1=(float)Math.cos(Math.toRadians(angle)), y1=(float)Math.sin(Math.toRadians(angle));
                int r=dawn ? 30 : 25;
                canvas.drawLine(60+x1*r,y+y1*r,60+x1*(r+6),y+y1*(r+6),paint);
            }
        }
        return icon;
    }

    private static LocalDate selectedDay(SharedPreferences prefs, LocalDate today) {
        if (!today.toString().equals(prefs.getString(OBSERVED, ""))) return today;
        LocalDate last = date(prefs.getString(SELECTED, ""));
        return inStrip(prefs,today,last) ? last : today;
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
        boolean header = height >= 148, letters = height >= 132 && (height < 148 || height >= 156);
        int rows = capacity(height);
        view.setImageViewResource(R.id.mist_surface, MistWidgets.panel(dark));
        int y = height < 165 ? 4 : height < 230 ? 6 : 10;
        pad(c, view, R.id.mist_week_root, width < 260 ? 6 : 14, y);
        LocalDate today = preview ? LocalDate.of(2027, 1, 1) : now.toLocalDate();
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        int radius = WidgetLook.number(c,id,"days",5) == 7 ? 3 : 2;
        LocalDate first = today.minusDays(radius), selected = preview ? today : selectedDay(prefs,today);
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
        size(view,R.id.mist_week_month,textSize(c,narrow ? 17 : 19,narrow ? 18 : 21));
        String stamp = selected.format(DateTimeFormatter.ofPattern(narrow ? "d MMM" : "EEE, d MMM",locale));
        view.setTextViewText(R.id.mist_week_reset, undo != null ? "Undo" : today.equals(selected) ? stamp : "Today");
        size(view,R.id.mist_week_reset,textSize(c,narrow ? 13 : 15,16));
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
            view.setViewVisibility(DAYS[i],i <= radius*2 ? View.VISIBLE : View.GONE);
            if (i > radius*2) continue;
            LocalDate day = first.plusDays(i);
            boolean chosen = selected.equals(day);
            view.setViewVisibility(LETTERS[i],letters ? View.VISIBLE : View.GONE);
            view.setTextViewText(LETTERS[i],day.getDayOfWeek().getDisplayName(radius == 2 && width >= 270 ? TextStyle.SHORT : TextStyle.NARROW,locale));
            view.setTextColor(LETTERS[i],chosen ? MistWidgets.accent(dark) : muted);
            size(view,LETTERS[i],textSize(c,12,13));
            view.setTextViewText(NUMBERS[i],String.valueOf(day.getDayOfMonth()));
            view.setTextColor(NUMBERS[i],chosen ? (dark ? 0xff302648 : 0xffffffff) : ink);
            size(view,NUMBERS[i],textSize(c,radius == 2 ? 20 : 18,20));
            background(view,NUMBERS[i], chosen ? (dark ? R.drawable.mist_plan_pill_night : R.drawable.mist_plan_pill)
                : android.R.color.transparent);
            view.setContentDescription(DAYS[i],day.format(DateTimeFormatter.ofPattern("EEEE d MMMM",locale))
                + (chosen ? ", selected" : ""));
            if (!preview) view.setOnClickPendingIntent(DAYS[i], MistWidgets.action(c,id,"selectDay",day.toString()));
        }
        view.removeAllViews(R.id.mist_week_rows);
        int count = Math.max(1,Math.min(rows,entries.size()));
        int room = (height - 2*y - 44 - (header ? 26 : 0) - (letters ? 46 : 30))/count;
        for (int i=0;i<count;i++) {
            Appointment item = entries.isEmpty() ? null : entries.get(i);
            RemoteViews row = new RemoteViews(c.getPackageName(),R.layout.mist_week_row);
            boolean task = item != null && item.task;
            String name = item == null ? "Nothing planned" : item.title;
            String detail = item == null ? "+ Event" : item.shortTime;
            row.setTextViewText(R.id.mist_week_title,name);
            row.setTextColor(R.id.mist_week_title,ink);
            size(row,R.id.mist_week_title,textSize(c,narrow ? 16 : 18,room >= 46 ? 21 : 19));
            row.setInt(R.id.mist_week_title,"setMaxLines",room >= 84 ? 3 : room >= 54 ? 2 : 1);
            row.setTextViewText(R.id.mist_week_detail,detail);
            row.setTextColor(R.id.mist_week_detail, item == null ? MistWidgets.accent(dark) : muted);
            size(row,R.id.mist_week_detail,textSize(c,narrow ? 12 : 14,15));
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
        brief(c,view,id,now,dark,width,preview);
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
        int horizontal = width < 260 ? 10 : 15;
        int vertical = height < 135 ? 4 : height < 165 ? 6 : 9;
        view.setImageViewResource(R.id.mist_surface, dark ? R.drawable.mist_plan_plum_night : R.drawable.mist_plan_plum);
        pad(c, view, R.id.mist_tasks_root, horizontal, vertical);
        DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a");
        List<CalendarStore.Entry> all = new ArrayList<>();
        if (preview) {
            all.add(new CalendarStore.Entry("sample-a", "Call Leo", today, LocalTime.of(17, 45), null, "", false, false));
            all.add(new CalendarStore.Entry("sample-b", "Review the lease", today, LocalTime.of(18, 30), null, "", false, false));
            all.add(new CalendarStore.Entry("sample-c", "Pick up groceries", today, LocalTime.of(19, 15), null, "", false, false));
            all.add(new CalendarStore.Entry("sample-d", "Send the invoice", today, null, null, "", false, true));
        } else {
            all = new CalendarStore(c).widgetTasks(today);
        }
        // Keep the order in which tasks were created. A new task always goes below the existing ones.
        List<CalendarStore.Entry> open = new ArrayList<>();
        for (CalendarStore.Entry task : all) if (!task.done) open.add(task);
        int done = all.size() - open.size();
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        String recent = today.toString().equals(prefs.getString(RECENT_DAY, "")) ? prefs.getString(RECENT, "") : "";
        CalendarStore.Entry undo = null;
        for (CalendarStore.Entry task : all) if (task.done && recent.equals(task.id)) undo = task;

        int ink = MistWidgets.ink(dark), muted = MistWidgets.muted(dark), accent = MistWidgets.accent(dark);
        boolean progressVisible = height >= 133 && !all.isEmpty();
        int available = height - 2 * vertical - 76 - (progressVisible ? 8 : 0);
        int limit = Math.max(1, Math.min(10, available / 36));
        int pages = (open.size() + limit - 1) / limit;
        int offset = limit * page(c,id,view,R.id.mist_task_page,"taskPage",today,pages,dark,preview);
        int rows = Math.max(1, Math.min(limit, open.size()-offset));
        boolean narrow = (width - (pages > 1 ? 52 : 0)) / scale < 266;
        String title = (width - (pages > 1 ? 52 : 0)) / scale < 225 ? "One thing" : "One thing at a time";
        view.setTextViewText(R.id.mist_task_title, title);
        view.setTextColor(R.id.mist_task_title, ink);
        size(view, R.id.mist_task_title, taskSp(narrow ? 16 : 18, scale, 20));
        String counter = done + " of " + all.size() + " done";
        view.setTextViewText(R.id.mist_task_count, all.isEmpty() ? "Today" : narrow ? done + " / " + all.size() : counter);
        view.setTextColor(R.id.mist_task_count, accent);
        size(view, R.id.mist_task_count, taskSp(12, scale, 15));
        view.setContentDescription(R.id.mist_task_header, "Open today's tasks, " + counter);
        if (!preview) view.setOnClickPendingIntent(R.id.mist_task_header, MistWidgets.open(c, id, "todo", ""));
        view.setImageViewBitmap(R.id.mist_task_progress, progress(width - 2 * horizontal, done, all.size(), dark));
        view.setViewVisibility(R.id.mist_task_progress, progressVisible ? View.VISIBLE : View.GONE);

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
        boolean details = WidgetLook.flag(c,id,"details",true);
        int rowHeight = Math.min(46, available / rows);
        int spare = available - rows * rowHeight;
        int titleSize = textSize(c,width < 260 ? 16 : 18,20);
        view.removeAllViews(R.id.mist_tasks_rows);
        for (int i = 0; i < rows; i++) {
            CalendarStore.Entry item = !open.isEmpty() ? open.get(offset + i) : undo != null ? undo
                : all.isEmpty() ? null : all.get(all.size() - 1);
            boolean add = item == null;
            boolean checked = !add && item.done;
            String name = add ? "Add a task" : item.title;
            RemoteViews row = new RemoteViews(c.getPackageName(),R.layout.mist_task_row);
            SpannableString label = new SpannableString(name);
            if (checked) label.setSpan(new StrikethroughSpan(), 0, label.length(), SPAN);
            row.setTextViewText(R.id.mist_task_name_0, label);
            row.setTextColor(R.id.mist_task_name_0, checked ? muted : ink);
            size(row,R.id.mist_task_name_0,titleSize);
            row.setContentDescription(R.id.mist_task_body,add ? name : "Open task " + name);
            row.setImageViewBitmap(R.id.mist_task_tick_0, tick(checked, add, accent, dark));
            row.setContentDescription(R.id.mist_task_0, add ? name : (checked ? "Reopen " : "Complete ") + name);
            // Padding belongs to the title tap target so space above the label never ticks a task.
            String time = checked ? "Undo" : !add && details && item.start != null ? clock.format(item.start) : "";
            int titleWidth = width - 2 * horizontal - 34 - (time.isEmpty() ? 0 : 75);
            boolean wrap = spare + rowHeight >= 58 && needsWrap(c,name,titleSize,titleWidth);
            row.setInt(R.id.mist_task_name_0,"setMaxLines",wrap ? 2 : 1);
            if (wrap) spare -= 58 - rowHeight;
            pad(c,row,R.id.mist_task_body,0,wrap ? 3 : Math.max(0,(rowHeight-25)/2));
            row.setViewVisibility(R.id.mist_task_detail,time.isEmpty() ? View.GONE : View.VISIBLE);
            row.setTextViewText(R.id.mist_task_detail,time);
            row.setTextColor(R.id.mist_task_detail,checked ? accent : muted);
            size(row,R.id.mist_task_detail,textSize(c,13,15));
            if (!preview) {
                android.app.PendingIntent toggle = add ? MistWidgets.open(c,id,"addTask","")
                    : MistWidgets.action(c,id,"task",state(today, checked, item.id));
                row.setOnClickPendingIntent(R.id.mist_task_0,toggle);
                row.setOnClickPendingIntent(R.id.mist_task_body,add ? toggle : MistWidgets.open(c,id,"reminder",item.id));
                if (checked) row.setOnClickPendingIntent(R.id.mist_task_detail,toggle);
            }
            view.addView(R.id.mist_tasks_rows,row);
        }
        actions(c, view, id, null, dark, preview);
        return view;
    }

    // Only spend extra height on titles likely to truncate. Compact rows still open the full item.
    static boolean needsWrap(Context c, String title, int sp, int widthDp) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        android.util.DisplayMetrics metrics = c.getResources().getDisplayMetrics();
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,sp,metrics));
        return title.indexOf('\n') >= 0 || paint.measureText(title) > widthDp * metrics.density;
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
        view.setImageViewResource(R.id.mist_surface, dark ? R.drawable.mist_plan_leaf_night : R.drawable.mist_plan_leaf);
        int x = width < 175 ? 8 : 14, y = height < 150 ? 6 : 10;
        pad(c,view,R.id.mist_habit_root,x,y);
        int ink = dark ? 0xffeffbf9 : 0xff153832, accent = dark ? 0xff9ee2c9 : 0xff286c5b;
        Store store = new Store(c);
        List<JSONObject> habits = new ArrayList<>();
        if (preview) {
            String[] examples = {"Morning jog","Drink water","Read a chapter","Stretch"};
            for (String name : examples) habits.add(Store.obj("name",name));
        } else habits.addAll(store.active(today));
        boolean empty = habits.isEmpty();
        int total = habits.size(), done = 0;
        boolean[] complete = new boolean[total];
        for (int i=0; i<total; i++) {
            complete[i] = preview ? i==0 || i==2 : store.done(habits.get(i).optString("id"),today.toString());
            if (complete[i]) done++;
        }

        int available = height - 2*y - 30;
        int limit = Math.max(1,Math.min(9,available/34));
        int columns = total>limit && width>=298 ? 2 : 1;
        int capacity = limit * columns;
        int pages = (total + capacity - 1) / capacity;
        int offset = capacity * page(c,id,view,R.id.mist_habit_page,"habitPage",today,pages,dark,preview);
        int count = Math.max(1,Math.min(capacity,total-offset));
        int rows = (count + columns - 1) / columns;
        int rowHeight = Math.min(46, available / rows);
        int labelWidth = width - 2*x - (pages > 1 ? 50 : 0);
        boolean tiny = labelWidth < 178;
        boolean history = WidgetLook.flag(c,id,"history",true) && (width-2*x)/columns >= 240;
        String counter = done + " of " + total + " done";
        view.setTextViewText(R.id.mist_habit_title, labelWidth < 74 ? done + "/" + total : "Habits");
        view.setTextColor(R.id.mist_habit_title,ink);
        size(view,R.id.mist_habit_title,textSize(c,tiny ? 15 : 19,tiny ? 16 : 21));
        view.setTextViewText(R.id.mist_habit_count,tiny ? done + "/" + total : counter);
        view.setViewVisibility(R.id.mist_habit_count,empty || labelWidth<90 ? View.GONE : View.VISIBLE);
        view.setTextColor(R.id.mist_habit_count,accent);
        size(view,R.id.mist_habit_count,textSize(c,tiny ? 12 : 14,15));
        view.setContentDescription(R.id.mist_habit_progress, "Open habits. " + counter);
        if (!preview) view.setOnClickPendingIntent(R.id.mist_habit_progress,MistWidgets.open(c,id,"habits",""));
        view.removeAllViews(R.id.mist_habit_rows);
        for(int r=0; r<rows; r++) {
            RemoteViews group = new RemoteViews(c.getPackageName(),R.layout.mist_habit_group);
            for(int col=0; col<columns; col++) {
                int position = r*columns+col;
                if(position>=count) break;
                int i = offset + position;
                RemoteViews cell = new RemoteViews(c.getPackageName(),R.layout.mist_habit_cell);
                JSONObject habit = empty ? null : habits.get(i);
                String name = empty ? "Add habit" : habit.optString("name","Habit");
                String key = empty ? "" : habit.optString("id");
                boolean checked = !empty && complete[i];
                pad(c,cell,R.id.mist_habit_log,columns>1 ? 3 : 0, Math.max(0,(rowHeight-22)/2));
                cell.setTextViewText(R.id.mist_habit_name,name);
                cell.setTextColor(R.id.mist_habit_name, checked ? accent : ink);
                size(cell,R.id.mist_habit_name,textSize(c,width<160 ? 14 : columns>1 ? 15 : 17,18));
                cell.setImageViewBitmap(R.id.mist_habit_check,tick(checked,empty,accent,dark));
                cell.setViewVisibility(R.id.mist_habit_dots,history && !empty ? View.VISIBLE : View.GONE);
                String description = empty ? "Add habit" : (checked ? "Undo " : "Log ") + name;
                if (history && !empty) {
                    boolean[] days = new boolean[7];
                    int recorded = 0;
                    for (int j=0; j<7; j++) {
                        days[j] = j==6 ? checked : preview ? (j+2*i)%5<3 :
                            store.done(key,today.minusDays(6-j).toString());
                        if(days[j]) recorded++;
                    }
                    cell.setImageViewBitmap(R.id.mist_habit_dots,dots(days,dark));
                    description += ". " + recorded + " of the last seven days";
                }
                cell.setContentDescription(R.id.mist_habit_log,description);
                if (!preview) cell.setOnClickPendingIntent(R.id.mist_habit_log,empty ?
                    MistWidgets.open(c,id,"addHabit","") : MistWidgets.action(c,id,"checkin",state(today,checked,key)));
                group.addView(R.id.mist_habit_pair,cell);
            }
            view.addView(R.id.mist_habit_rows,group);
        }
        return view;
    }

    private static Bitmap dots(boolean[] days, boolean dark) {
        Bitmap dots = Bitmap.createBitmap(303,42,Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(dots);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int accent = dark ? 0xff9ee2c9 : 0xff286c5b;
        for (int i=0; i<7; i++) {
            int x = 16 + i*45;
            if (i==6) {
                p.setColor(accent);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3);
                canvas.drawCircle(x,21,16,p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(days[i] ? accent : dark ? 0xff516965 : 0xffccdcd9);
            canvas.drawCircle(x,21,10,p);
        }
        return dots;
    }
}
