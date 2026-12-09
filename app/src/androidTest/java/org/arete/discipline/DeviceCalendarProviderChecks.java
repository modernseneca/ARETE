package org.arete.discipline;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Instances;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

/** Runs within NativeChecks using an in-memory Android provider and no user calendar accounts. */
final class DeviceCalendarProviderChecks {
    static void run(Context context) {
        if (Build.VERSION.SDK_INT < 29) return;
        LocalDate day = LocalDate.of(2026, 12, 4);
        ZoneId zone = ZoneId.of("Africa/Dar_es_Salaam");
        FixtureProvider provider = new FixtureProvider();
        DeviceCalendar calendar = new DeviceCalendar(fixtureContext(context, provider, true));

        List<DeviceCalendar.Source> calendars = calendar.calendars();
        require(calendars.size() == 1 && calendars.get(0).isGoogle() && calendars.get(0).writable,
                "Reads a writable Google calendar from provider metadata");
        List<DeviceCalendar.Occurrence> date = calendar.on(day, zone, Collections.singleton(41L));
        require(date.size() == 2 && date.get(0).allDay && date.get(1).start.equals(LocalTime.of(0, 45)),
                "Filters duplicates, cancelled and deleted records, while retaining all-day and local-midnight rows");
        require(date.get(0).busy && !date.get(1).busy,
                "Keeps linked free events visible while excluding them from busy planning time");
        require(provider.queryStart <= millis("2026-12-03T21:00:00Z")
                && provider.queryEnd >= millis("2026-12-05T00:00:00Z"),
                "Queries both UTC all-day and local timed boundaries");
        LocalDate nextDay = day.plusDays(1);
        List<DeviceCalendar.Occurrence> grid = calendar.between(day.minusDays(1), nextDay, zone, Collections.singleton(41L));
        require(grid.size() == 3 && grid.get(2).occursOn(nextDay, zone) && !grid.get(2).occursOn(day, zone),
                "A calendar grid finds the timed occurrence on the neighboring date");
        require(grid.get(0).occursOn(day, zone) && !grid.get(0).occursOn(nextDay, zone),
                "The all-day marker stops at the exclusive end date");

        CalendarStore.Entry entry = new CalendarStore.Entry(null, "Fixture event", day, null, null,
                "Synthetic notes", true, false);
        Intent insert = calendar.insert(entry, zone, 41L);
        require(Intent.ACTION_INSERT.equals(insert.getAction()) && Events.CONTENT_URI.equals(insert.getData())
                && insert.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
                && insert.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1) == millis("2026-12-04T00:00:00Z")
                && insert.getLongExtra(Events.CALENDAR_ID, -1) == 41L,
                "Prefills the outgoing calendar confirmation sheet instead of writing the provider");
        Intent edit = calendar.edit(date.get(1));
        require(Intent.ACTION_EDIT.equals(edit.getAction()) && "71".equals(edit.getData().getLastPathSegment())
                && edit.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1) == millis("2026-12-03T21:45:00Z"),
                "Edit intent identifies the original recurring event and occurrence");
        require(Intent.ACTION_VIEW.equals(calendar.view(date.get(1)).getAction()), "View uses the calendar app");

        DeviceCalendar denied = new DeviceCalendar(fixtureContext(context, provider, false));
        require(denied.calendars().isEmpty() && denied.on(day, zone, null).isEmpty(),
                "Missing READ_CALENDAR is safe and returns no data");
        require(provider.queryCount == 3, "Intent creation and permission denial do not query or write the provider");
    }

    private static Context fixtureContext(Context context, FixtureProvider provider, boolean allow) {
        return new ContextWrapper(context) {
            private final ContentResolver fixture = ContentResolver.wrap(provider);

            @Override public Context getApplicationContext() { return this; }
            @Override public ContentResolver getContentResolver() { return fixture; }
            @Override public int checkSelfPermission(String permission) {
                return allow ? PackageManager.PERMISSION_GRANTED : PackageManager.PERMISSION_DENIED;
            }
        };
    }

    private static final class FixtureProvider extends ContentProvider {
        int queryCount;
        long queryStart;
        long queryEnd;

        @Override public boolean onCreate() { return true; }

        @Override public Cursor query(Uri uri, String[] projection, String selection,
                                      String[] selectionArgs, String sortOrder) {
            queryCount++;
            MatrixCursor rows = new MatrixCursor(projection);
            if (Calendars.CONTENT_URI.equals(uri)) {
                rows.addRow(new Object[]{41L, "Fixture calendar", "fixture@example.invalid", "com.google",
                    0xff336655, Calendars.CAL_ACCESS_OWNER, 1, 1});
            } else {
                List<String> parts = uri.getPathSegments();
                require(uri.toString().startsWith(Instances.CONTENT_URI.toString() + "/")
                        && selection.equals(Instances.CALENDAR_ID + " IN (?)")
                        && "41".equals(selectionArgs[0]), "Queries only the selected Android calendar ID");
                queryStart = Long.parseLong(parts.get(2));
                queryEnd = Long.parseLong(parts.get(3));
                rows.addRow(row(70, true, "2026-12-04T00:00:00Z", "2026-12-05T00:00:00Z", 0, 0));
                rows.addRow(row(71, false, "2026-12-03T21:45:00Z", "2026-12-03T22:15:00Z", 0, 0));
                rows.addRow(row(71, false, "2026-12-03T21:45:00Z", "2026-12-03T22:15:00Z", 0, 0));
                rows.addRow(row(72, false, "2026-12-04T07:00:00Z", "2026-12-04T08:00:00Z", Events.STATUS_CANCELED, 0));
                rows.addRow(row(73, false, "2026-12-04T08:00:00Z", "2026-12-04T09:00:00Z", 0, 1));
                rows.addRow(row(71, false, "2026-12-04T21:45:00Z", "2026-12-04T22:15:00Z", 0, 0));
            }
            return rows;
        }

        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues values) { throw new AssertionError("Unexpected provider insert"); }
        @Override public int delete(Uri uri, String selection, String[] args) { throw new AssertionError("Unexpected provider delete"); }
        @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
            throw new AssertionError("Unexpected provider update");
        }
    }

    private static Object[] row(long eventId, boolean allDay, String from, String to, int status, int deleted) {
        return new Object[]{eventId, 41L, "Fixture event", "", allDay ? 1 : 0,
                millis(from), millis(to), status, deleted,
                eventId == 71 ? Events.AVAILABILITY_FREE : Events.AVAILABILITY_BUSY};
    }

    private static long millis(String timestamp) { return Instant.parse(timestamp).toEpochMilli(); }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
