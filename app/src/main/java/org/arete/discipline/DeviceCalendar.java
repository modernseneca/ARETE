package org.arete.discipline;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Instances;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads Android calendar occurrences without copying them into ARETĒ storage. */
final class DeviceCalendar {
    private static final String[] CALENDAR_COLUMNS = {
        Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME,
        Calendars.ACCOUNT_TYPE, Calendars.CALENDAR_COLOR, Calendars.CALENDAR_ACCESS_LEVEL,
        Calendars.VISIBLE, Calendars.SYNC_EVENTS
    };
    private static final String[] OCCURRENCE_COLUMNS = {
        Instances.EVENT_ID, Instances.CALENDAR_ID, Instances.TITLE, Instances.EVENT_LOCATION,
        Instances.ALL_DAY, Instances.BEGIN, Instances.END, Instances.STATUS, Events.DELETED, Events.AVAILABILITY
    };

    static final class Source {
        final long id;
        final String name;
        final String account;
        final String accountType;
        final int color;
        final boolean writable;
        final boolean visible;
        final boolean syncEnabled;

        Source(long id, String name, String account, String accountType, int color,
               boolean writable, boolean visible, boolean syncEnabled) {
            this.id = id;
            this.name = name;
            this.account = account;
            this.accountType = accountType;
            this.color = color;
            this.writable = writable;
            this.visible = visible;
            this.syncEnabled = syncEnabled;
        }

        boolean isGoogle() {
            return "com.google".equals(accountType);
        }
    }

    static final class Occurrence {
        final long eventId;
        final long calendarId;
        final String title;
        final String location;
        final boolean allDay;
        final boolean busy;
        final long beginMillis;
        final long endMillis;
        final LocalDate startDate;
        /** Exclusive end date for all-day items, or the date of the actual end time. */
        final LocalDate endDate;
        final LocalTime start;
        final LocalTime end;

        Occurrence(long eventId, long calendarId, String title, String location, boolean allDay,
                   long beginMillis, long endMillis, ZoneId zone) {
            this(eventId,calendarId,title,location,allDay,beginMillis,endMillis,zone,true);
        }

        Occurrence(long eventId,long calendarId,String title,String location,boolean allDay,
                   long beginMillis,long endMillis,ZoneId zone,boolean busy) {
            this.eventId = eventId;
            this.calendarId = calendarId;
            this.title = title;
            this.location = location;
            this.allDay = allDay;
            this.busy = busy;
            this.beginMillis = beginMillis;
            ZoneId displayZone = allDay ? ZoneOffset.UTC : zone;
            ZonedDateTime begins = Instant.ofEpochMilli(beginMillis).atZone(displayZone);
            ZonedDateTime ends = Instant.ofEpochMilli(Math.max(beginMillis, endMillis)).atZone(displayZone);
            if (allDay && !ends.toLocalDate().isAfter(begins.toLocalDate())) {
                ends = begins.toLocalDate().plusDays(1).atStartOfDay(ZoneOffset.UTC);
            }
            this.endMillis = ends.toInstant().toEpochMilli();
            this.startDate = begins.toLocalDate();
            this.endDate = ends.toLocalDate();
            this.start = allDay ? null : begins.toLocalTime();
            this.end = allDay ? null : ends.toLocalTime();
        }

        boolean occursOn(LocalDate day, ZoneId zone) {
            return overlaps(this, new Range(day, day, zone));
        }

        String key() {
            return calendarId + ":" + eventId + ":" + beginMillis;
        }
    }

    private final Context context;
    private final ContentResolver resolver;

    DeviceCalendar(Context context) {
        this.context = context.getApplicationContext();
        this.resolver = context.getContentResolver();
    }

    boolean hasPermission() {
        return context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
    }

    List<Source> calendars() {
        if (!hasPermission()) return Collections.emptyList();
        List<Source> result = new ArrayList<>();
        try (Cursor cursor = resolver.query(Calendars.CONTENT_URI, CALENDAR_COLUMNS,
                Calendars.CALENDAR_ACCESS_LEVEL + ">=?", new String[]{Integer.toString(Calendars.CAL_ACCESS_FREEBUSY)},
                null)) {
            if (cursor == null) return result;
            while (cursor.moveToNext()) {
                String name = text(cursor, 1);
                result.add(new Source(cursor.getLong(0), name.isEmpty() ? "Calendar" : name,
                        text(cursor, 2), text(cursor, 3), cursor.getInt(4),
                        cursor.getInt(5) >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                        cursor.getInt(6) != 0, cursor.getInt(7) != 0));
            }
        } catch (SecurityException ignored) {
            return Collections.emptyList();
        }
        result.sort(Comparator.comparing((Source source) -> source.account, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(source -> source.name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    List<Occurrence> on(LocalDate day, ZoneId zone, Set<Long> calendarIds) {
        return between(day, day, zone, calendarIds);
    }

    /** A null selection uses Android's visible calendars. An empty selection shows no external events. */
    List<Occurrence> between(LocalDate first, LocalDate lastInclusive, ZoneId zone,
                             Set<Long> calendarIds) {
        return readOccurrences(first,lastInclusive,zone,calendarIds,false);
    }

    List<Occurrence> forPlanning(LocalDate first,LocalDate lastInclusive,ZoneId zone,Set<Long> calendarIds) {
        return readOccurrences(first,lastInclusive,zone,calendarIds,true);
    }

    private List<Occurrence> readOccurrences(LocalDate first,LocalDate lastInclusive,ZoneId zone,
                                             Set<Long> calendarIds,boolean requireAccess) {
        if(requireAccess&&!hasPermission())throw new SecurityException("Calendar permission is unavailable");
        if (!hasPermission() || first.isAfter(lastInclusive)
                || (calendarIds != null && calendarIds.isEmpty())) return Collections.emptyList();

        Range range = new Range(first, lastInclusive, zone);
        Uri.Builder uri = Instances.CONTENT_URI.buildUpon();
        // Timed events use the device zone. All-day events use UTC calendar dates.
        ContentUris.appendId(uri, Math.min(range.localStart, range.utcStart));
        ContentUris.appendId(uri, Math.max(range.localEnd, range.utcEnd));

        String selector = Calendars.VISIBLE + "=?";
        String[] parameters = {"1"};
        if (calendarIds != null) {
            selector = Instances.CALENDAR_ID + " IN ("
                    + String.join(",", Collections.nCopies(calendarIds.size(), "?")) + ")";
            parameters = new String[calendarIds.size()];
            int i = 0;
            for (Long id : calendarIds) parameters[i++] = Long.toString(id);
        }

        List<Occurrence> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (Cursor cursor = resolver.query(uri.build(), OCCURRENCE_COLUMNS, selector, parameters, null)) {
            if (cursor == null) {
                if(requireAccess)throw new IllegalStateException("Calendar availability is unavailable");
                return result;
            }
            while (cursor.moveToNext()) {
                if (cursor.getInt(7) == Events.STATUS_CANCELED || cursor.getInt(8) != 0
                        || cursor.isNull(5)) continue;
                String title = text(cursor, 2);
                long begin = cursor.getLong(5);
                long end = cursor.isNull(6) ? begin : cursor.getLong(6);
                Occurrence entry = new Occurrence(cursor.getLong(0), cursor.getLong(1),
                        title.isEmpty() ? "Calendar event" : title, text(cursor, 3),
                        cursor.getInt(4) != 0, begin, end, zone,cursor.getInt(9)!=Events.AVAILABILITY_FREE);
                if (overlaps(entry, range) && seen.add(entry.key())) result.add(entry);
            }
        } catch (SecurityException denied) {
            if(requireAccess)throw denied;
            return Collections.emptyList();
        }
        result.sort(Comparator.comparing((Occurrence entry) -> entry.startDate)
                .thenComparing(entry -> !entry.allDay)
                .thenComparingLong(entry -> entry.beginMillis)
                .thenComparingLong(entry -> entry.eventId));
        return result;
    }

    Intent insert(CalendarStore.Entry entry, ZoneId zone, Long calendarId) {
        boolean allDay = entry.start == null;
        Instant begin = allDay ? entry.date.atStartOfDay(ZoneOffset.UTC).toInstant()
                : entry.date.atTime(entry.start).atZone(zone).toInstant();
        Instant end = allDay ? entry.date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()
                : entry.end == null ? begin.plus(Duration.ofHours(1))
                : entry.date.atTime(entry.end).atZone(zone).toInstant();
        if (!end.isAfter(begin)) end = begin.plus(Duration.ofHours(1));

        Intent intent = new Intent(Intent.ACTION_INSERT, Events.CONTENT_URI)
                .putExtra(Events.TITLE, entry.title)
                .putExtra(Events.DESCRIPTION, entry.notes)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin.toEpochMilli())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end.toEpochMilli());
        // A receiving calendar app may still ask the user to choose the calendar.
        if (calendarId != null) intent.putExtra(Events.CALENDAR_ID, calendarId.longValue());
        return intent;
    }

    Intent view(Occurrence occurrence) {
        return occurrenceIntent(Intent.ACTION_VIEW, occurrence);
    }

    Intent edit(Occurrence occurrence) {
        return occurrenceIntent(Intent.ACTION_EDIT, occurrence);
    }

    private static Intent occurrenceIntent(String action, Occurrence entry) {
        return new Intent(action, ContentUris.withAppendedId(Events.CONTENT_URI, entry.eventId))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, entry.beginMillis)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, entry.endMillis)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, entry.allDay);
    }

    private static boolean overlaps(Occurrence entry, Range range) {
        if (entry.allDay) return entry.startDate.isBefore(range.afterLast) && entry.endDate.isAfter(range.first);
        if (entry.endMillis == entry.beginMillis) {
            return entry.beginMillis >= range.localStart && entry.beginMillis < range.localEnd;
        }
        return entry.beginMillis < range.localEnd && entry.endMillis > range.localStart;
    }

    private static String text(Cursor cursor, int index) {
        return cursor.isNull(index) ? "" : cursor.getString(index).trim();
    }

    private static final class Range {
        final LocalDate first;
        final LocalDate afterLast;
        final long localStart;
        final long localEnd;
        final long utcStart;
        final long utcEnd;

        Range(LocalDate first, LocalDate last, ZoneId zone) {
            this.first = first;
            this.afterLast = last.plusDays(1);
            this.localStart = first.atStartOfDay(zone).toInstant().toEpochMilli();
            this.localEnd = afterLast.atStartOfDay(zone).toInstant().toEpochMilli();
            this.utcStart = first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
            this.utcEnd = afterLast.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        }
    }
}
