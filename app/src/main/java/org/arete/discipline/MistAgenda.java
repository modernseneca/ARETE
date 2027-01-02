package org.arete.discipline;

import android.app.PendingIntent;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Calendar-only list. The launcher keeps the previous Glance provider identity on upgrade. */
final class MistAgenda {
    // Corresponding layout heights in dp. Never strand a date heading at the bottom of a page.
    private static final int HEADER = 42, DATE = 40, ROW = 34;
    private static final String PAGE = "agendaPage", SCOPE = "agendaScope";

    private MistAgenda() {}

    private static final class Event {
        final LocalDate day;
        final LocalTime time;
        final String title, localId;
        final int color;
        Event(LocalDate day, LocalTime time, String title, String localId, int color) {
            this.day = day;
            this.time = time;
            this.title = title;
            this.localId = localId;
            this.color = color;
        }
    }

    private static int range(Context c, int id) {
        int value = WidgetLook.number(c, id, "range", 14);
        return value == 7 || value == 30 ? value : 14;
    }

    private static String scope(Context c, int id, LocalDate today) {
        return today + ":" + range(c, id) + ":" + WidgetLook.choice(c, id, "calendars", "all");
    }

    /** Page buttons set an absolute index. Repeated deliveries can't advance the list twice. */
    static void page(Context c, int id, String value) {
        if (value == null) return;
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        String scope = scope(c, id, LocalDate.now());
        if (!value.startsWith(scope + "|")) return;
        try {
            int index = Integer.parseInt(value.substring(scope.length() + 1));
            if (index >= 0) prefs.edit().putString(SCOPE, scope).putInt(PAGE, index).apply();
        } catch (NumberFormatException ignored) { /* A superseded button has no effect. */ }
    }

    private static List<Event> events(Context c, ZonedDateTime now, int span, String source, boolean dark) {
        LocalDate first = now.toLocalDate(), last = first.plusDays(span - 1);
        List<Event> rows = new ArrayList<>();
        if (!"linked".equals(source)) {
            for (CalendarStore.Entry item : new CalendarStore(c).between(first, last)) {
                if (!item.event) continue;
                int color = item.important ? (dark ? 0xffff909f : 0xffce4761) :
                    (dark ? 0xffb6a4ff : 0xff7b60ca);
                rows.add(new Event(item.date, item.start, item.title, item.id, color));
            }
        }
        Set<Long> ids = LifeConnections.selectedCalendars(c);
        if (!"local".equals(source) && !ids.isEmpty()) {
            DeviceCalendar device = new DeviceCalendar(c);
            Map<Long, Integer> colors = new HashMap<>();
            for (DeviceCalendar.Source calendar : device.calendars()) {
                if (ids.contains(calendar.id)) colors.put(calendar.id, calendar.color);
            }
            for (DeviceCalendar.Occurrence item : device.between(first, last, now.getZone(), ids)) {
                // Use the provider's UTC dates for all-day events and local midnight for timed ones.
                int color = colors.getOrDefault(item.calendarId, 0);
                if (color == 0) color = dark ? 0xff66d5be : 0xff009876;
                color |= 0xff000000;
                if (dark && Color.luminance(color) < .12f || !dark && Color.luminance(color) > .80f)
                    color = dark ? 0xff66d5be : 0xff009876;
                LocalDate begin = item.startDate.isBefore(first) ? first : item.startDate;
                LocalDate end = item.endDate.isAfter(last) ? last : item.endDate;
                for (LocalDate day = begin; !day.isAfter(end); day = day.plusDays(1)) {
                    if (!item.occursOn(day, now.getZone())) continue;
                    rows.add(new Event(day, item.startDate.equals(day) ? item.start : null,
                        item.title, null, color));
                }
            }
        }
        rows.sort(Comparator.comparing((Event item) -> item.day)
            .thenComparing(item -> item.time, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(item -> item.title, String.CASE_INSENSITIVE_ORDER));
        return rows;
    }

    private static List<Event> example(LocalDate today, String source, int span) {
        List<Event> events = new ArrayList<>();
        if (!"local".equals(source))
            events.add(new Event(today, LocalTime.of(9, 30), "Team check-in", null, 0xffed626d));
        if (!"linked".equals(source)) {
            events.add(new Event(today, LocalTime.of(17, 0), "Evening walk", null, 0xff22b693));
            events.add(new Event(today.plusDays(1), LocalTime.of(12, 30), "Lunch with Maya", null, 0xff9676f4));
        }
        if (!"local".equals(source) && span >= 14)
            events.add(new Event(today.plusDays(11), null, "Studio open day", null, 0xffe59843));
        if (span == 30) events.add(new Event(today.plusDays(20), null, "Field trip", null, 0xff41a4de));
        return events;
    }

    private static List<Integer> pageStarts(List<Event> events, int available) {
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        int free = available;
        for (int i = 0; i < events.size(); i++) {
            int needed = ROW;
            if (i > 0 && !events.get(i).day.equals(events.get(i - 1).day)) needed += DATE;
            if (i > 0 && free < needed) {
                starts.add(i);
                free = available;
                needed = ROW;
            }
            free -= needed;
        }
        return starts;
    }

    static RemoteViews render(Context c, int id, ZonedDateTime now, boolean dark,
                              int width, int height, boolean preview) {
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.mist_glance);
        view.setImageViewResource(R.id.mist_surface, MistWidgets.panel(dark));
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        LocalDate today = preview ? LocalDate.of(2027, 1, 1) : now.toLocalDate();
        String source = WidgetLook.choice(c, id, "calendars", "all");
        int span = range(c, id);
        List<Event> entries = preview ? example(today, source, span) : events(c, now, span, source, dark);
        boolean empty = entries.isEmpty();
        boolean connect = empty && "linked".equals(source) && (LifeConnections.selectedCalendars(c).isEmpty()
            || !new DeviceCalendar(c).hasPermission());
        boolean compact = height < 90;
        int edge = width < 265 ? 12 : 18;
        int vertical = compact ? Math.max(0, (height - HEADER) / 2) : height < 150 ? 5 : 8;
        float dp = c.getResources().getDisplayMetrics().density;
        view.setViewPadding(R.id.mist_agenda_root, Math.round(edge * dp), Math.round(vertical * dp),
            Math.round((edge - 5) * dp), Math.round(vertical * dp));

        String scope = scope(c, id, today);
        int available = height - 2 * vertical - HEADER - 2;
        List<Integer> starts = pageStarts(entries, available);
        int index = preview || compact || !scope.equals(prefs.getString(SCOPE, "")) ? 0 : prefs.getInt(PAGE, 0);
        if (index < 0 || index >= starts.size()) index = 0;
        int begin = starts.get(index), end = index + 1 < starts.size() ? starts.get(index + 1) : entries.size();
        LocalDate first = empty ? today : entries.get(begin).day;
        int ink = MistWidgets.ink(dark), muted = MistWidgets.muted(dark);
        String full = heading(first, today, false);
        boolean paged = !compact && starts.size() > 1;
        String firstTitle = heading(first, today, width < (paged ? 296 : 220));
        if (compact && !empty) firstTitle = heading(first, today, true) + "  ·  " + entries.get(0).title;
        view.setTextViewText(R.id.mist_agenda_day, firstTitle);
        view.setTextColor(R.id.mist_agenda_day, ink);
        view.setContentDescription(R.id.mist_agenda_day, "Open calendar for " + full);
        view.setContentDescription(R.id.mist_agenda_add, "Add event today");
        if (!preview) {
            view.setOnClickPendingIntent(R.id.mist_agenda_day, MistWidgets.open(c, id, "agenda", first.toString()));
            view.setOnClickPendingIntent(R.id.mist_agenda_add, MistWidgets.open(c, id, "addEvent", ""));
        }
        navigation(c, id, view, R.id.mist_agenda_prev, index - 1, starts.size(), scope, muted, compact, preview);
        navigation(c, id, view, R.id.mist_agenda_next, index + 1, starts.size(), scope, muted, compact, preview);
        view.removeAllViews(R.id.mist_agenda_rows);
        if (compact) return view;
        if (empty) {
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.mist_agenda_row);
            String message = connect ? "Connect a calendar" : "No events in the next " + span + " days";
            row.setViewVisibility(R.id.mist_agenda_stripe, View.GONE);
            row.setViewVisibility(R.id.mist_agenda_time, View.GONE);
            row.setTextViewText(R.id.mist_agenda_title, message);
            row.setTextColor(R.id.mist_agenda_title, muted);
            size(c, row, R.id.mist_agenda_title, width < 245 ? 13 : 16);
            row.setContentDescription(R.id.mist_agenda_event, connect ? message : message + ". Add event today");
            row.setOnClickPendingIntent(R.id.mist_agenda_event, MistWidgets.open(c, id, connect ? "health" : "addEvent", ""));
            view.addView(R.id.mist_agenda_rows, row);
            return view;
        }

        // Keep every event and date heading on its original page, even at compact launcher sizes.
        int spare = available - (end - begin) * ROW;
        for (int i = begin + 1; i < end; i++)
            if (!entries.get(i - 1).day.equals(entries.get(i).day)) spare -= DATE;
        DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a");
        for (int i = begin; i < end; i++) {
            Event event = entries.get(i);
            if (i > begin && !entries.get(i - 1).day.equals(event.day)) {
                RemoteViews date = new RemoteViews(c.getPackageName(), R.layout.mist_agenda_date);
                date.setInt(R.id.mist_agenda_divider, "setBackgroundColor", dark ? 0x35ffffff : 0x24414256);
                date.setTextColor(R.id.mist_agenda_date, ink);
                date.setTextViewText(R.id.mist_agenda_date, heading(event.day, today, false));
                size(c, date, R.id.mist_agenda_date, width < 255 ? 17 : 19);
                if (!preview) date.setOnClickPendingIntent(R.id.mist_agenda_date,
                    MistWidgets.open(c, id, "agenda", event.day.toString()));
                view.addView(R.id.mist_agenda_rows, date);
            }
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.mist_agenda_row);
            row.setInt(R.id.mist_agenda_stripe, "setColorFilter", event.color);
            row.setTextViewText(R.id.mist_agenda_title, event.title);
            row.setTextColor(R.id.mist_agenda_title, ink);
            int titleSize = width < 255 ? 15 : 17;
            size(c, row, R.id.mist_agenda_title, titleSize);
            String time = event.time == null ? "" : clock.format(event.time);
            int titleWidth = width - 2 * edge - 10 - (time.isEmpty() ? 0 : 80);
            boolean wrap = spare >= 26 && MistPlanner.needsWrap(c,event.title,titleSize,titleWidth);
            if (wrap) spare -= 26;
            row.setInt(R.id.mist_agenda_title, "setMaxLines", wrap ? 2 : 1);
            row.setViewVisibility(R.id.mist_agenda_time, time.isEmpty() ? View.GONE : View.VISIBLE);
            row.setTextViewText(R.id.mist_agenda_time, time);
            row.setTextColor(R.id.mist_agenda_time, muted);
            size(c, row, R.id.mist_agenda_time, width < 255 ? 12 : 13);
            row.setContentDescription(R.id.mist_agenda_event,
                event.title + ", " + heading(event.day, today, false) + (time.isEmpty() ? "" : ", " + time));
            if (!preview) {
                PendingIntent open = event.localId != null ? MistWidgets.open(c, id, "reminder", event.localId) :
                    MistWidgets.open(c, id, "agenda", event.day.toString());
                row.setOnClickPendingIntent(R.id.mist_agenda_event, open);
            }
            view.addView(R.id.mist_agenda_rows, row);
        }
        return view;
    }

    private static void navigation(Context c, int id, RemoteViews view, int button, int page, int count,
                                   String scope, int color, boolean compact, boolean preview) {
        boolean visible = !compact && page >= 0 && page < count;
        view.setViewVisibility(button, visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        view.setInt(button, "setColorFilter", color);
        view.setContentDescription(button, (button == R.id.mist_agenda_prev ? "Previous" : "Next")
            + " events, page " + (page + 1) + " of " + count);
        if (!preview) view.setOnClickPendingIntent(button, MistWidgets.action(c, id, "agendaPage", scope + "|" + page));
    }

    private static String heading(LocalDate day, LocalDate today, boolean narrow) {
        if (narrow && day.equals(today)) return "Today";
        String date = day.format(DateTimeFormatter.ofPattern(narrow ? "EEE d" : "EEE, MMM d", Locale.getDefault()));
        return day.equals(today) ? "Today, " + date : date;
    }

    private static void size(Context c, RemoteViews views, int id, int sp) {
        float scale = c.getResources().getConfiguration().fontScale;
        views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, Math.min(sp, (sp + 3) / Math.max(1f, scale)));
    }
}
