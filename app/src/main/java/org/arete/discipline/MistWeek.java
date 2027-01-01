package org.arete.discipline;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Each day is a separate, keyboard and TalkBack accessible target. */
final class MistWeek extends LinearLayout {
    private final CalendarActivity host;
    private static int tint(CalendarActivity host) {return host.dark()?0xffc7baff:0xff5b4fb3;}

    MistWeek(CalendarActivity host,WeeklyReview.Summary week,int selected,IntConsumer change) {
        super(host);
        this.host=host;
        int peak=Math.max(1,week.total(week.peak()));
        for(int index=0;index<7;index++) {
            int i=index;
            LocalDate date=week.start.plusDays(i);
            LinearLayout day=host.column();
            day.setGravity(Gravity.CENTER);
            host.pad(day,0,7,0,7);
            day.addView(new Ring(host,date.getDayOfMonth(),week.total(i)/(float)peak),new LayoutParams(-1,host.d(37)));
            TextView label=host.text(date.getDayOfWeek().getDisplayName(TextStyle.NARROW,Locale.getDefault()),
                12,host.muted(),Typeface.DEFAULT);
            label.setGravity(Gravity.CENTER);
            day.addView(label);
            day.setContentDescription(date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMM"))+
                ", "+week.total(i)+" done");
            host.click(day,()->{select(i);change.accept(i);});
            addView(day,new LayoutParams(0,-2,1));
        }
        select(selected);
    }

    private void select(int selected) {
        for(int i=0;i<7;i++) {
            View day=getChildAt(i);
            day.setSelected(selected==i);
            day.setBackground(host.touch(host.d(24),selected==i?
                (host.dark()?0xff36324a:0xffeeebfa):Color.TRANSPARENT,Color.TRANSPARENT));
        }
    }

    static final class Ring extends View {
        private final float portion;
        private final CalendarActivity host;
        private final String number;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);

        Ring(CalendarActivity host,int day,float portion) {
            super(host);
            this.host=host;
            this.portion=Math.min(1f,Math.max(0f,portion));
            number=Integer.toString(day);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override protected void onDraw(Canvas c) {
            float x=getWidth()/2f, y=getHeight()/2f, r=Math.min(host.d(15),x*.56f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(host.d(2.4f));
            p.setColor(host.dark()?0xff505064:0xffdbdbe6);
            c.drawCircle(x,y,r,p);
            int tint=tint(host);
            p.setColor(tint);
            if(portion>0)c.drawArc(x-r,y-r,x+r,y+r,-90,360f*portion,false,p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(isSelected()?tint:host.ink());
            p.setTextSize(Math.min(r*.96f,host.d(13)));
            c.drawText(number,x,y-(p.ascent()+p.descent())/2,p);
        }
    }
}
