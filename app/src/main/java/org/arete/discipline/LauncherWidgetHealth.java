package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.text.format.DateFormat;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Stores only the current foreground aggregate for active health widgets. */
final class LauncherWidgetHealth {
    private static final String PREFS = "arete_widget_health";
    private static final String STEPS = "steps", SLEEP = "sleep";

    private LauncherWidgetHealth() {}

    static void cache(Context context, HealthTilesData.Snapshot data, ZonedDateTime now, boolean rest) {
        if (!rest) {
            prune(context, false);
            return;
        }
        SharedPreferences.Editor change = preferences(context).edit().clear()
            .putString("day", day(now)).putLong("observedAt", now.toInstant().toEpochMilli());
        store(change, STEPS, data.steps, granted(context, HealthTilesData.READ_STEPS));
        store(change, SLEEP, data.sleepMinutes, granted(context, HealthTilesData.READ_SLEEP));
        change.apply();
    }

    static void prune(Context context, boolean rest) {
        SharedPreferences data = preferences(context);
        if (!rest) {
            if (!data.getAll().isEmpty()) data.edit().clear().apply();
            return;
        }
        SharedPreferences.Editor change = data.edit().remove("workout");
        if (!granted(context, HealthTilesData.READ_STEPS)) change.remove(STEPS);
        if (!granted(context, HealthTilesData.READ_SLEEP)) change.remove(SLEEP);
        change.apply();
    }

    /** No records or history. Re-check grants and day boundaries before revealing either half. */
    static final class Rest {
        final long minutes, steps;
        final String updated;
        Rest(long minutes, long steps, String updated) {
            this.minutes = minutes;
            this.steps = steps;
            this.updated = updated;
        }
    }

    static Rest rest(Context context, ZonedDateTime now, boolean showSleep, boolean showSteps) {
        Rest none = new Rest(-1, -1, "");
        if ((!showSleep && !showSteps) || !HealthTilesData.isAvailable(context)) return none;
        SharedPreferences data = preferences(context);
        long stamp = data.getLong("observedAt", 0);
        if (!day(now).equals(data.getString("day", "")) || stamp <= 0
                || stamp > now.toInstant().toEpochMilli()) return none;
        long minutes = showSleep && granted(context, HealthTilesData.READ_SLEEP) ? data.getLong(SLEEP, -1) : -1;
        long steps = showSteps && granted(context, HealthTilesData.READ_STEPS) ? data.getLong(STEPS, -1) : -1;
        if (minutes < 0 && steps < 0) return none;
        DateTimeFormatter format = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a");
        return new Rest(minutes, steps, format.format(java.time.Instant.ofEpochMilli(stamp).atZone(now.getZone())));
    }

    private static String day(ZonedDateTime time) { return time.toLocalDate() + "|" + time.getZone().getId(); }

    private static boolean granted(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static void store(SharedPreferences.Editor editor, String key, Long value, boolean allowed) {
        if (allowed && value != null && value >= 0) editor.putLong(key, value);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
