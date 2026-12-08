package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.format.DateFormat;

import java.text.NumberFormat;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Stores only the current foreground aggregate for active health widgets. */
final class LauncherWidgetHealth {
    private static final String PREFS = "arete_widget_health";
    private static final String STEPS = "steps", SLEEP = "sleep", WORKOUT = "workout";

    private LauncherWidgetHealth() {}

    static void cache(Context context, HealthTilesData.Snapshot data, ZonedDateTime now, boolean steps, boolean sleep) {
        SharedPreferences.Editor change = preferences(context).edit().clear()
            .putString("day", day(now)).putLong("observedAt", now.toInstant().toEpochMilli());
        store(change, STEPS, data.steps, steps && granted(context, HealthTilesData.READ_STEPS));
        store(change, SLEEP, data.sleepMinutes, sleep && granted(context, HealthTilesData.READ_SLEEP));
        store(change, WORKOUT, data.exerciseMinutes, steps && granted(context, HealthTilesData.READ_EXERCISE));
        change.apply();
    }

    static void prune(Context context, boolean steps, boolean sleep) {
        SharedPreferences.Editor change = preferences(context).edit();
        if (!steps && !sleep) change.clear();
        else {
            if (!steps) change.remove(STEPS).remove(WORKOUT);
            if (!sleep) change.remove(SLEEP);
        }
        change.apply();
    }

    static LauncherWidgets.Tile tile(Context context, LauncherWidgets.Kind kind, ZonedDateTime now, boolean dark) {
        boolean steps = kind == LauncherWidgets.Kind.STEPS;
        String permission = steps ? HealthTilesData.READ_STEPS : HealthTilesData.READ_SLEEP;
        if (!HealthTilesData.isAvailable(context)) {
            String hint = Build.VERSION.SDK_INT >= 34 ? "Health Connect unavailable" : "Requires Android 14 or later";
            return empty(kind, hint, dark);
        }
        if (!granted(context, permission)) return empty(kind, "Connect Health Connect", dark);
        SharedPreferences data = preferences(context);
        if (!day(now).equals(data.getString("day", ""))) return empty(kind, "Open ARETĒ to update", dark);

        long observed = data.getLong("observedAt", 0L);
        if (observed > now.toInstant().toEpochMilli()) return empty(kind, "Open ARETĒ to update", dark);
        long total = data.getLong(steps ? STEPS : SLEEP, -1L);
        if (total < 0) return empty(kind, steps ? "No steps recorded today" : "No sleep measured last night", dark);

        long workout = granted(context, HealthTilesData.READ_EXERCISE) ? data.getLong(WORKOUT, -1L) : -1L;
        String time = "Updated " + java.time.Instant.ofEpochMilli(observed).atZone(now.getZone())
            .format(DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a"));
        if (!steps) {
            return new LauncherWidgets.Tile(kind.label, duration(total), "Last night", time, null, null, -1, dark);
        }
        String footer = workout >= 0 ? duration(workout) + " workout · " + time : time;
        return new LauncherWidgets.Tile(kind.label, NumberFormat.getIntegerInstance().format(total), "Today",
            footer, null, null, -1, dark);
    }

    private static LauncherWidgets.Tile empty(LauncherWidgets.Kind kind, String hint, boolean dark) {
        return new LauncherWidgets.Tile(kind.label, "—", hint, null, null, null, -1, dark);
    }

    private static String duration(long minutes) {
        if (minutes < 60) return minutes + " min";
        return minutes / 60 + "h " + minutes % 60 + "m";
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
