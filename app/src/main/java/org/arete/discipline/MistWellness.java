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
import android.graphics.Typeface;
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
        v.setImageViewResource(R.id.mist_surface,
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
            moon = dark;
            fraction = moon ? .38f : .29f;
            caption = moon ? "Sunrise at 06:12" : "Sunset at 18:41";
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
        int span = width - 32;
        text(c, v, R.id.mist_sky_title, title, ink, compact || title.length() > 15 ? 16 : 21, span * 3 / 5 - 4);
        text(c, v, R.id.mist_sky_place, place, muted, compact ? 11 : 13, span * 2 / 5);
        text(c, v, R.id.mist_sky_status, caption, ink, compact ? 12 : 14, span * 2 / 3 - 3);
        text(c, v, R.id.mist_sky_mode, setup ? "" : hourly ? "Daylight ↗" : "Hourly ↗",
            muted, compact ? 11 : 13, span / 3);

        StringBuilder spoken = new StringBuilder();
        v.setViewVisibility(R.id.mist_sky_art, hourly ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.mist_sky_hours, forecast == null ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.mist_sky_missing, hourly && forecast == null ? View.VISIBLE : View.GONE);
        if (!hourly) {
            v.setImageViewBitmap(R.id.mist_sky_art, sky(width - 32, height - 78, dark, moon, fraction));
        } else if (forecast == null) {
            String status = "Hourly forecast unavailable";
            text(c, v, R.id.mist_sky_missing, status, muted, 13, span);
            spoken.append(status).append(". ");
        } else {
            for (int i = 0; i < 4; i++) {
                String hour = forecast[i][0];
                if (compact && !DateFormat.is24HourFormat(c)) {
                    hour = hour.replace(":00 ", " ");
                }
                text(c, v, HOURS[i], hour, muted, compact ? 10 : 12, span / 4);
                text(c, v, DEGREES[i], forecast[i][1], ink, compact ? 14 : 20, span / 4);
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

    /** Respect the user's Rest visibility choice when requesting steps. */
    static String visibleSteps(Context c, ZonedDateTime now) {
        long steps = LauncherWidgetHealth.rest(c, now, false, true).steps;
        return steps < 0 ? null : NumberFormat.getIntegerInstance().format(steps);
    }

    private static RemoteViews rest(Context c, int id, ZonedDateTime now, boolean dark,
                                   int width, int height, boolean preview) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.mist_rest);
        v.setImageViewResource(R.id.mist_surface,
            dark ? R.drawable.mist_well_rest_night : R.drawable.mist_well_rest_day);
        v.setInt(R.id.mist_rest_divider, "setBackgroundColor", dark ? 0x26ffffff : 0x21444681);
        int muted = dark ? 0xffd0d2e7 : 0xff4e4c68;
        SharedPreferences prefs = MistWidgets.prefs(c, id);
        boolean sleepVisible = preview || prefs.getBoolean("sleep", false);
        boolean stepsVisible = preview || prefs.getBoolean("steps", false);
        LauncherWidgetHealth.Rest data = preview ? new LauncherWidgetHealth.Rest(462, 6248, "16:20") :
            LauncherWidgetHealth.rest(c, now, sleepVisible, stepsVisible);
        boolean compact = height < 131 || width < 253;
        metric(c, v, id, true, sleepVisible, data.minutes, dark, compact, width);
        metric(c, v, id, false, stepsVisible, data.steps, dark, compact, width);
        String footer;
        if (!data.updated.isEmpty()) footer = "Updated " + data.updated + "  ·  Refresh ↗";
        else if (!sleepVisible && !stepsVisible) footer = "Health Connect ↗";
        else if (!HealthTilesData.isAvailable(c)) footer = Build.VERSION.SDK_INT < 34 ?
            "Requires Android 14 or later ↗" : "Check Health Connect ↗";
        else footer = "Open Aretē to update ↗";
        text(c, v, R.id.mist_rest_open, footer, muted, compact ? 11 : 12, width - 24);
        v.setOnClickPendingIntent(R.id.mist_rest_open, MistWidgets.open(c, id, "health", ""));
        return v;
    }

    private static void metric(Context c, RemoteViews v, int id, boolean sleep, boolean visible,
                               long total, boolean dark, boolean compact, int width) {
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
        int padding = width < 260 ? 11 : 16;
        int side = Math.round(padding * c.getResources().getDisplayMetrics().density);
        v.setViewPadding(target, side, 0, side, 0);
        int available = width / 2 - padding * 2 - 2;
        text(c, v, title, label, accent, compact ? 12 : 14, available - 22);
        int size = !visible || total < 0 ? compact ? 13 : 16 : compact ? 18 : width < 315 ? 20 : 22;
        text(c, v, value, number, ink, size, available);
        v.setImageViewBitmap(eye, eye(accent, visible));
        v.setImageViewBitmap(image, healthArt(sleep, visible ? total : -1, dark));
        v.setContentDescription(target, label + ". " + (visible ? number + ". Tap to hide" : "Hidden. Tap to show"));
        v.setOnClickPendingIntent(target, MistWidgets.action(c, id, sleep ? "sleep" : "steps", ""));
    }

    /** Fit one line using the configured font scale and available launcher column width. */
    private static void text(Context context, RemoteViews v, int field, String text,
                             int color, int size, int widthDp) {
        android.util.DisplayMetrics display = context.getResources().getDisplayMetrics();
        float desired = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, display);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(desired);
        float measured = paint.measureText(text);
        float limit = Math.max(0, widthDp - 2) * display.density;
        float fit = measured > limit ? desired * limit / measured : desired;
        // Keep large fonts where they fit. A minimum prevents unreadable type for long city names.
        float bounded = Math.max(10 * display.density, Math.min(size * 1.3f * display.density, fit));
        v.setTextViewText(field, text);
        v.setTextColor(field, color);
        v.setTextViewTextSize(field, TypedValue.COMPLEX_UNIT_PX, bounded);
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

    /** Draw at the launcher's aspect ratio. A refresh moves the light along the selected city's sky. */
    private static Bitmap sky(int width, int height, boolean dark, boolean moon, float fraction) {
        int w = Math.max(200, Math.min(800, width * 2));
        int h = Math.max(64, Math.min(288, Math.round(w * Math.min(.45f, height / (float) Math.max(1, width)))));
        Bitmap image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        float radius = Math.min(w * .051f, h * .177f);
        float left = radius * 1.30f, right = w - left;
        float horizon = h - radius * 1.18f, noon = radius * 1.26f;
        float control = 2 * noon - horizon;
        float progress = Math.max(0f, Math.min(1f, fraction));
        float x = left + (right - left) * progress;
        float y = horizon + 2 * progress * (1 - progress) * (control - horizon);
        boolean visible = fraction >= 0;
        boolean twilight = progress < .20f || progress > .80f;
        int accent = moon ? (dark ? 0xffb8b9ff : 0xff7461bc) : twilight ? 0xffff7656 : 0xffffa12e;
        int glow = moon ? (dark ? 0xff7b8bf9 : 0xff8e94ee) : twilight ? 0xffff7959 : 0xffffbb43;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        if (visible) {
            // Broad, soft halo behind the track. Keep the perimeter translucent over custom surfaces.
            float halo = Math.min(w * .39f, h * 1.10f);
            paint.setShader(new RadialGradient(x, y, halo, new int[]{
                alpha(glow, dark ? 184 : 164), alpha(glow, dark ? 74 : 58), alpha(glow, 0)
            }, new float[]{0f, .38f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, halo, paint);
            // Fade just the glow at the image edges. A straight bitmap seam would show on glass.
            int[] fade = {Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT};
            paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
            paint.setShader(new LinearGradient(0, 0, w, 0, fade, new float[]{0, .10f, .90f, 1}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(new LinearGradient(0, 0, 0, h, fade, new float[]{0, .22f, .78f, 1}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setXfermode(null);
            paint.setShader(null);
            if (moon) {
                paint.setColor(dark ? 0x92ebeaff : 0x876859a9);
                for (int i = 0; i < 11; i++) {
                    float starX = w * (.075f + i * .085f);
                    float starY = h * (.09f + (i * 19 % 29) * .018f);
                    if (Math.hypot(starX - x, starY - y) > 1.8 * radius)
                        canvas.drawCircle(starX, starY, i % 3 == 0 ? 2.4f : 1.35f, paint);
                }
            }
        }

        // A shallow reflection below the horizon and a soft, tapering baseline.
        int horizonInk = dark ? 0xfff4e2ff : 0xff9b627f;
        paint.setShader(new LinearGradient(0, horizon, w, horizon,
            new int[]{alpha(horizonInk, 0), alpha(horizonInk, 72), alpha(horizonInk, 0)},
            null, Shader.TileMode.CLAMP));
        paint.setStrokeWidth(1.8f);
        canvas.drawLine(0, horizon, w, horizon, paint);
        paint.setShader(null);
        if (visible) {
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 3; i++) {
                float half = (1.10f - i * .33f) * radius;
                float line = horizon + (.23f + i * .25f) * radius;
                paint.setColor(alpha(accent, 152 - i * 36));
                paint.setStrokeWidth(Math.max(1.4f, radius * .10f));
                canvas.drawLine(x - half, line, x + half, line, paint);
            }
        }

        Path track = new Path();
        track.moveTo(left, horizon);
        track.quadTo(w / 2f, control, right, horizon);
        Paint route = stroke(alpha(horizonInk, dark ? 89 : 70), Math.min(5.8f, h * .045f));
        canvas.drawPath(track, route);
        if (!visible) return image;

        // De Casteljau's first segment terminates exactly at the disk, even at dawn and dusk.
        Path elapsed = new Path();
        elapsed.moveTo(left, horizon);
        elapsed.quadTo(left + (w / 2f - left) * progress, horizon + (control - horizon) * progress, x, y);
        int trail = moon ? (dark ? 0xff748ddf : 0xff9080bf) : (dark ? 0xffee8283 : 0xffeaa0a0);
        route.setShader(new LinearGradient(left, 0, Math.max(left + 1, x), 0,
            alpha(trail, 130), accent, Shader.TileMode.CLAMP));
        canvas.drawPath(elapsed, route);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(x, y, radius * 1.8f, alpha(glow, 250),
            alpha(glow, 0), Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius * 1.8f, paint);
        paint.setShader(null);
        if (moon) {
            paint.setColor(dark ? 0xff494986 : 0xff776ac1);
            canvas.drawCircle(x, y, radius, paint);
            paint.setColor(0xfff4f5ff);
            crescent(canvas, paint, x, y, radius * .80f);
        } else {
            paint.setShader(new LinearGradient(x, y - radius, x, y + radius,
                0xfffffdc7, twilight ? 0xffff8d42 : 0xffffb42b, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, radius, paint);
            paint.setShader(null);
        }
        canvas.drawCircle(x, y, radius, stroke(moon ? 0x9de6ddff : 0xfafffff1, Math.max(1.6f, radius * .09f)));
        return image;
    }

    private static int alpha(int rgb, int opacity) {
        return (rgb & 0x00ffffff) | (opacity << 24);
    }


    private static void crescent(Canvas c, Paint p, float x, float y, float r) {
        Path outer = new Path();
        outer.addCircle(x, y, r, Path.Direction.CW);
        Path shade = new Path();
        shade.addCircle(x + r * .62f, y - r * .42f, r * .93f, Path.Direction.CW);
        outer.op(shade, Path.Op.DIFFERENCE);
        c.drawPath(outer, p);
    }

    /**
     * A fixed 110 by 56 drawing space keeps the dials circular. Both views use fitCenter,
     * so a launcher can change either dimension without elongating the marks.
     * The display scales are not personalized health goals. Totals remain uncapped in text.
     */
    private static Bitmap healthArt(boolean sleep, long total, boolean dark) {
        Bitmap b = Bitmap.createBitmap(330, 168, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(3, 3);
        int track = sleep ? (dark ? 0xff504c69 : 0xffded8f4) : (dark ? 0xff325756 : 0xffc8e6e2);
        int accent = sleep ? (dark ? 0xffc8bfff : 0xff7765c7) : (dark ? 0xff90e3bf : 0xff238b74);
        int symbol = sleep ? (dark ? 0xffe4deff : 0xff6958b7) : (dark ? 0xffb2f1d9 : 0xff136555);
        Paint p = stroke(track, 5.5f);
        RectF face = new RectF(4, 2, 106, 104);
        c.drawArc(face, 180, 180, false, p);
        if (total > 0) {
            float scale = sleep ? 720f : 10_000f;
            p.setColor(accent);
            c.drawArc(face, 180, 180 * Math.min(1f, total / scale), false, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(symbol);
        if (sleep) {
            crescent(c, p, 55, 40, 12);
        } else {
            c.drawCircle(57, 28, 3.3f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.9f);
            Path walker = new Path();
            walker.moveTo(43, 42);
            walker.lineTo(48, 39);
            walker.lineTo(52, 34);
            walker.lineTo(57, 35.5f);
            walker.lineTo(61, 40);
            walker.lineTo(66, 41);
            walker.moveTo(56, 35.5f);
            walker.lineTo(53, 43);
            walker.lineTo(45, 52);
            walker.moveTo(53, 43);
            walker.lineTo(60, 47);
            walker.lineTo(62, 53);
            c.drawPath(walker, p);
        }
        return b;
    }
}
