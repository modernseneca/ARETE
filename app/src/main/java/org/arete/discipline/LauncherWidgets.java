package org.arete.discipline;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.RemoteViews;

import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The independent widgets registered with Android's home-screen widget picker. */
public abstract class LauncherWidgets extends AppWidgetProvider {
    static final String EXTRA_DESTINATION = "org.arete.discipline.extra.WIDGET_DESTINATION";
    static final String EXTRA_EVENT_ID = "org.arete.discipline.extra.WIDGET_EVENT_ID";
    static final String EXTRA_EVENT_DAY = "org.arete.discipline.extra.WIDGET_EVENT_DAY";
    private static final ExecutorService READER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object REFRESH_TOKEN = new Object();

    enum Kind {
        AGENDA(Agenda.class, "agenda", "Agenda"),
        DAYLIGHT(Daylight.class, "daylight", "Golden hour"),
        STEPS(Steps.class, "health", "Steps"),
        WEATHER(Weather.class, "weather", "Weather"),
        WEATHER_BRIEF(WeatherBrief.class, "weather", "Weather brief"),
        JOURNEY(Journey.class, "journey", "Travel"),
        SLEEP(Sleep.class, "health", "Sleep clock"),
        PROGRESS(Progress.class, "progress", "Daily progress");

        final Class<? extends LauncherWidgets> receiver;
        final String destination, label;

        Kind(Class<? extends LauncherWidgets> receiver, String destination, String label) {
            this.receiver = receiver;
            this.destination = destination;
            this.label = label;
        }

        boolean outdoors() { return this == DAYLIGHT || this == WEATHER || this == WEATHER_BRIEF; }
    }

    static final class Tile {
        final String label, value, detail, footer, start, end;
        final int progress;
        final boolean dark;

        Tile(String label, String value, String detail, String footer, String start, String end,
             int progress, boolean dark) {
            this.label = text(label);
            this.value = text(value);
            this.detail = text(detail);
            this.footer = text(footer);
            this.start = text(start);
            this.end = text(end);
            this.progress = progress < 0 ? -1 : Math.min(100, progress);
            this.dark = dark;
        }

        private static String text(String value) { return value == null ? "" : value; }
    }

    private final Kind kind;

    private LauncherWidgets(Kind kind) { this.kind = kind; }

    public static final class Agenda extends LauncherWidgets { public Agenda() { super(Kind.AGENDA); } }
    public static final class Daylight extends LauncherWidgets { public Daylight() { super(Kind.DAYLIGHT); } }
    public static final class Steps extends LauncherWidgets { public Steps() { super(Kind.STEPS); } }
    public static final class Weather extends LauncherWidgets { public Weather() { super(Kind.WEATHER); } }
    public static final class WeatherBrief extends LauncherWidgets { public WeatherBrief() { super(Kind.WEATHER_BRIEF); } }
    public static final class Journey extends LauncherWidgets { public Journey() { super(Kind.JOURNEY); } }
    public static final class Sleep extends LauncherWidgets { public Sleep() { super(Kind.SLEEP); } }
    public static final class Progress extends LauncherWidgets { public Progress() { super(Kind.PROGRESS); } }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refreshBroadcast(context, manager, ids);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                                   int id, Bundle options) {
        refreshBroadcast(context, manager, new int[]{id});
    }

    @Override public void onDisabled(Context context) {
        if (kind != Kind.STEPS && kind != Kind.SLEEP) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        LauncherWidgetHealth.prune(context, hasWidget(context, manager, Kind.STEPS),
            hasWidget(context, manager, Kind.SLEEP));
    }

    private void refreshBroadcast(Context context, AppWidgetManager manager, int[] ids) {
        Context app = context.getApplicationContext();
        PendingResult result = goAsync();
        READER.execute(() -> {
            try { render(app, manager, kind, ids, ZonedDateTime.now()); }
            finally { if (result != null) result.finish(); }
        });
    }

    /** Coalesce adjacent saves and avoid calendar/health work when no corresponding widget exists. */
    static void refresh(Context context) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            MAIN.removeCallbacksAndMessages(REFRESH_TOKEN);
            MAIN.postAtTime(() -> refreshBroadcast(app, null), REFRESH_TOKEN,
                android.os.SystemClock.uptimeMillis() + 160);
        });
    }

    static void refreshBroadcast(Context context, PendingResult result) {
        Context app = context.getApplicationContext();
        READER.execute(() -> {
            try {
                AppWidgetManager manager = AppWidgetManager.getInstance(app);
                ZonedDateTime now = ZonedDateTime.now();
                for (Kind kind : Kind.values()) render(app, manager, kind, ids(app, manager, kind), now);
            } finally { if (result != null) result.finish(); }
        });
    }

    static void cacheHealth(Context context, HealthTilesData.Snapshot snapshot, ZonedDateTime observedAt) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        boolean steps = hasWidget(context, manager, Kind.STEPS);
        boolean sleep = hasWidget(context, manager, Kind.SLEEP);
        if (steps || sleep) {
            LauncherWidgetHealth.cache(context, snapshot, observedAt, steps, sleep);
            refresh(context);
        }
    }

    private static int[] ids(Context context, AppWidgetManager manager, Kind kind) {
        return manager == null ? new int[0] : manager.getAppWidgetIds(new ComponentName(context, kind.receiver));
    }

    private static boolean hasWidget(Context context, AppWidgetManager manager, Kind kind) {
        return ids(context, manager, kind).length > 0;
    }

    private static void render(Context context, AppWidgetManager manager, Kind kind,
                               int[] ids, ZonedDateTime now) {
        if (ids.length == 0) return;
        int appearance = context.getSharedPreferences("arete_appearance", Context.MODE_PRIVATE)
            .getInt("mode", 0);
        boolean dark = appearance == 2 || appearance == 0 && DayTheme.at(now).dark;
        Tile tile;
        LauncherWidgetPlan.Event event = null;
        try {
            switch (kind) {
                case AGENDA -> tile = LauncherWidgetPlan.agenda(context, now, dark);
                case JOURNEY -> {
                    event = LauncherWidgetPlan.nextTrip(context, now);
                    tile = LauncherWidgetPlan.journey(context, now, event, dark);
                }
                case PROGRESS -> tile = LauncherWidgetPlan.progress(context, now, dark);
                case STEPS, SLEEP -> tile = LauncherWidgetHealth.tile(context, kind, now, dark);
                case WEATHER, WEATHER_BRIEF, DAYLIGHT -> tile = LauncherOutdoors.tile(context, kind, now, dark);
                default -> throw new IllegalStateException("Unknown home widget");
            }
        } catch (RuntimeException unavailable) {
            Log.w("ARETE_Widgets", "Could not refresh " + kind);
            tile = new Tile(kind.label, "Data unavailable", "Open ARETĒ to check", null, null, null, -1, dark);
        }
        for (int id : ids) {
            RemoteViews views = LauncherWidgetRenderer.render(context, id, kind, tile, open(context, kind, id, event));
            manager.updateAppWidget(id, views);
        }
    }

    private static PendingIntent open(Context context, Kind kind, int id, LauncherWidgetPlan.Event event) {
        Class<?> activity = kind.outdoors() ? WidgetWeatherActivity.class : CalendarActivity.class;
        Intent intent = new Intent(context, activity)
            .setAction("org.arete.discipline.OPEN_HOME_WIDGET")
            .setData(new Uri.Builder().scheme("arete").authority("widget").appendPath(kind.name())
                .appendPath(Integer.toString(id)).build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_DESTINATION, kind.destination);
        if (event != null) {
            intent.putExtra(EXTRA_EVENT_DAY, event.date.toString());
            if (!event.localId.isEmpty()) intent.putExtra(EXTRA_EVENT_ID, event.localId);
        }
        return PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
