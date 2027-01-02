package org.arete.discipline;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** The same cells stay attached through taps, swipes and linked-calendar callbacks. */
@android.annotation.SuppressLint("ViewConstructor") // Programmatically owned by CalendarActivity, never inflated from XML.
final class PlanGrid extends LinearLayout {
    private static final PathInterpolator EASE=new PathInterpolator(.18f,.78f,.26f,1);
    private final CalendarActivity a;
    private final Consumer<LocalDate> select;
    private final LinearLayout dates;
    private final Cell[] cells=new Cell[42];
    private final java.text.NumberFormat dayNumbers=java.text.NumberFormat.getIntegerInstance(Locale.getDefault());
    private final DateTimeFormatter description=DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL);
    private LocalDate first;
    private int count;

    PlanGrid(CalendarActivity owner,Consumer<LocalDate> select) {
        super(owner);
        a=owner;
        this.select=select;
        setOrientation(VERTICAL);
        LinearLayout weekdays=a.row();
        for(DayOfWeek day:DayOfWeek.values()) {
            TextView name=a.text(day.getDisplayName(java.time.format.TextStyle.SHORT,Locale.getDefault()),
                11,a.muted(),Typeface.create("sans-serif-medium",Typeface.NORMAL));
            name.setGravity(Gravity.CENTER);
            weekdays.addView(name,new LayoutParams(0,a.d(25),1));
        }
        a.add(this,weekdays,0);
        dates=a.column();
        a.add(this,dates,0);
    }

    void bind(LocalDate selected,boolean month,CalendarStore store,LifeConnections connections,int direction) {
        LocalDate from=(month?selected.withDayOfMonth(1):selected)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        // Equal heights keep the navigation controls fixed, including February and six-week months.
        int size=month?42:7;
        boolean paging=first!=null&&!from.equals(first)&&size==count;
        if(size!=count) {
            dates.animate().cancel();
            dates.setTranslationX(0);
            dates.setAlpha(1f);
            while(dates.getChildCount()*7<size) {
                int base=dates.getChildCount()*7;
                LinearLayout line=a.row();
                for(int j=0;j<7;j++) {
                    Cell cell=new Cell();
                    cells[base+j]=cell;
                    LayoutParams lp=new LayoutParams(0,a.d(46),1);
                    lp.setMargins(a.d(1),a.d(2),a.d(1),0);
                    line.addView(cell,lp);
                }
                a.add(dates,line,0);
            }
            for(int i=1;i<dates.getChildCount();i++)dates.getChildAt(i).setVisibility(month?VISIBLE:GONE);
        }
        first=from;
        count=size;
        LocalDate last=from.plusDays(size-1),today=LocalDate.now();
        Set<LocalDate> scheduled=new HashSet<>();
        for(CalendarStore.Entry e:store.between(from,last))scheduled.add(e.date);
        List<DeviceCalendar.Occurrence> linked=connections.gridEvents(from,last);
        ZoneId zone=ZoneId.systemDefault();
        for(int i=0;i<size;i++) {
            LocalDate day=from.plusDays(i);
            boolean busy=scheduled.contains(day);
            if(!busy)for(DeviceCalendar.Occurrence e:linked)if(e.occursOn(day,zone)){busy=true;break;}
            cells[i].bind(day,day.equals(selected),day.equals(today),day.getMonth()==selected.getMonth(),busy);
        }
        if(paging&&direction!=0) {
            dates.animate().cancel();
            dates.setTranslationX(direction*a.d(16));
            dates.setAlpha(.8f);
            settle();
        }
    }

    void drag(float dx) {
        dates.animate().cancel();
        dates.setAlpha(1f);
        float limit=a.d(24);
        dates.setTranslationX(limit*(float)Math.tanh(dx/(2*limit)));
    }

    void settle() {
        dates.animate().translationX(0).alpha(1).setDuration(195).setInterpolator(EASE).start();
    }

    private final class Cell extends LinearLayout {
        final TextView number;
        final View dot;
        LocalDate date;
        int style=-1;
        Cell() {
            super(PlanGrid.this.getContext());
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            number=a.text("",15,a.ink(),Typeface.create("sans-serif-medium",Typeface.NORMAL));
            number.setGravity(Gravity.CENTER);
            number.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(number);
            dot=new View(a);
            LayoutParams lp=new LayoutParams(a.d(4),a.d(4));
            lp.topMargin=a.d(3);
            addView(dot,lp);
            a.click(this,()->select.accept(date));
        }
        void bind(LocalDate day,boolean chosen,boolean today,boolean current,boolean busy) {
            int next=(chosen?1:0)|(today?2:0)|(current?4:0)|(busy?8:0);
            if(day.equals(date)&&style==next)return;
            if(!day.equals(date))number.setText(dayNumbers.format(day.getDayOfMonth()));
            date=day;
            setContentDescription(day.format(description)+(busy?", entries scheduled":""));
            if(next!=style) {
                style=next;
                int fg=chosen?a.onPrimary():current?a.ink():a.muted();
                setBackground(a.touch(a.d(16),chosen?a.primary():
                    today?(a.dark()?0xff354061:0xccffffff):Color.TRANSPARENT,Color.TRANSPARENT));
                setSelected(chosen);
                number.setTextColor(fg);
                dot.setBackground(a.fill(a.d(3),busy?fg:Color.TRANSPARENT,Color.TRANSPARENT));
            }
        }
    }
}
