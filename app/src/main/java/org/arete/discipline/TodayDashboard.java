package org.arete.discipline;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.Consumer;

/** Today shares the background and calendar marks used by the other Mist pages. */
final class TodayDashboard extends LinearLayout {
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);

    TodayDashboard(CalendarActivity a,AuraInsights.Report report,String first,String greeting,
                   int open,Consumer<LocalDate> brief,Runnable tasks,Runnable habits) {
        super(a);
        setTag("today-sky");
        setOrientation(VERTICAL);
        TextView welcome=a.text(greeting+(first.isEmpty()?"":", "+first),32,a.ink(),MEDIUM);
        welcome.setLetterSpacing(-.048f);
        welcome.setMaxLines(2);
        welcome.setEllipsize(TextUtils.TruncateAt.END);
        welcome.setAutoSizeTextTypeUniformWithConfiguration(23,33,1,TypedValue.COMPLEX_UNIT_SP);
        if(android.os.Build.VERSION.SDK_INT>=29)
            welcome.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        if(android.os.Build.VERSION.SDK_INT>=28)welcome.setAccessibilityHeading(true);
        a.add(this,welcome,1);

        AuraInsights.Day day=report.day(report.today);
        LinearLayout counts=a.row();
        TextView work=stat(a,open>0?open+(open==1?" open task":" open tasks"):
            day.tasksDone>0?"Tasks complete":"No tasks",tasks);
        TextView routine=stat(a,day.habitsOpen>0?day.habitsOpen+(day.habitsOpen==1?" habit left":" habits left"):
            day.habitsDone>0?"Habits complete":"No habits",habits);
        counts.addView(work);
        counts.addView(a.text("  ·  ",15,a.muted(),MEDIUM));
        counts.addView(routine);
        a.add(this,counts,0);

        LinearLayout week=a.row();
        week.setBaselineAligned(false);
        week.setTag("recent-progress");
        for(AuraInsights.Day sample:report.recent) {
            boolean today=sample.date.equals(report.today);
            LinearLayout cell=a.column();
            cell.setGravity(Gravity.CENTER);
            cell.setSelected(today);
            a.pad(cell,0,6,0,6);
            cell.setBackground(a.touch(a.d(23),today?(a.dark()?0xff36324a:0xffeeebfa):
                Color.TRANSPARENT,Color.TRANSPARENT));
            TextView letter=a.text(sample.date.getDayOfWeek().getDisplayName(TextStyle.NARROW,Locale.getDefault()),
                12,today?(a.dark()?0xffc7baff:0xff5542bc):a.muted(),MEDIUM);
            letter.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            letter.setGravity(Gravity.CENTER);
            float fraction=sample.planned()==0?0f:sample.done()/(float)sample.planned();
            cell.addView(new MistWeek.Ring(a,sample.date.getDayOfMonth(),fraction),
                new LayoutParams(-1,a.d(37)));
            cell.addView(letter);
            String label=sample.date.format(DateTimeFormatter.ofPattern("EEEE, d MMM",Locale.getDefault()));
            cell.setContentDescription((today?"Today, ":"")+label+". "+(sample.planned()==0?
                "No items":sample.done()+" of "+sample.planned()+" done")+". Read brief");
            cell.setTooltipText(label);
            a.click(cell,()->brief.accept(sample.date));
            week.addView(cell,new LayoutParams(0,-2,1));
        }
        a.add(this,week,6);
        String preview;
        if(report.monday)preview="Last week and the days ahead";
        else if(day.done()>0&&open+day.habitsOpen==0)preview="You’ve finished your list for today";
        else if(day.done()>0)preview="How your day is going";
        else if(open>0)preview="Where to start with your plan";
        else preview="A look at your day with Aura";
        a.add(this,new AuraBriefButton(a,preview,()->brief.accept(report.today)),15);
    }

    private static TextView stat(CalendarActivity a,String title,Runnable action) {
        TextView v=a.text(title,15,a.dark()?0xffd7d6e8:0xff4e4d61,Typeface.DEFAULT);
        v.setMinHeight(a.d(37));
        v.setPaddingRelative(0,0,a.d(2),0);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setMaxWidth(a.d((a.getResources().getConfiguration().screenWidthDp-72)/2f));
        v.setMaxLines(2);
        v.setEllipsize(TextUtils.TruncateAt.END);
        a.click(v,action);
        return v;
    }
}