package org.arete.discipline;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Plan's first actions and the transient, reversible feedback above the navigation dock. */
final class MistFeedback {
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final String BANNER="mist-feedback";

    private MistFeedback() {}

    static void empty(CalendarActivity a,LinearLayout panel,String kind,Runnable action) {
        empty(a,panel,kind,null,action);
    }

    static void empty(CalendarActivity a,LinearLayout panel,String kind,String actionLabel,Runnable action) {
        String title,detail,label;
        switch(kind) {
            case "important" -> {
                title="What deserves your attention?";
                detail="Mark a task or event as important to keep it here.";
                label="Choose a priority";
            }
            case "habits" -> {
                title="Great days start with small rituals";
                detail="Choose something you’d like to make part of your day.";
                label="Create a habit";
            }
            case "meetings" -> {
                title="No meetings showing";
                detail="Set a time to catch up with someone.";
                label="Add a meeting";
            }
            case "calendar" -> {
                title="No events showing";
                detail="Add an event here or connect a calendar in Settings.";
                label="Add an event";
            }
            default -> {
                title="A little room to plan";
                detail="What’s one thing you’d like to get done?";
                label="Add a task";
            }
        }
        LinearLayout card=a.column();
        card.setBackground(surface(a,false));
        a.pad(card,15,15,15,13);
        card.setTag("mist-empty-"+kind);
        LinearLayout intro=a.row();
        intro.addView(new Sketch(a,kind),new LinearLayout.LayoutParams(a.d(54),a.d(54)));
        LinearLayout copy=a.column();
        a.pad(copy,12,0,0,0);
        TextView heading=a.text(title,17,a.ink(),MEDIUM);
        heading.setLetterSpacing(-.025f);
        a.add(copy,heading,0);
        a.add(copy,a.text(detail,14,a.muted(),Typeface.DEFAULT),5);
        intro.addView(copy,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        a.add(card,intro,0);
        TextView next=a.button(actionLabel==null?label:actionLabel,true,action);
        next.setMinHeight(a.d(48));
        a.add(card,next,13);
        a.add(panel,card,7);
    }

    static void haptic(CalendarActivity a) {
        if(a.motion())a.getWindow().getDecorView().performHapticFeedback(
            Build.VERSION.SDK_INT>=30?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.VIRTUAL_KEY);
    }

    static void completed(CalendarActivity a,FrameLayout host,boolean allDone,Runnable undo) {
        if(allDone&&finishedDay(a,host,undo))return;
        success(a,host,allDone?"All tasks done":"Task completed",undo);
    }

    static void habit(CalendarActivity a,FrameLayout host,LocalDate date,Runnable undo) {
        if(date.equals(LocalDate.now())) {
            if(!finishedDay(a,host,undo))success(a,host,"Habit checked off",undo);
        } else {
            success(a,host,"Checked in for "+date.format(DateTimeFormatter.ofPattern("d MMM",Locale.getDefault())),undo);
        }
    }

    private static boolean finishedDay(CalendarActivity a,FrameLayout host,Runnable undo) {
        LocalDate today=LocalDate.now();
        AuraInsights.Report report=AuraInsights.local(a,today);
        AuraInsights.Day day=report.day(today);
        if(day.done()==0||report.overdue>0||day.tasksOpen>0||day.habitsOpen>0)return false;
        String total=day.tasksDone==0?"":day.tasksDone+(day.tasksDone==1?" task":" tasks");
        if(day.habitsDone>0)total+=(total.isEmpty()?"":" and ")+day.habitsDone+(day.habitsDone==1?" habit":" habits");
        show(a,host,"day","A day well lived.",total+" completed today.",null,undo);
        return true;
    }

    static void success(CalendarActivity a,FrameLayout host,String message,Runnable undo) {
        show(a,host,"check",message,"",null,undo);
    }

    /** Read the saved queue, including snoozes. Never infer a time from now + interval. */
    static void reminder(CalendarActivity a,FrameLayout host,CalendarStore.Entry saved,Runnable view,Runnable undo) {
        if(saved==null)return;
        CalendarStore store=new CalendarStore(a);
        int minutes=store.repeatReminder(saved.id);
        LocalTime manual=store.reminder(saved.id);
        boolean explicit=minutes>0||manual!=null;
        JSONObject task=minutes>0?new Store(a).find("tasks",saved.id):null;
        long anchor=task==null?0:task.optLong(RepeatReminder.ANCHOR);
        String key=(saved.event?"e-":"t-")+saved.id;
        JSONArray alarms=ReminderScheduler.read(a);
        long now=System.currentTimeMillis(),target=0;
        String kind="";
        for(int i=0;i<alarms.length();i++) {
            JSONObject alarm=alarms.optJSONObject(i);
            if(alarm==null||!alarm.optBoolean("alarm"))continue;
            long next=alarm.optLong("next");
            if(next<=now||(target>0&&next>=target))continue;
            String id=alarm.optString("id");
            if(explicit) {
                if(!id.equals(key)||alarm.optInt(RepeatReminder.MINUTES)!=minutes)continue;
                if(minutes>0&&(anchor<=0||alarm.optLong("at")!=anchor))continue;
                if(manual!=null&&alarm.optLong("at")!=saved.date.atTime(manual).atZone(ZoneId.systemDefault())
                    .toInstant().toEpochMilli())continue;
                kind=minutes>0?"Next reminder":"Reminder";
            } else if(id.equals("s"+key))kind="Start alert";
            else if(id.equals("z"+key))kind="End alert";
            else continue;
            target=next;
        }
        boolean enabled=AlarmOptions.notifications(a)&&AlarmOptions.channelEnabled(a,ReminderScheduler.alertChannelId(a));
        String title=target>0&&enabled?"Reminder scheduled":saved.event?"Event saved":"Task saved";
        String detail;
        if(!enabled)detail="Notifications are off. Check alert settings.";
        else if(target==0)detail="No upcoming alert found. Check the reminder time.";
        else {
            ZonedDateTime time=Instant.ofEpochMilli(target).atZone(ZoneId.systemDefault());
            LocalDate today=LocalDate.now();
            String date=time.toLocalDate().equals(today)?"":time.toLocalDate().equals(today.plusDays(1))?"tomorrow ":
                time.format(DateTimeFormatter.ofPattern(time.getYear()==today.getYear()?"d MMM ":"d MMM yyyy ",Locale.getDefault()));
            boolean seconds=time.getSecond()!=0&&target-now<120_000L;
            String pattern=android.text.format.DateFormat.is24HourFormat(a)?
                (seconds?"HH:mm:ss":"HH:mm"):(seconds?"h:mm:ss a":"h:mm a");
            detail=kind+" "+date+"at "+time.format(DateTimeFormatter.ofPattern(pattern,Locale.getDefault()));
            if(minutes>0)detail+="\nEvery "+minutes+(minutes==1?" minute":" minutes")+" until done or stopped";
            if(!AlarmOptions.exact(a))detail+="\nAndroid may delay this alert.";
        }
        show(a,host,"bell",title,saved.title+"\n"+detail,view,undo);
    }

    static void clear(FrameLayout host) {
        View previous=host.findViewWithTag(BANNER);
        if(previous!=null)host.removeView(previous);
    }

    private static GradientDrawable surface(CalendarActivity a,boolean raised) {
        int[] stops=a.dark()?new int[]{0xff302e45,0xff242431}:new int[]{0xffeeebff,0xfff8f8fc};
        if(raised)stops=a.dark()?new int[]{0xff37344b,0xff292a38}:new int[]{0xfff3f1ff,0xffffffff};
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,stops);
        bg.setCornerRadius(a.d(22));
        if(raised)bg.setStroke(Math.max(1,a.d(.75f)),a.dark()?0xff504c66:0xffdedbee);
        return bg;
    }

    private static void show(CalendarActivity a,FrameLayout host,String kind,String title,String detail,
                             Runnable view,Runnable undo) {
        if(a.isFinishing()||a.isDestroyed())return;
        clear(host);
        haptic(a);
        LinearLayout card=a.column();
        card.setTag(BANNER);
        card.setBackground(surface(a,true));
        card.setElevation(a.d(7));
        card.setClickable(true);
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        a.pad(card,13,9,12,9);
        LinearLayout row=a.row();
        Sketch icon=new Sketch(a,kind);
        row.addView(icon,new LinearLayout.LayoutParams(a.d(38),a.d(38)));
        LinearLayout copy=a.column();
        a.pad(copy,9,4,5,4);
        copy.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        copy.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.add(copy,a.text(title,kind.equals("day")?17:15,a.ink(),MEDIUM),0);
        if(!detail.isEmpty()) {
            TextView text=a.text(detail,14,a.muted(),Typeface.DEFAULT);
            text.setLineSpacing(a.d(2),1f);
            a.add(copy,text,4);
        }
        // Long titles and large type stay readable without pushing actions off screen.
        ScrollView reader=new ScrollView(a) {
            @Override protected void onMeasure(int width,int height) {
                int available=host.getHeight()-host.getPaddingTop()-host.getPaddingBottom();
                int limit=available>0?Math.max(a.d(64),Math.min(available/2,available-a.d(174))):a.d(164);
                if(MeasureSpec.getMode(height)!=MeasureSpec.UNSPECIFIED)limit=Math.min(limit,MeasureSpec.getSize(height));
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST));
            }
        };
        reader.addView(copy,new ScrollView.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        row.addView(reader,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        a.add(card,row,0);
        if(view!=null) {
            LinearLayout actions=a.row();
            TextView open=action(a,card,host,"View reminder",view,true);
            if(undo==null)a.add(actions,open,0);
            else a.pair(actions,open,action(a,card,host,"Undo",undo,false));
            a.add(card,actions,8);
        } else if(undo!=null) {
            row.addView(action(a,card,host,"Undo",undo,false),new LinearLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT));
        }
        int width=a.getResources().getConfiguration().screenWidthDp>=480?a.d(440):MATCH_PARENT;
        FrameLayout.LayoutParams bounds=new FrameLayout.LayoutParams(width,WRAP_CONTENT,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        bounds.setMargins(a.d(14),0,a.d(14),a.d(84));
        host.addView(card,bounds);
        if(a.motion()) {
            card.setAlpha(.4f);
            card.animate().alpha(1).setDuration(145).start();
            icon.drawCheck();
        }
        int timeout=view==null?(undo==null?2800:6000):9500;
        AccessibilityManager manager=a.getSystemService(AccessibilityManager.class);
        if(manager!=null&&Build.VERSION.SDK_INT>=29) {
            timeout=manager.getRecommendedTimeoutMillis(timeout,
                AccessibilityManager.FLAG_CONTENT_TEXT|AccessibilityManager.FLAG_CONTENT_CONTROLS);
        } else if(manager!=null&&manager.isTouchExplorationEnabled())timeout*=3;
        card.postDelayed(()->{
            if(card.getParent()!=host)return;
            if(a.motion())card.animate().alpha(0).setDuration(135).withEndAction(()->host.removeView(card)).start();
            else host.removeView(card);
        },timeout);
    }

    private static TextView action(CalendarActivity a,View card,FrameLayout host,String label,Runnable job,boolean primary) {
        TextView button=a.button(label,primary,()-> {
            if(card.getParent()!=host)return;
            host.removeView(card);
            job.run();
        });
        button.setMinWidth(a.d(56));
        button.setMinHeight(a.d(48));
        if(!primary) {
            button.setTextColor(a.dark()?0xffcec4ff:0xff4f39a3);
            button.setBackground(a.touch(a.d(22),Color.TRANSPARENT,Color.TRANSPARENT));
        }
        return button;
    }

    /** Each drawing shares the same stroke, a 48-unit grid and one Mist accent. */
    private static final class Sketch extends View {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        private final String subject;
        private final int tint,haze;
        private long started;

        Sketch(CalendarActivity a,String subject) {
            super(a);
            this.subject=subject;
            tint=a.dark()?0xffc7bbff:0xff5a44b3;
            haze=a.dark()?0xff484363:0xffded9fa;
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeWidth(2.25f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void drawCheck() {
            if(subject.equals("check")||subject.equals("day")) {
                started=android.os.SystemClock.uptimeMillis();
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas c) {
            float unit=Math.min(getWidth(),getHeight())/48f;
            c.save();
            c.translate((getWidth()-unit*48)/2f,(getHeight()-unit*48)/2f);
            c.scale(unit,unit);
            ink.setColor(haze);
            ink.setStyle(Paint.Style.FILL);
            c.drawCircle(24,24,22,ink);
            ink.setColor(tint);
            ink.setStyle(Paint.Style.STROKE);
            path.rewind();
            switch(subject) {
                case "important" -> {
                    path.moveTo(24,10);
                    path.lineTo(28.3f,19);
                    path.lineTo(38,20.2f);
                    path.lineTo(31,27);
                    path.lineTo(32.5f,37);
                    path.lineTo(24,32.4f);
                    path.lineTo(15.5f,37);
                    path.lineTo(17,27);
                    path.lineTo(10,20.2f);
                    path.lineTo(19.7f,19);
                    path.close();
                    c.drawPath(path,ink);
                }
                case "habits" -> {
                    path.moveTo(24,37);
                    path.lineTo(24,25);
                    path.cubicTo(24,16,28,12,37,12);
                    path.cubicTo(37,21,33,25,24,25);
                    path.moveTo(24,31);
                    path.cubicTo(16,31,11,27,11,19);
                    path.cubicTo(19,19,24,24,24,31);
                    c.drawPath(path,ink);
                    c.drawLine(17,37,31,37,ink);
                }
                case "meetings" -> {
                    c.drawCircle(20,19,5,ink);
                    c.drawArc(10,26,30,42,180,180,false,ink);
                    c.drawArc(24,14,34,24,-65,130,false,ink);
                    c.drawArc(19,26,38,42,-73,73,false,ink);
                }
                case "calendar" -> {
                    c.drawRoundRect(11,14,37,37,5,5,ink);
                    c.drawLine(11,21,37,21,ink);
                    c.drawLine(18,11,18,17,ink);
                    c.drawLine(30,11,30,17,ink);
                    c.drawLine(20,29,28,29,ink);
                    c.drawLine(24,25,24,33,ink);
                }
                case "bell" -> {
                    path.moveTo(11,32);
                    path.cubicTo(19,25,9,13,24,13);
                    path.cubicTo(39,13,29,25,37,32);
                    path.close();
                    c.drawPath(path,ink);
                    c.drawArc(20,31,28,38,27,126,false,ink);
                    c.drawLine(24,10,24,13,ink);
                }
                case "check","day" -> {
                    if(subject.equals("day")) {
                        c.drawArc(10,10,38,38,-24,292,false,ink);
                        c.drawLine(34,8,34,16,ink);
                        c.drawLine(30,12,38,12,ink);
                    } else c.drawCircle(24,24,14,ink);
                    float progress=started==0?1:Math.min(1,(android.os.SystemClock.uptimeMillis()-started)/230f);
                    float first=Math.min(1,progress*3);
                    c.drawLine(17,24,17+5*first,24+5*first,ink);
                    float second=Math.max(0,(progress*3-1)/2);
                    if(second>0)c.drawLine(22,29,22+9*second,29-10*second,ink);
                    if(progress<1)postInvalidateOnAnimation();
                }
                default -> {
                    c.drawRoundRect(12,11,36,37,5,5,ink);
                    path.moveTo(17,19);
                    path.lineTo(19,21);
                    path.lineTo(22,17);
                    c.drawPath(path,ink);
                    c.drawLine(26,19,31,19,ink);
                    c.drawCircle(19.5f,29,2,ink);
                    c.drawLine(26,29,31,29,ink);
                }
            }
            c.restore();
        }
    }
}
