package org.arete.discipline;

import android.content.Context;
import android.text.format.DateFormat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.arete.discipline.CalendarStore.Entry;
import org.arete.discipline.DeviceCalendar.Occurrence;

/** A read-only, local snapshot for Today and the in-call planner. */
final class LivingPlan {
    private static final String PLANNING = "arete_planning";
    private static final String FIRST = "firstTask";
    final List<Entry> open = new ArrayList<>();
    final List<Item> upcoming = new ArrayList<>();
    final Entry focus;
    final Entry tomorrowFirst;
    final boolean chosen;
    final boolean missed;
    final int completed;
    final String contextLine;

    static final class Item {
        final String title;
        final LocalTime start;
        final Entry local;
        final Occurrence linked;

        private Item(Entry local, Occurrence linked) {
            this.local = local;
            this.linked = linked;
            title = local != null ? local.title : linked.title;
            start = local != null ? local.start : linked.start;
        }
    }

    /** The date in the marker prevents a moved task from inheriting an old priority. */
    static void rememberFirst(Context context, String id, LocalDate day) {
        context.getSharedPreferences(PLANNING, Context.MODE_PRIVATE).edit()
            .putString(FIRST, day + "/" + id).apply();
    }

    /** Local-only snapshot for reminders. A missing calendar never implies free time. */
    LivingPlan(Context context, CalendarStore store, ZonedDateTime now) {
        this(context, store, null, now);
    }

    LivingPlan(Context context, CalendarStore store, LifeConnections connections, ZonedDateTime now) {
        this(store.all(), connections != null && connections.availabilityReady(now.toLocalDate())
                ? connections.events() : null,
            now, context.getSharedPreferences(PLANNING, Context.MODE_PRIVATE).getString(FIRST, ""),
            DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a", Locale.ENGLISH));
    }

    LivingPlan(List<Entry> entries, List<Occurrence> linked, ZonedDateTime now, String first,
               DateTimeFormatter clock) {
        LocalDate day = now.toLocalDate();
        LocalDate tomorrow = day.plusDays(1);
        LocalTime minute = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        Entry picked = null;
        int finished = 0;
        boolean busy = false;
        for (Entry entry : entries) {
            if (entry.done) {
                if (day.equals(entry.completedOn)) finished++;
                continue;
            }
            if (!entry.event) {
                if (!entry.date.isAfter(day)) open.add(entry);
                if (tomorrow.equals(entry.date) && isFirst(entry, first)) picked = entry;
            }
            if (!day.equals(entry.date)) continue;
            if (entry.start != null && !entry.start.isBefore(minute)) {
                upcoming.add(new Item(entry, null));
            } else if (entry.event && (entry.start == null || !ended(entry, minute))) {
                busy = true;
            }
        }
        tomorrowFirst = picked;
        completed = finished;
        // Leave distant appointments in the timeline while there is work to do now.
        // Priority and an explicit first choice always take precedence.
        open.sort(Comparator.comparing((Entry entry) -> !day.equals(entry.date) || !isFirst(entry, first))
            .thenComparing(entry -> !entry.important)
            .thenComparing(entry -> entry.date, Comparator.reverseOrder())
            .thenComparing(entry -> entry.start != null && Duration.between(minute, entry.start).toMinutes() > 30)
            .thenComparing(entry -> entry.start, Comparator.nullsLast(Comparator.naturalOrder())));
        focus = open.isEmpty() ? null : open.get(0);
        chosen = focus != null && day.equals(focus.date) && isFirst(focus, first);
        missed = focus != null && (focus.date.isBefore(day) || ended(focus, minute));
        upcoming.removeIf(item -> item.local == focus);
        if (linked != null) {
            long time = now.truncatedTo(ChronoUnit.MINUTES).toInstant().toEpochMilli();
            for (Occurrence event : linked) {
                if (!event.allDay && event.startDate.equals(day) && event.beginMillis >= time) {
                    upcoming.add(new Item(null, event));
                } else if (event.busy && (event.allDay || event.beginMillis < time && event.endMillis > time)) {
                    busy = true;
                }
            }
        }
        upcoming.sort(Comparator.comparing(item -> item.start));
        contextLine = describe(day, minute, clock, busy, linked != null);
    }

    private static boolean isFirst(Entry item, String marker) {
        return !marker.isEmpty() && marker.equals(item.date + "/" + item.id);
    }

    private static boolean ended(Entry item, LocalTime minute) {
        if (item.start == null) return false;
        if (item.end != null) return !item.end.isAfter(minute);
        return Duration.between(item.start, minute).toMinutes() >= (item.event ? 30 : TimePlanning.DEFAULT_MINUTES);
    }

    private String describe(LocalDate day, LocalTime minute, DateTimeFormatter clock,
                            boolean busy, boolean ready) {
        if (focus != null) {
            if (focus.date.isBefore(day)) {
                String prior = focus.date.equals(day.minusDays(1)) ? "yesterday"
                    : focus.date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH));
                return "From " + prior + ". Pick it up now or choose a new time.";
            }
            if (missed) return "Planned for " + clock.format(focus.start) + ". Find another time?";
            if (focus.start != null) {
                if (focus.start.isAfter(minute)) {
                    return (chosen ? "You picked this for " : "Scheduled for ") + clock.format(focus.start) + ".";
                }
                return focus.end == null ? "Time to get started." : "On your calendar until " + clock.format(focus.end) + ".";
            }
            if (chosen) return "You chose this as your first task today.";
        }
        if (!upcoming.isEmpty()) {
            Item next = upcoming.get(0);
            long minutes = Duration.between(minute, next.start).toMinutes();
            if (focus != null && ready && !busy && minutes > 0 && minutes <= 90) {
                return minutes + (minutes == 1 ? " minute" : " minutes") + " until " + next.title + ".";
            }
            return next.title + (minutes == 0 ? " starts now." : " at " + clock.format(next.start) + ".");
        }
        if (focus != null) return focus.important ? "You marked this as important." : "One step at a time.";
        if (completed > 0) return "You finished " + completed + (completed == 1 ? " task" : " tasks") + " today.";
        return "What would you like to make time for?";
    }
}
