package org.arete.discipline;

import android.app.Instrumentation;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import org.arete.discipline.MistWidgets.Kind;
import org.json.JSONArray;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

/** Optional integration test for an isolated emulator with appwidget grantbind enabled. */
final class WidgetHostChecks {
    private final Instrumentation tests;
    private final Context c;
    private final AppWidgetManager manager;
    private final AppWidgetHost host;
    private final EnumMap<Kind, Integer> ids = new EnumMap<>(Kind.class);
    private final EnumMap<Kind, AppWidgetHostView> views = new EnumMap<>(Kind.class);

    private WidgetHostChecks(Instrumentation tests) throws Exception {
        this.tests = tests;
        c = tests.getTargetContext();
        manager = AppWidgetManager.getInstance(c);
        host = main(() -> new AppWidgetHost(c, 0x4d490000 | (android.os.Process.myPid() & 0xffff)));
    }

    static void run(Instrumentation tests) throws Exception {
        new WidgetHostChecks(tests).exercise();
    }

    private void exercise() throws Exception {
        Store previous = new Store(c);
        LocalDate today = LocalDate.now();
        SharedPreferences sky = c.getSharedPreferences("arete_widget_outdoors", Context.MODE_PRIVATE);
        Map<String, ?> originalSky = sky.getAll();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate selected = monday.equals(today) ? monday.plusDays(1) : monday;
        try {
            Store fixture = new Store(c);
            fixture.data = Store.fresh();
            fixture.get("habits").put(Store.obj("id", "walk", "name", "Walk", "start", today.toString()));
            fixture.get("habits").put(Store.obj("id", "read", "name", "Read", "start", today.toString()));
            fixture.save();
            CalendarStore calendar = new CalendarStore(c);
            CalendarStore.Entry task = calendar.save(new CalendarStore.Entry(null, "Call Leo", today, null, null,
                "", false, false), 20);
            calendar.save(new CalendarStore.Entry(null, "Check-in", selected, null, null, "", true, false));
            fakeWeather(sky);
            main(() -> { host.startListening(); return null; });
            for (Kind kind : Kind.values()) bind(kind);
            for (Kind kind : Kind.values()) {
                await("first update for " + kind.key, () -> ready(kind));
                check(views.get(kind).getAppWidgetId() == ids.get(kind), kind.key + " host ID");
            }

            click(Kind.WEEK, monday.equals(selected) ? R.id.mist_day_0 : R.id.mist_day_1);
            await("calendar date and appointment", () ->
                selected.toString().equals(prefs(Kind.WEEK).getString("selected", "")) &&
                text(Kind.WEEK, R.id.mist_week_title).equals("Check-in") &&
                text(Kind.WEEK, R.id.mist_week_reset).equals("Today"));
            click(Kind.WEEK, R.id.mist_week_reset);
            await("return to today", () -> today.toString().equals(prefs(Kind.WEEK).getString("selected", ""))
                && text(Kind.WEEK, R.id.mist_week_reset).equals("This week"));

            long anchor = calendar.nextRepeatReminder(task.id);
            click(Kind.TASKS, R.id.mist_task_0);
            await("complete task", () -> text(Kind.TASKS, R.id.mist_task_count).equals("1 of 1 done"));
            check(calendar.find(task.id).done && calendar.repeatReminder(task.id) == 0, "stop repeat on completion");
            click(Kind.TASKS, R.id.mist_task_0);
            await("undo task", () -> text(Kind.TASKS, R.id.mist_task_count).equals("0 of 1 done"));
            check(!calendar.find(task.id).done && calendar.nextRepeatReminder(task.id) == anchor && anchor > 0,
                "restore exact repeat anchor");

            click(Kind.HABIT, R.id.mist_habit_switch);
            await("cycle habit", () -> text(Kind.HABIT, R.id.mist_habit_name).startsWith("Read"));
            click(Kind.HABIT, R.id.mist_habit_log);
            await("log habit", () -> text(Kind.HABIT, R.id.mist_habit_log).contains("Undo"));
            check(new Store(c).done("read", today.toString()), "persist habit");
            click(Kind.HABIT, R.id.mist_habit_log);
            await("undo habit", () -> text(Kind.HABIT, R.id.mist_habit_log).contains("Log today"));
            check(!new Store(c).done("read", today.toString()), "undo persisted habit");

            click(Kind.SUNSET, R.id.mist_sky_toggle);
            await("show hourly", () -> prefs(Kind.SUNSET).getBoolean("hours", false)
                && text(Kind.SUNSET, R.id.mist_sky_mode).startsWith("Daylight")
                && text(Kind.SUNSET, R.id.mist_sky_temp0).contains("22"));
            click(Kind.SUNSET, R.id.mist_sky_toggle);
            await("show daylight", () -> text(Kind.SUNSET, R.id.mist_sky_mode).startsWith("Hourly"));

            for (boolean sleep : new boolean[]{true, false}) {
                String key = sleep ? "sleep" : "steps";
                int button = sleep ? R.id.mist_sleep_toggle : R.id.mist_steps_toggle;
                int value = sleep ? R.id.mist_sleep_value : R.id.mist_steps_value;
                check(textOnMain(Kind.REST, value).equals("Tap to show"), "private by default " + key);
                click(Kind.REST, button);
                await("reveal " + key, () -> prefs(Kind.REST).getBoolean(key, false)
                    && !text(Kind.REST, value).equals("Tap to show"));
                click(Kind.REST, button);
                await("hide " + key, () -> !prefs(Kind.REST).getBoolean(key, true)
                    && text(Kind.REST, value).equals("Tap to show"));
            }

            for (int page : new int[]{1, 2, 0}) {
                click(Kind.GLANCE, R.id.mist_cycle);
                await("summary page " + page, () -> prefs(Kind.GLANCE).getInt("cycle", -1) == page);
            }
            check(!prefs(Kind.REST).contains("cycle") && !prefs(Kind.WEEK).contains("steps"),
                "actions remain scoped to the bound provider");
        } finally {
            try {
                main(() -> { host.stopListening(); return null; });
            } finally {
                try {
                    for (int id : ids.values()) {
                        host.deleteAppWidgetId(id);
                        MistWidgets.prefs(c, id).edit().clear().apply();
                    }
                } finally {
                    restoreWeather(sky, originalSky);
                    previous.save();
                }
            }
        }
    }

    private void bind(Kind kind) throws Exception {
        ComponentName provider = new ComponentName(c, kind.type);
        int id = host.allocateAppWidgetId();
        ids.put(kind, id);
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, kind.width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, kind.width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, kind.height);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, kind.height);
        check(manager.bindAppWidgetIdIfAllowed(id, provider, options), "grant widget binding for " + kind.key);
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        check(info != null && provider.equals(info.provider), "bound provider " + kind.key);
        views.put(kind, main(() -> host.createView(c, id, info)));
    }

    /** Initial placeholder layouts have no click listeners until the provider has rendered. */
    private boolean ready(Kind kind) {
        int entry = switch (kind) {
            case WEEK -> R.id.mist_day_0;
            case TASKS -> R.id.mist_task_0;
            case HABIT -> R.id.mist_habit_log;
            case AURA -> R.id.mist_mic;
            case REVIEW -> R.id.mist_play;
            case REST -> R.id.mist_sleep_toggle;
            case SUNSET -> R.id.mist_sky_toggle;
            case GLANCE -> R.id.mist_cycle;
        };
        View control = views.get(kind).findViewById(entry);
        return control != null && control.hasOnClickListeners();
    }

    private void click(Kind kind, int control) throws Exception {
        check(main(() -> {
            View button = views.get(kind).findViewById(control);
            return button != null && button.getVisibility() == View.VISIBLE && button.performClick();
        }), "click " + kind.key + " " + c.getResources().getResourceEntryName(control));
    }

    private SharedPreferences prefs(Kind kind) {
        return MistWidgets.prefs(c, ids.get(kind));
    }

    private String textOnMain(Kind kind, int field) throws Exception {
        return main(() -> text(kind, field));
    }

    private String text(Kind kind, int field) {
        TextView view = views.get(kind).findViewById(field);
        return view == null ? "" : view.getText().toString();
    }

    private <T> T main(Callable<T> request) throws Exception {
        FutureTask<T> result = new FutureTask<>(request);
        tests.runOnMainSync(result);
        return result.get();
    }

    private void await(String action, BooleanSupplier ready) throws Exception {
        long until = SystemClock.elapsedRealtime() + 12_000;
        do {
            if (main(ready::getAsBoolean)) return;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < until);
        throw new AssertionError("AppWidgetHost timeout " + action);
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError("AppWidgetHost " + message);
    }

    private static void fakeWeather(SharedPreferences sky) {
        long now = System.currentTimeMillis();
        JSONArray hours = new JSONArray(), temperatures = new JSONArray();
        for (int i = 0; i < 5; i++) {
            hours.put(now / 1000 + 1800 + i * 3600);
            temperatures.put(22 + i);
        }
        sky.edit().clear().putInt("city", 7411).putString("name", "Fixture")
            .putString("zone", "UTC").putInt("degrees", 21).putInt("conditions", 0)
            .putLong("observed", now).putLong("retry", now + 600_000)
            .putString("hourly", Store.obj("time", hours, "temperature_2m", temperatures).toString()).apply();
    }

    private static void restoreWeather(SharedPreferences sky, Map<String, ?> before) {
        SharedPreferences.Editor edit = sky.edit().clear();
        for (Map.Entry<String, ?> item : before.entrySet()) {
            String key = item.getKey();
            Object value = item.getValue();
            if (value instanceof String s) edit.putString(key, s);
            else if (value instanceof Integer i) edit.putInt(key, i);
            else if (value instanceof Boolean b) edit.putBoolean(key, b);
            else if (value instanceof Long n) edit.putLong(key, n);
        }
        edit.apply();
    }
}
