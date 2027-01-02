package org.arete.discipline;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** A short window onto today's schedule, re-evaluated on the clock tick. */
final class TodayRail extends LinearLayout {
    private final CalendarActivity a;
    private final ZonedDateTime now;
    private final DateTimeFormatter clock;
    private record Row(String title, Instant start, Instant end, boolean done, boolean free, Runnable action, boolean important, ItemStyle style) {}
    private final List<Row> timed=new ArrayList<>(),allDay=new ArrayList<>();

    TodayRail(CalendarActivity a,ZonedDateTime now) {
        super(a);
        this.a=a;
        this.now=now;
        clock=DateTimeFormatter.ofPattern(android.text.format.DateFormat.is24HourFormat(a)?"HH:mm":"h:mm a",
            Locale.getDefault()).withZone(now.getZone());
        setOrientation(VERTICAL);
        setTag("today-timeline");
    }

    private Instant time(LocalTime t) {return now.toLocalDate().atTime(t).atZone(now.getZone()).toInstant();}

    void local(CalendarStore.Entry e,Runnable action) {
        if(e.start==null)allDay.add(new Row(e.title,null,null,e.done,false,action,e.important,e.style));
        else {
            Instant start=time(e.start);
            Instant end=e.end==null?start.plusSeconds((e.event?30:TimePlanning.DEFAULT_MINUTES)*60L):time(e.end);
            timed.add(new Row(e.title,start,end,e.done,false,action,e.important,e.style));
        }
    }

    void linked(DeviceCalendar.Occurrence e,Runnable action) {
        if(e.allDay)allDay.add(new Row(e.title,null,null,false,false,action,a.importantOccurrences().contains(e.key()),null));
        else timed.add(new Row(e.title,Instant.ofEpochMilli(e.beginMillis),Instant.ofEpochMilli(e.endMillis),false,false,action,a.importantOccurrences().contains(e.key()),null));
    }

    void free(TimePlanning.Slot slot,Runnable action) {
        timed.add(new Row(slot.minutes(now.getZone())+" min free",time(slot.start),time(slot.end),false,true,action,false,null));
    }

    void finish(Runnable calendar,Runnable addEvent) {
        Instant at=now.toInstant();
        timed.sort(Comparator.comparing(Row::start));
        Row past=null;
        List<Row> visible=new ArrayList<>();
        boolean ongoing=false;
        for(Row item:timed) {
            if(!item.end.isAfter(at)||item.done) {
                if(!item.start.isAfter(at))past=item;
                continue;
            }
            if(!item.start.isAfter(at))ongoing=true;
            visible.add(item);
        }
        if(past!=null&&!ongoing)visible.add(0,past);
        if(!ongoing)visible.add(past!=null?1:0,new Row("Now",at,at,false,false,calendar,false,null));
        int hidden=Math.max(0,visible.size()-4);
        visible=new ArrayList<>(visible.subList(0,Math.min(4,visible.size())));
        if(!allDay.isEmpty()&&visible.size()<4)visible.add(allDay.remove(0));
        hidden+=allDay.size();
        for(int i=0;i<visible.size();i++) {
            Row item=visible.get(i);
            boolean marker=at.equals(item.start)&&at.equals(item.end);
            boolean active=marker||item.start!=null&&!item.start.isAfter(at)&&item.end.isAfter(at)&&!item.done;
            boolean earlier=item.start!=null&&!active&&!item.end.isAfter(at);
            String title=item.title;
            Runnable action=item.action;
            if(marker&&visible.size()==1) {
                title=past==null?"Add to your day":"Add an event";
                action=addEvent;
            } else if(active&&!marker)title="Now  ·  "+title;
            if(item.done)title="✓  "+title;
            int lit=a.dark()?0xffcabdff:0xff5840ae;
            int color=active?lit:earlier?a.muted():a.ink();
            LinearLayout line=a.row();
            line.setMinimumHeight(a.d(49));
            line.setTag(active?"timeline-now":"timeline-entry");
            TextView hour=a.text(item.start==null?"All day":clock.format(item.start),13,active?lit:a.muted(),Typeface.DEFAULT);
            hour.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            hour.setSingleLine();
            hour.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            line.addView(hour,new LayoutParams(a.d(66),a.d(46)));
            line.addView(new Point(a,i>0,i<visible.size()-1,active,lit),new LayoutParams(a.d(28),-1));
            TextView text=a.text(title,16,item.free?lit:color,Typeface.create("sans-serif-medium",Typeface.NORMAL));
            a.pad(text,6,5,2,5);
            if(!marker&&item.style!=null)line.addView(ItemStyle.tile(a,item.style,28));
            line.addView(text,new LayoutParams(0,-2,1));
            if(!marker&&item.important)line.addView(a.priorityMark());
            a.click(line,action);
            if(item.free||marker&&visible.size()==1) {
                TextView arrow=a.text("↗",18,lit,Typeface.DEFAULT);
                line.addView(arrow);
            }
            a.add(this,line,0);
        }
        if(hidden>0)a.add(this,a.button("See "+hidden+" more",false,calendar),5);
    }

    private static final class Point extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean before,after,active,animate;
        private final int lit,dim;
        private final float unit;
        Point(CalendarActivity a,boolean before,boolean after,boolean active,int lit) {
            super(a);
            this.before=before;
            this.after=after;
            this.active=active;
            this.animate=a.motion()&&active;
            this.lit=lit;
            dim=a.dark()?0x44bdb5f8:0x358d82bb;
            unit=getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c) {
            float x=getWidth()*.5f,y=getHeight()*.5f;
            paint.setColor(dim);
            paint.setStrokeWidth(unit*1.5f);
            if(before)c.drawLine(x,0,x,y-7*unit,paint);
            if(after)c.drawLine(x,y+7*unit,x,getHeight(),paint);
            paint.setColor(lit);
            if(active) {
                float phase=animate?(float)Math.sin(android.os.SystemClock.uptimeMillis()*.0028):0;
                paint.setAlpha(42);
                c.drawCircle(x,y,(9+2*phase)*unit,paint);
                if(animate&&hasWindowFocus()&&isShown())postInvalidateDelayed(45);
            }
            paint.setAlpha(active?255:116);
            c.drawCircle(x,y,(active?4.5f:3)*unit,paint);
        }
        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if(focused&&animate)invalidate();
        }
    }
}