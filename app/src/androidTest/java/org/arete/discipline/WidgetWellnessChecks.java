package org.arete.discipline;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Deterministic weather and privacy checks. No network calls, grants or health records. */
final class WidgetWellnessChecks {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.US);

    private WidgetWellnessChecks() {}

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError("Wellness widget: " + message);
    }

    private static JSONObject hours(String first) throws Exception {
        long at = Instant.parse(first).getEpochSecond();
        JSONArray times = new JSONArray(), temperatures = new JSONArray();
        for (int index = 0; index < 6; index++) {
            times.put(at + 3600L * index);
            temperatures.put(-2 + index * 1.25);
        }
        return new JSONObject().put("time", times).put("temperature_2m", temperatures);
    }

    private static void forecast() throws Exception {
        ZoneId ny = ZoneId.of("America/New_York");
        ZonedDateTime spring = Instant.parse("2026-03-08T05:00:00Z").atZone(ny);
        JSONObject original = hours("2026-03-08T05:00:00Z");
        String[][] values = LauncherOutdoors.fourHours(original, spring, CLOCK);
        check(values != null && values.length == 4 && values[0][0].equals("01:00")
            && values[1][0].equals("03:00") && values[3][0].equals("05:00")
            && values[0][1].equals("-1°") && values[3][1].equals("3°"),
            "the next four hours skip the missing local hour and round temperatures");
        ZonedDateTime fall = Instant.parse("2026-11-01T04:30:00Z").atZone(ny);
        values = LauncherOutdoors.fourHours(hours("2026-11-01T04:00:00Z"), fall, CLOCK);
        check(values != null && values[0][0].equals("01:00") && values[1][0].equals("01:00")
            && values[2][0].equals("02:00") && !values[0][1].equals(values[1][1]),
            "two distinct local 01:00 readings keep their own temperatures");
        check(LauncherOutdoors.fourHours(original, spring.plusHours(2), CLOCK) == null,
            "do not present a partial forecast");
        check(LauncherOutdoors.fourHours(original, spring.minusHours(3), CLOCK) == null,
            "do not show a far-future reading as the next hour");
        JSONObject gap = new JSONObject(original.toString());
        gap.getJSONArray("time").put(2, spring.toEpochSecond() + 7201);
        check(LauncherOutdoors.fourHours(gap, spring, CLOCK) == null, "reject discontinuous hours");
        original.getJSONArray("temperature_2m").put(2, JSONObject.NULL);
        check(LauncherOutdoors.fourHours(original, spring, CLOCK) == null, "never replace missing temperatures with zero");
    }

    private static void daylight() {
        LocalDate day = LocalDate.of(2026, 6, 21);
        LauncherOutdoors.City pacific = new LauncherOutdoors.City(1, "Apia", "Apia", -13.83, -171.75,
            ZoneId.of("Pacific/Apia"));
        LauncherOutdoors.Window arc = LauncherOutdoors.daylight(day, pacific);
        check(arc != null && arc.start.atZone(pacific.zone).toLocalDate().equals(day)
            && arc.end.atZone(pacific.zone).toLocalDate().equals(day)
            && arc.start.isBefore(day.atTime(12, 0).atZone(pacific.zone).toInstant())
            && arc.end.isAfter(day.atTime(12, 0).atZone(pacific.zone).toInstant()),
            "sunrise and sunset use the selected city's date across the international date line");
        LauncherOutdoors.City north = new LauncherOutdoors.City(2, "Tromsø", "Tromsø", 69.65, 18.95,
            ZoneId.of("Europe/Oslo"));
        check(LauncherOutdoors.daylight(day, north) == null
            && LauncherOutdoors.daylight(day.plusMonths(6), north) == null,
            "no fabricated crossing during the polar day or night");
    }

    /** Test storage and simulated UI grants are isolated from the device's actual permissions. */
    private static final class TestContext extends ContextWrapper {
        final SharedPreferences cache;
        boolean steps, sleep;
        TestContext(Context context, SharedPreferences cache) {
            super(context);
            this.cache = cache;
        }
        @Override public int checkSelfPermission(String name) {
            if (HealthTilesData.READ_STEPS.equals(name)) return steps ? PackageManager.PERMISSION_GRANTED : PackageManager.PERMISSION_DENIED;
            if (HealthTilesData.READ_SLEEP.equals(name)) return sleep ? PackageManager.PERMISSION_GRANTED : PackageManager.PERMISSION_DENIED;
            return super.checkSelfPermission(name);
        }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            if ("arete_widget_health".equals(name)) return cache;
            return super.getSharedPreferences(name, mode);
        }
    }

    private static void health(Context context) {
        SharedPreferences storage = context.getSharedPreferences("test_widget_wellness", Context.MODE_PRIVATE);
        TestContext test = new TestContext(context, storage);
        ZonedDateTime now = ZonedDateTime.parse("2026-12-31T23:55:00+03:00[Africa/Dar_es_Salaam]");
        HealthTilesData.Snapshot sample = new HealthTilesData.Snapshot(6248L, 462L, 54L);
        try {
            storage.edit().clear().apply();
            LauncherWidgetHealth.cache(test, sample, now, true);
            check(!storage.contains("steps") && !storage.contains("sleep") && !storage.contains("workout"),
                "no health totals cached without permission");
            test.steps = test.sleep = true;
            LauncherWidgetHealth.cache(test, sample, now, true);
            check(storage.contains("steps") && storage.contains("sleep") && !storage.contains("workout"),
                "cache only the two widget metrics");
            LauncherWidgetHealth.Rest hidden = LauncherWidgetHealth.rest(test, now, false, false);
            check(hidden.steps < 0 && hidden.minutes < 0 && hidden.updated.isEmpty(), "default state is private");
            if (HealthTilesData.isAvailable(test)) {
                LauncherWidgetHealth.Rest steps = LauncherWidgetHealth.rest(test, now, false, true);
                check(steps.steps == 6248 && steps.minutes < 0 && !steps.updated.isEmpty(),
                    "showing steps does not reveal sleep");
                LauncherWidgetHealth.Rest sleep = LauncherWidgetHealth.rest(test, now, true, false);
                check(sleep.minutes == 462 && sleep.steps < 0, "showing sleep does not reveal steps");
                check(MistWellness.visibleSteps(test, now.plusMinutes(6)) == null, "midnight hides yesterday's steps");
                check(MistWellness.visibleSteps(test, now.minusMinutes(1)) == null, "future data remains hidden");
                check(MistWellness.visibleSteps(test, now.withZoneSameInstant(ZoneId.of("UTC"))) == null,
                    "a zone change needs a fresh reading");
            }
            test.steps = false;
            check(MistWellness.visibleSteps(test, now) == null, "re-check grant before showing stored data");
            LauncherWidgetHealth.prune(test, true);
            check(!storage.contains("steps") && storage.contains("sleep"), "prune only the revoked metric");
            LauncherWidgetHealth.prune(test, false);
            check(storage.getAll().isEmpty(), "removing the last widget clears the cache");
        } finally {
            storage.edit().clear().apply();
        }
    }

    static void run(Context c) throws Exception {
        forecast();
        daylight();
        health(c);
    }
}
