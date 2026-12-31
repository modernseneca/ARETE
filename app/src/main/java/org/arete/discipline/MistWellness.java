package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Independent launcher views. Only the picker preview uses illustrative values. */
final class MistWellness {
    private static final int[] HOURS = {R.id.mist_sky_time0, R.id.mist_sky_time1,
        R.id.mist_sky_time2, R.id.mist_sky_time3};
    private static final int[] DEGREES = {R.id.mist_sky_temp0, R.id.mist_sky_temp1,
        R.id.mist_sky_temp2, R.id.mist_sky_temp3};

    private MistWellness() {}

    static RemoteViews render(Context c, int id, String kind, ZonedDateTime now, boolean dark,
                              int width, int height, boolean preview) {
        return "sunset".equals(kind)
            ? sunset(c, id, now, dark, width, height, preview)
            : rest(c, id, now, dark, width, height, preview);
    }

    private static RemoteViews sunset(Context c, int id, ZonedDateTime now, boolean dark,
                                     int width, int height, boolean preview) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.mist_sunset);
        v.setInt(R.id.mist_well_root, "setBackgroundResource",
            dark ? R.drawable.mist_well_sun_night : R.drawable.mist_well_sun_day);
        int ink = dark ? 0xfffff5ed : 0xff3a2631;
        int muted = dark ? 0xffffd9c9 : 0xff725043;
        boolean compact = width < 277 || height < 130;
        boolean hourly = !preview && MistWidgets.prefs(c, id).getBoolean("hours", false);
        LauncherOutdoors.City city = preview ? null : LauncherOutdoors.selected(c);
        boolean setup = !preview && city == null;
        String title, place, caption;
        boolean moon = false;
        float fraction = -1f;
        String[][] forecast = null;
        if (preview) {
            title = "26° · Clear";
            place = "Dar es Salaam";
            fraction = .79f;
            caption = "Sunset in 1 h 42 min";
        } else if (setup) {
            title = "Before sunset";
            place = "Set up ↗";
            caption = "Choose a city";
            hourly = false;
        } else {
            title = LauncherOutdoors.conditions(c, city, now);
            place = city.name;
            ZonedDateTime local = now.withZoneSameInstant(city.zone);
            LauncherOutdoors.Window day = LauncherOutdoors.daylight(local.toLocalDate(), city);
            DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a");
            Instant current = local.toInstant();
            if (day == null) {
                caption = "No daylight arc today";
            } else if (current.isBefore(day.start) || !current.isBefore(day.end)) {
                moon = true;
                boolean beforeDawn = current.isBefore(day.start);
                LauncherOutdoors.Window next = beforeDawn ? day :
                    LauncherOutdoors.daylight(local.toLocalDate().plusDays(1), city);
                LauncherOutdoors.Window previous = beforeDawn ?
                    LauncherOutdoors.daylight(local.toLocalDate().minusDays(1), city) : day;
                caption = next == null ? "No sunrise tomorrow" : "Sunrise at " + clock.format(next.start.atZone(city.zone));
                if (next != null && previous != null) fraction = elapsed(previous.end, current, next.start);
            } else {
                // An absolute city-local time remains correct while Android defers widget refreshes.
                caption = "Sunset at " + clock.format(day.end.atZone(city.zone));
                fraction = elapsed(day.start, current, day.end);
            }
            if (hourly) forecast = LauncherOutdoors.hourly(c, city, now);
        }
        text(v, R.id.mist_sky_title, title, ink, compact || title.length() > 15 ? 16 : 21);
        text(v, R.id.mist_sky_place, place, muted, compact ? 11 : 13);
        text(v, R.id.mist_sky_status, caption, ink, compact ? 12 : 14);
        text(v, R.id.mist_sky_mode, setup ? "" : hourly ? "Daylight ↗" : "Hourly ↗", muted, compact ? 11 : 13);

        StringBuilder spoken = new StringBuilder();
        v.setViewVisibility(R.id.mist_sky_art, hourly ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.mist_sky_hours, forecast == null ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.mist_sky_missing, hourly && forecast == null ? View.VISIBLE : View.GONE);
        if (!hourly) {
            v.setImageViewBitmap(R.id.mist_sky_art, sky(width - 32, height - 84, dark, moon, fraction));
        } else if (forecast == null) {
            String status = "Hourly forecast unavailable";
            text(v, R.id.mist_sky_missing, status, muted, 13);
            spoken.append(status).append(". ");
        } else {
            for (int i = 0; i < 4; i++) {
                text(v, HOURS[i], forecast[i][0], muted, compact ? 10 : 12);
                text(v, DEGREES[i], forecast[i][1], ink, compact ? 15 : 21);
                spoken.append(forecast[i][0]).append(", ").append(forecast[i][1]).append(". ");
            }
        }
        v.setContentDescription(R.id.mist_sky_city, setup ? "Choose a city" : title + ", " + place + ". Change city");
        v.setContentDescription(R.id.mist_sky_toggle, spoken.toString() + caption +
            (setup ? "" : hourly ? ". Show daylight" : ". Show hourly forecast"));
        v.setOnClickPendingIntent(R.id.mist_sky_city, MistWidgets.open(c, id, "weather", ""));
        v.setOnClickPendingIntent(R.id.mist_sky_toggle, setup ? MistWidgets.open(c, id, "weather", "")
            : MistWidgets.action(c, id, "hours", ""));
        return v;
    }

    private static float elapsed(Instant start, Instant now, Instant end) {
        long length = Duration.between(start, end).getSeconds();
        if (length <= 0) return -1;
        return Math.max(0, Math.min(1, Duration.between(start, now).getSeconds() / (float) length));
    }

    /** The summary provider separately checks the user's Rest visibility choice. */
    static String visibleSteps(Context c, ZonedDateTime now) {
        long steps = LauncherWidgetHealth.rest(c, now, false, true).steps;
        return steps < 0 ? null : NumberFormat.getIntegerInstance().format(steps);
    }

    private static RemoteViews rest(Context c, int id, ZonedDateTime now, boolean dark,
                                   int width, int height, boolean preview) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.mist_rest);
        v.setInt(R.id.mist_well_root, "setBackgroundResource",
            dark ? R.drawable.mist_well_rest_night : R.drawable.mist_well_rest_day);
        v.setInt(R.id.mist_rest_divider, "setBackgroundColor", dark ? 0x26ffffff : 0x21444681);
        int muted = dark ? 0xffd0d2e7 : 0xff4e4c68;
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        boolean sleepVisible = preview || prefs.getBoolean("sleep", false);
        boolean stepsVisible = preview || prefs.getBoolean("steps", false);
        LauncherWidgetHealth.Rest data = preview ? new LauncherWidgetHealth.Rest(462, 6248, "16:20") :
            LauncherWidgetHealth.rest(c, now, sleepVisible, stepsVisible);
        boolean compact = height < 131 || width < 253;
        metric(c, v, id, true, sleepVisible, data.minutes, dark, compact, width, height);
        metric(c, v, id, false, stepsVisible, data.steps, dark, compact, width, height);
        String footer;
        if (!data.updated.isEmpty()) footer = "Updated " + data.updated + "  ·  Refresh ↗";
        else if (!sleepVisible && !stepsVisible) footer = "Health Connect ↗";
        else if (!HealthTilesData.isAvailable(c)) footer = Build.VERSION.SDK_INT < 34 ?
            "Requires Android 14 or later ↗" : "Check Health Connect ↗";
        else footer = "Open Aretē to update ↗";
        text(v, R.id.mist_rest_open, footer, muted, compact ? 11 : 13);
        v.setOnClickPendingIntent(R.id.mist_rest_open, MistWidgets.open(c, id, "health", ""));
        return v;
    }

    private static void metric(Context c, RemoteViews v, int id, boolean sleep, boolean visible,
                               long total, boolean dark, boolean compact, int width, int height) {
        int target = sleep ? R.id.mist_sleep_toggle : R.id.mist_steps_toggle;
        int eye = sleep ? R.id.mist_sleep_eye : R.id.mist_steps_eye;
        int title = sleep ? R.id.mist_sleep_title : R.id.mist_steps_title;
        int value = sleep ? R.id.mist_sleep_value : R.id.mist_steps_value;
        int image = sleep ? R.id.mist_sleep_art : R.id.mist_steps_art;
        int ink = dark ? 0xfff8f7ff : 0xff24233c;
        int accent = sleep ? (dark ? 0xffc4bcff : 0xff6455a2) : (dark ? 0xff9ce3c9 : 0xff136555);
        String label = sleep ? "Sleep" : "Steps";
        String number;
        if (!visible) number = "Tap to show";
        else if (total < 0) {
            String permission = sleep ? HealthTilesData.READ_SLEEP : HealthTilesData.READ_STEPS;
            number = c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ? "No data" : "Connect ↘";
        } else if (!sleep) number = NumberFormat.getIntegerInstance().format(total);
        else number = total < 60 ? total + " min" : total / 60 + " h " + total % 60 + " m";
        text(v, title, label, accent, compact ? 12 : 14);
        text(v, value, number, ink, total < 0 ? compact ? 13 : 16 : compact ? 18 : width < 315 ? 21 : 24);
        v.setImageViewBitmap(eye, eye(accent, visible));
        v.setImageViewBitmap(image, healthArt(width / 2 - 30, height - 103, sleep, total, dark));
        v.setContentDescription(target, label + ". " + (visible ? number + ". Tap to hide" : "Hidden. Tap to show"));
        v.setOnClickPendingIntent(target, MistWidgets.action(c, id, sleep ? "sleep" : "steps", ""));
    }

    private static void text(RemoteViews v, int field, String text, int color, int size) {
        v.setTextViewText(field, text);
        v.setTextColor(field, color);
        v.setTextViewTextSize(field, TypedValue.COMPLEX_UNIT_SP, size);
    }

    private static Paint stroke(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);
        return p;
    }

    private static Bitmap eye(int color, boolean visible) {
        Bitmap b = Bitmap.createBitmap(54, 54, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = stroke(color, 3.6f);
        Path path = new Path();
        path.moveTo(5, 27);
        path.cubicTo(17, 7, 37, 7, 49, 27);
        path.cubicTo(37, 47, 17, 47, 5, 27);
        c.drawPath(path, p);
        c.drawCircle(27, 27, 6, p);
        if (!visible) c.drawLine(8, 8, 46, 46, p);
        return b;
    }

    private static Bitmap artwork(int width, int height) {
        // Cap bitmap allocations for resized widgets and launchers with a tight binder budget.
        return Bitmap.createBitmap(Math.max(160, Math.min(820, width * 2)),
            Math.max(56, Math.min(288, height * 2)), Bitmap.Config.ARGB_8888);
    }

    private static Bitmap sky(int width, int height, boolean dark, boolean moon, float fraction) {
        Bitmap b = artwork(width, height);
        Canvas c = new Canvas(b);
        float w = b.getWidth(), h = b.getHeight();
        float r = Math.min(21, h * .115f);
        float left = r + 5, right = w - left, baseline = h - r - 4, peak = r + 5;
        float control = 2 * peak - baseline;
        Paint p = stroke(dark ? 0x45f1dbff : 0x54c28b91, Math.min(9, h * .083f));
        Path track = new Path();
        track.moveTo(left, baseline);
        track.quadTo(w / 2, control, right, baseline);
        c.drawPath(track, p);
        if (fraction < 0) return b;

        // A quadratic with a centered control point gives a linear horizontal time scale.
        float x = left + (right - left) * fraction;
        float y = baseline + 2 * fraction * (1 - fraction) * (control - baseline);
        int soft = moon ? (dark ? 0xffa2a9ff : 0xff937bbc) : 0xffefb15b;
        int edge = moon ? (dark ? 0xffe9dcff : 0xff646ca8) : (dark ? 0xffff9784 : 0xffd65e4c);
        Path active = new Path();
        active.moveTo(left, baseline);
        active.quadTo(left + (w / 2 - left) * fraction, baseline + (control - baseline) * fraction, x, y);
        p.setShader(new LinearGradient(0, 0, w, 0, soft, edge, Shader.TileMode.CLAMP));
        c.drawPath(active, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, r * 3.9f, moon ? 0xefa8adff : 0xffffcb62, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r * 3.9f, p);
        p.setShader(null);
        p.setColor(moon ? edge : 0xffe58b39);
        c.drawCircle(x, y, r, p);
        p.setColor(Color.WHITE);
        if (moon) crescent(c, p, x, y, r * .9f);
        else c.drawCircle(x, y, r * .72f, p);
        return b;
    }

    private static void crescent(Canvas c, Paint p, float x, float y, float r) {
        Path outer = new Path();
        outer.addCircle(x, y, r, Path.Direction.CW);
        Path shade = new Path();
        shade.addCircle(x + r * .62f, y - r * .42f, r * .93f, Path.Direction.CW);
        outer.op(shade, Path.Op.DIFFERENCE);
        c.drawPath(outer, p);
    }

    /** Hidden metrics never affect a drawing, even when another widget is showing the same total. */
    private static Bitmap healthArt(int width, int height, boolean sleep, long total, boolean dark) {
        Bitmap b = artwork(width, height);
        Canvas c = new Canvas(b);
        float w = b.getWidth(), h = b.getHeight();
        if (sleep) {
            float stroke = Math.min(14, h * .132f);
            Paint p = stroke(dark ? 0xff43425d : 0xffdcd7f3, stroke);
            RectF face = new RectF(w * .075f, stroke, w * .925f, 2 * h - stroke * 2.6f);
            c.drawArc(face, 180, 180, false, p);
            int accent = dark ? 0xffc8bfff : 0xff8271d8;
            p.setColor(accent);
            // A half dial spans twelve hours, independent of any personal sleep target.
            if (total > 0) c.drawArc(face, 180, 180 * Math.min(720, total) / 720f, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(dark ? 0xffeee8ff : 0xff6958b7);
            crescent(c, p, w * .5f, h * .69f, Math.min(w * .124f, h * .25f));
        } else {
            // Decorative walking path. Each waypoint stands for a thousand steps, not an hourly reading.
            int accent = dark ? 0xff90e3bf : 0xff26977c;
            float line = Math.min(6, h * .075f);
            Paint p = stroke(total < 0 ? (dark ? 0xff466161 : 0xffb5d9d0) : accent, line);
            Path trail = new Path();
            trail.moveTo(w * .04f, h * .79f);
            trail.cubicTo(w * .22f, h * .04f, w * .27f, h * 1.1f, w * .44f, h * .58f);
            trail.cubicTo(w * .61f, h * .06f, w * .67f, h * .99f, w * .945f, h * .19f);
            c.drawPath(trail, p);
            if (total >= 0) {
                p.setStyle(Paint.Style.FILL);
                Path fill = new Path(trail);
                fill.lineTo(w * .945f, h);
                fill.lineTo(w * .04f, h);
                fill.close();
                p.setShader(new LinearGradient(0, 0, 0, h, dark ? 0x989ce3c9 : 0x6978d6b7,
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
                c.drawPath(fill, p);
                p.setShader(null);
                int marks = (int) Math.min(24, total / 1000L);
                PathMeasure route = new PathMeasure(trail, false);
                float[] point = new float[2];
                p.setColor(dark ? 0xffedfff6 : 0xff136555);
                for (int i = 1; i <= marks; i++) {
                    route.getPosTan(route.getLength() * i / (marks + 1), point, null);
                    c.drawCircle(point[0], point[1], line * .78f, p);
                }
                c.drawCircle(w * .945f, h * .19f, line * 1.37f, p);
            }
        }
        return b;
    }
}
