package org.arete.discipline;

import android.content.Context;
import android.text.format.DateFormat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Translates the planner's real calendar and checklist records into launcher copy. */
final class LauncherWidgetPlan {
    private static final Pattern TRIP_TITLE = Pattern.compile(
        "(?i)\\b(?:flight(?:s)?|boarding|departure|check[ -]?in for .+ flight|airport transfer|"
            + "rail journey|ferry|train (?:to|from)|bus (?:to|from)|travel (?:to|from))\\b");
    private static final Pattern ROUTE = Pattern.compile(
        "(?<![A-Za-z0-9])([A-Z]{3})\\s*(?:→|➜|(?i:to))\\s*([A-Z]{3})(?![A-Za-z0-9])");
    private static final Pattern DASH_ROUTE = Pattern.compile(
        "(?<![A-Za-z0-9])([A-Z]{3})\\s*[-–—]\\s*([A-Z]{3})(?![A-Za-z0-9])");
    private static final DateTimeFormatter AGENDA_DATE = DateTimeFormatter.ofPattern("EEEE · d MMMM");

    private LauncherWidgetPlan() {}

    static LauncherWidgets.Tile agenda(Context context, ZonedDateTime now, boolean dark) {
        LocalDate day = now.toLocalDate();
        List<CalendarStore.Entry> entries = new CalendarStore(context).on(day);
        List<Event> events = events(context, now, day, entries);
        Checklist progress = new Checklist(context, day, entries);
        long millis = now.toInstant().toEpochMilli();
        Event upcoming = events.stream().filter(item -> !item.allDay && item.available(millis))
            .min(Comparator.comparingLong(item -> item.begin)).orElse(null);
        String upcomingText = upcoming == null ? "" : ((upcoming.begin <= millis && upcoming.end > millis)
            ? "Now" : clock(context, upcoming.start)) + " · " + caption(upcoming.title, 92);
        return new LauncherWidgets.Tile(day.format(AGENDA_DATE), quantity(events.size(), "event") + " today",
            quantity(progress.tasks - progress.tasksDone, "open task") + " · "
                + quantity(progress.habits - progress.habitsDone, "habit") + " left",
            upcomingText, null, null, -1, dark);
    }

    static LauncherWidgets.Tile progress(Context context, ZonedDateTime now, boolean dark) {
        LocalDate day = now.toLocalDate();
        Checklist progress = new Checklist(context, day, new CalendarStore(context).on(day));
        int total = progress.tasks + progress.habits;
        int done = progress.tasksDone + progress.habitsDone;
        int percent = total == 0 ? -1 : Math.round(100f * done / total);
        String value = percent < 0 ? "All clear" : percent + "%";
        String detail = total == 0 ? "Nothing planned for today" : progress.tasksDone + " of " + quantity(progress.tasks, "task");
        String footer = total == 0 ? "" : progress.habitsDone + " of " + quantity(progress.habits, "habit");
        return new LauncherWidgets.Tile(LauncherWidgets.Kind.PROGRESS.label, value, detail, footer, null, null, percent, dark);
    }

    static Event nextTrip(Context context, ZonedDateTime now) {
        LocalDate day = now.toLocalDate();
        LocalDate last = day.plusDays(29);
        List<CalendarStore.Entry> local = new CalendarStore(context).between(day, last);
        long millis = now.toInstant().toEpochMilli();
        return events(context, now, last, local).stream()
            .filter(event -> event.available(millis) && travel(event))
            .min(Comparator.comparingLong(event -> event.begin)).orElse(null);
    }

    static LauncherWidgets.Tile journey(Context context, ZonedDateTime now, Event event, boolean dark) {
        String label = LauncherWidgets.Kind.JOURNEY.label;
        if (event == null) {
            return new LauncherWidgets.Tile(label, "No trip planned", "Next 30 days", "Open calendar",
                null, null, -1, dark);
        }
        LocalDate today = now.toLocalDate();
        String day = event.date.isBefore(today) ? "In progress" : event.date.equals(today) ? "Today"
            : event.date.equals(today.plusDays(1)) ? "Tomorrow"
            : event.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
        String[] route = route(event.title, event.location, true);
        String start = route == null ? (event.start == null ? "" : clock(context, event.start)) : route[0];
        String end = route == null ? (event.finish == null ? "" : clock(context, event.finish)) : route[1];
        String footer = caption(event.location, 80);
        if (route != null && event.start != null) day += " · " + clock(context, event.start);
        return new LauncherWidgets.Tile(label, caption(event.title, 90), day, footer, start, end, -1, dark);
    }

    private static boolean travel(Event event) {
        return TRIP_TITLE.matcher(event.title).find() || route(event.title, event.location, false) != null;
    }

    static String[] route(String title, String location, boolean allowDash) {
        for (String source : new String[]{title, location}) {
            Matcher tokens = ROUTE.matcher(source);
            if (tokens.find()) return new String[]{tokens.group(1), tokens.group(2)};
            if (allowDash && TRIP_TITLE.matcher(title).find()) {
                Matcher separated = DASH_ROUTE.matcher(source);
                if (separated.find()) return new String[]{separated.group(1), separated.group(2)};
            }
        }
        return null;
    }

    private static List<Event> events(Context context, ZonedDateTime now, LocalDate last,
                                      List<CalendarStore.Entry> local) {
        List<Event> result = new ArrayList<>();
        for (CalendarStore.Entry item : local) {
            if (!item.event) continue;
            boolean allDay = item.start == null;
            ZonedDateTime starts = item.date.atTime(allDay ? LocalTime.MIN : item.start).atZone(now.getZone());
            long begin = starts.toInstant().toEpochMilli();
            long end = allDay ? item.date.plusDays(1).atStartOfDay(now.getZone()).toInstant().toEpochMilli()
                : item.end == null ? begin : item.date.atTime(item.end).atZone(now.getZone()).toInstant().toEpochMilli();
            result.add(new Event(item.id, item.title, "", item.date, item.start, item.end, begin, end, allDay));
        }
        Set<Long> calendars = LifeConnections.selectedCalendars(context);
        if (!calendars.isEmpty()) {
            DeviceCalendar provider = new DeviceCalendar(context);
            for (DeviceCalendar.Occurrence item : provider.between(now.toLocalDate(), last, now.getZone(), calendars)) {
                long end = item.allDay ? item.endDate.atStartOfDay(now.getZone()).toInstant().toEpochMilli() : item.endMillis;
                long begin = item.allDay ? item.startDate.atStartOfDay(now.getZone()).toInstant().toEpochMilli() : item.beginMillis;
                LocalTime finish = item.endMillis > item.beginMillis ? item.end : null;
                result.add(new Event("", item.title, item.location, item.startDate, item.start, finish,
                    begin, end, item.allDay));
            }
        }
        return result;
    }

    private static String clock(Context context, LocalTime time) {
        return time.format(DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a"));
    }

    private static String quantity(int count, String singular) {
        return count + " " + singular + (count == 1 ? "" : "s");
    }

    private static String caption(String value, int max) {
        return Store.clip(value.replaceAll("[\\p{Cntrl}\\s]+", " ").trim(), max);
    }

    private static final class Checklist {
        final int tasks, tasksDone, habits, habitsDone;

        Checklist(Context context, LocalDate day, List<CalendarStore.Entry> entries) {
            int planned = 0, complete = 0;
            for (CalendarStore.Entry item : entries) {
                if (item.event) continue;
                planned++;
                if (item.done) complete++;
            }
            tasks = planned;
            tasksDone = complete;
            int[] stats = new Store(context).stats(day);
            habitsDone = stats[0];
            habits = stats[1];
        }
    }

    static final class Event {
        final String localId, title, location;
        final LocalDate date;
        final LocalTime start, finish;
        final long begin, end;
        final boolean allDay;

        Event(String localId, String title, String location, LocalDate date, LocalTime start, LocalTime finish,
              long begin, long end, boolean allDay) {
            this.localId = localId;
            this.title = title;
            this.location = location;
            this.date = date;
            this.start = start;
            this.finish = finish;
            this.begin = begin;
            this.end = end;
            this.allDay = allDay;
        }

        boolean available(long when) { return begin >= when || end > when; }
    }
}
