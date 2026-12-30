package org.arete.discipline;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Seven days ending today. Each arc compares completions with the busiest day in this same window. */
final class MistWeek extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final WeeklyReview.Summary week;
    private final String[] days = new String[7], numbers = new String[7];
    private final int peak, ink, muted, track, tint;
    private final float unit, font;

    MistWeek(CalendarActivity host, WeeklyReview.Summary week) {
        super(host);
        this.week = week;
        peak = Math.max(1, week.total(week.peak()));
        ink = host.ink();
        muted = host.muted();
        track = host.dark() ? 0xff393a49 : 0xffe6e6ef;
        tint = MistDialog.of(host.dark()).accent;
        unit = getResources().getDisplayMetrics().density;
        font = Math.min(1.25f, getResources().getConfiguration().fontScale);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        DateTimeFormatter weekday = DateTimeFormatter.ofPattern("EEEEE", Locale.getDefault());
        StringBuilder description = new StringBuilder("Last seven days.");
        for (int i=0; i<7; i++) {
            LocalDate day = week.start.plusDays(i);
            days[i] = weekday.format(day);
            numbers[i] = Integer.toString(day.getDayOfMonth());
            description.append(' ').append(day.format(DateTimeFormatter.ofPattern("EEE d MMM"))).append(", ")
                .append(week.total(i)).append(" done.");
        }
        setContentDescription(description);
        setMinimumHeight(host.d(62));
    }

    @Override protected void onDraw(Canvas canvas) {
        float cell = getWidth()/7f, radius = Math.min(15.5f*unit,cell*.39f), cy = 18*unit;
        for (int i=0; i<7; i++) {
            float cx = cell*(i+.5f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.7f*unit);
            paint.setColor(track);
            canvas.drawCircle(cx,cy,radius,paint);
            if (week.total(i)>0) {
                paint.setColor(tint);
                canvas.drawArc(cx-radius,cy-radius,cx+radius,cy+radius,-90,360f*week.total(i)/peak,false,paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(i==6?tint:ink);
            paint.setTextSize(Math.min(12*unit*font,radius*.95f));
            canvas.drawText(numbers[i],cx,cy-(paint.ascent()+paint.descent())/2,paint);
            paint.setColor(i==6?tint:muted);
            paint.setTextSize(12*unit*font);
            canvas.drawText(days[i],cx,55*unit,paint);
        }
    }
}
