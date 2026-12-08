package org.arete.discipline;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Draws the native home-screen widget views sent to the Android launcher. */
final class LauncherWidgetRenderer {
    private static final int WIDE_FALLBACK = 204;
    private static final int TALL_FALLBACK = 125;
    private static final Pattern NUMBER = Pattern.compile("[\\p{Nd}][\\p{Nd},.]*%?");

    private LauncherWidgetRenderer() {}

    static RemoteViews render(Context context, int appWidgetId, LauncherWidgets.Kind kind,
                              LauncherWidgets.Tile tile, PendingIntent open) {
        int layout = switch (kind) {
            case AGENDA, WEATHER_BRIEF -> R.layout.widget_agenda;
            case DAYLIGHT -> R.layout.widget_daylight;
            case STEPS -> R.layout.widget_steps;
            case WEATHER -> R.layout.widget_weather;
            case JOURNEY -> R.layout.widget_travel;
            case SLEEP -> R.layout.widget_sleep;
            case PROGRESS -> R.layout.widget_progress;
        };
        Palette palette = Palette.forWidget(kind, tile.dark);
        RemoteViews view = new RemoteViews(context.getPackageName(), layout);
        Bundle size = appWidgetId > 0 ? AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId) : Bundle.EMPTY;
        int width = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, WIDE_FALLBACK);
        int height = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, TALL_FALLBACK);
        boolean narrow = width < 150 || context.getResources().getConfiguration().fontScale > 1.30f;
        boolean shortCard = height < 114;
        boolean editorial = kind == LauncherWidgets.Kind.AGENDA || kind == LauncherWidgets.Kind.WEATHER_BRIEF;
        view.setInt(R.id.widget_root, "setBackgroundResource", palette.background);
        show(view, R.id.widget_label, tile.label, palette.accent);
        show(view, R.id.widget_value, editorial ? emphasis(tile.value, palette.accent) : tile.value,
            editorial ? palette.ink : palette.mainMetric);
        String detail = tile.detail;
        String footer = tile.footer;
        if (kind == LauncherWidgets.Kind.WEATHER && !tile.start.isEmpty()) {
            detail = tile.start + " humidity";
            footer = tile.footer.isEmpty() ? tile.detail : tile.detail + " · " + tile.footer;
        }
        show(view, R.id.widget_detail, editorial ? emphasis(detail, palette.accent) : detail,
            kind == LauncherWidgets.Kind.PROGRESS ? palette.ink : palette.muted);
        show(view, R.id.widget_footer, shortCard && kind == LauncherWidgets.Kind.SLEEP ? "" : footer, palette.muted);
        if (narrow) {
            view.setTextViewTextSize(R.id.widget_label, TypedValue.COMPLEX_UNIT_SP, 10);
            int valueSize = switch (kind) {
                case STEPS, WEATHER -> tile.value.length() > 8 ? 16 : 25;
                case AGENDA, WEATHER_BRIEF -> 19;
                case JOURNEY, SLEEP -> 15;
                case DAYLIGHT, PROGRESS -> 18;
            };
            view.setTextViewTextSize(R.id.widget_value, TypedValue.COMPLEX_UNIT_SP, valueSize);
        }
        view.setImageViewBitmap(R.id.widget_icon, icon(context, kind, palette.accent));
        if (kind == LauncherWidgets.Kind.SLEEP) {
            view.setTextColor(R.id.widget_clock, palette.ink);
            if (narrow) view.setTextViewTextSize(R.id.widget_clock, TypedValue.COMPLEX_UNIT_SP, 28);
        }
        if (kind == LauncherWidgets.Kind.DAYLIGHT || kind == LauncherWidgets.Kind.JOURNEY) {
            show(view, R.id.widget_start, tile.start, palette.accent);
            show(view, R.id.widget_end, tile.end, palette.accent);
        }
        if (!editorial && kind != LauncherWidgets.Kind.SLEEP) {
            boolean timeline = kind == LauncherWidgets.Kind.JOURNEY && (!tile.start.isEmpty() || !tile.end.isEmpty());
            boolean showChart = (tile.progress >= 0 || timeline) && (!shortCard || kind == LauncherWidgets.Kind.PROGRESS);
            view.setViewVisibility(R.id.widget_art, showChart ? View.VISIBLE : View.GONE);
            if (showChart) {
                view.setImageViewBitmap(R.id.widget_art, chart(context, kind, width, palette, tile.progress));
            }
        }
        if (open != null) view.setOnClickPendingIntent(R.id.widget_root, open);
        return view;
    }

    private static void show(RemoteViews view, int field, CharSequence content, int color) {
        view.setTextViewText(field, content);
        view.setTextColor(field, color);
        view.setViewVisibility(field, content.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private static SpannableString emphasis(String value, int accent) {
        SpannableString highlighted = new SpannableString(value);
        Matcher numbers = NUMBER.matcher(value);
        while (numbers.find()) {
            highlighted.setSpan(new ForegroundColorSpan(accent), numbers.start(), numbers.end(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return highlighted;
    }

    private static Bitmap icon(Context context, LauncherWidgets.Kind kind, int tint) {
        int edge = Math.max(22, Visuals.dp(context, 21));
        Bitmap graphic = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(graphic);
        String existing = switch (kind) {
            case AGENDA -> "widgets";
            case STEPS -> "walk";
            case SLEEP -> "moon";
            case PROGRESS -> "check";
            default -> null;
        };
        if (existing != null) {
            Visuals.Icon glyph = new Visuals.Icon(context, existing, tint, 19);
            glyph.setBounds(0, 0, edge, edge);
            glyph.draw(canvas);
            return graphic;
        }
        canvas.scale(edge / 24f, edge / 24f);
        Paint paint = linePaint(tint, 1.65f);
        switch (kind) {
            case DAYLIGHT -> {
                canvas.drawArc(6f, 9f, 18f, 21f, 180f, 180f, false, paint);
                canvas.drawLine(3, 16, 21, 16, paint);
                canvas.drawLine(6, 20, 18, 20, paint);
                canvas.drawLine(12, 3, 12, 6, paint);
                canvas.drawLine(5, 6, 7, 8, paint);
                canvas.drawLine(19, 6, 17, 8, paint);
            }
            case WEATHER, WEATHER_BRIEF -> {
                Path drop = new Path();
                drop.moveTo(12, 3);
                drop.cubicTo(10, 7, 6, 11, 6, 15);
                drop.cubicTo(6, 23, 18, 23, 18, 15);
                drop.cubicTo(18, 11, 14, 7, 12, 3);
                drop.close();
                canvas.drawPath(drop, paint);
                canvas.drawArc(9f, 12f, 15f, 18f, 85f, 85f, false, paint);
            }
            case JOURNEY -> drawPlane(canvas, paint, 12, 12, 20);
            default -> { }
        }
        return graphic;
    }

    private static Bitmap chart(Context context, LauncherWidgets.Kind kind, int widthDp, Palette palette, int progress) {
        int w = Math.max(115, Math.min(420, widthDp));
        int h = kind == LauncherWidgets.Kind.DAYLIGHT ? 23 : 18;
        float density = Math.min(2f, context.getResources().getDisplayMetrics().density);
        Bitmap graphic = Bitmap.createBitmap((int) (w * density), (int) (h * density), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(graphic);
        canvas.scale(density, density);
        float left = 5f, right = w - 5f;
        float filled = Math.max(0f, Math.min(1f, progress / 100f));
        int track = withAlpha(palette.accent, 57);
        Paint brush = linePaint(track, 4f);
        if (kind == LauncherWidgets.Kind.JOURNEY) {
            drawJourney(canvas, palette, w, h, brush);
        } else if (kind == LauncherWidgets.Kind.DAYLIGHT) {
            drawDaylight(canvas, palette, w, filled, brush);
        } else {
            if (kind == LauncherWidgets.Kind.WEATHER) brush.setStrokeWidth(3f);
            final float y = h * .5f;
            canvas.drawLine(left, y, right, y, brush);
            if (filled > 0f) {
                brush.setShader(new LinearGradient(left, y, right, y, palette.glow, palette.accent, Shader.TileMode.CLAMP));
                canvas.drawLine(left, y, left + (right - left) * filled, y, brush);
            }
        }
        return graphic;
    }

    private static void drawDaylight(Canvas canvas, Palette palette, int width, float filled, Paint brush) {
        float left = 5f, right = width - 5f;
        Path track = new Path();
        track.moveTo(left, 18f);
        track.quadTo(width * .50f, -2.5f, right, 18f);
        canvas.drawPath(track, brush);
        if (filled > 0f) {
            android.graphics.PathMeasure measure = new android.graphics.PathMeasure(track, false);
            float length = measure.getLength() * filled;
            Path interval = new Path();
            measure.getSegment(0f, length, interval, true);
            brush.setShader(new LinearGradient(left, 0f, right, 0f, palette.glow, palette.accent, Shader.TileMode.CLAMP));
            canvas.drawPath(interval, brush);
            float[] position = new float[2];
            if (measure.getPosTan(length, position, null)) {
                brush.setShader(null);
                brush.setStyle(Paint.Style.FILL);
                brush.setColor(palette.accent);
                canvas.drawCircle(position[0], position[1], 4.0f, brush);
                brush.setColor(Color.WHITE);
                canvas.drawCircle(position[0], position[1], 2.15f, brush);
            }
        }
    }

    private static void drawJourney(Canvas canvas, Palette palette, int width, int height, Paint brush) {
        float y = height / 2f;
        brush.setStrokeWidth(1.35f);
        brush.setPathEffect(new DashPathEffect(new float[]{2f, 4.5f}, 0));
        canvas.drawLine(6, y, width / 2f - 12, y, brush);
        canvas.drawLine(width / 2f + 12, y, width - 6, y, brush);
        brush.setPathEffect(null);
        brush.setColor(palette.accent);
        brush.setStyle(Paint.Style.FILL);
        canvas.drawCircle(5f, y, 2.5f, brush);
        canvas.drawCircle(width - 5f, y, 2.5f, brush);
        brush.setStyle(Paint.Style.STROKE);
        drawPlane(canvas, brush, width / 2f, y, 17f);
    }

    private static void drawPlane(Canvas canvas, Paint brush, float x, float y, float size) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(size / 20f, size / 20f);
        canvas.drawLine(-8f, 0f, 8.5f, 0f, brush);
        canvas.drawLine(-3f, -7f, 2.5f, 0f, brush);
        canvas.drawLine(-3f, 7f, 2.5f, 0f, brush);
        canvas.drawLine(-8f, -3f, -5.5f, 0f, brush);
        canvas.drawLine(-8f, 3f, -5.5f, 0f, brush);
        canvas.restore();
    }

    private static Paint linePaint(int color, float width) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
        return paint;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ff_ffff) | (alpha << 24);
    }

    private static final class Palette {
        final int ink, muted, accent, mainMetric, glow, background;

        Palette(boolean dark, int accent, int glow, int background) {
            ink = dark ? 0xfff8f4ff : 0xff211c37;
            muted = dark ? 0xffd5cde9 : 0xff514967;
            this.accent = accent;
            mainMetric = dark ? 0xfff6f1ff : accent;
            this.glow = glow;
            this.background = background;
        }

        static Palette forWidget(LauncherWidgets.Kind kind, boolean dark) {
            return switch (kind) {
                case AGENDA, SLEEP -> new Palette(dark, dark ? 0xffd9c5ff : 0xff503989, 0xffa88ded,
                    dark ? R.drawable.widget_lavender_night : R.drawable.widget_lavender_day);
                case DAYLIGHT -> new Palette(dark, dark ? 0xffffd895 : 0xff6d4522, 0xffdf9c49,
                    dark ? R.drawable.widget_warm_night : R.drawable.widget_warm_day);
                case STEPS -> new Palette(dark, dark ? 0xff9be8d4 : 0xff1b6759, 0xff77b8aa,
                    dark ? R.drawable.widget_mint_night : R.drawable.widget_mint_day);
                case WEATHER, WEATHER_BRIEF, JOURNEY -> new Palette(dark, dark ? 0xffb6e3ff : 0xff23577d, 0xff81a9e4,
                    dark ? R.drawable.widget_ice_night : R.drawable.widget_ice_day);
                case PROGRESS -> new Palette(dark, dark ? 0xffdcc8ff : 0xff54398e, 0xffb183e6,
                    dark ? R.drawable.widget_accent_night : R.drawable.widget_accent_day);
            };
        }
    }
}
