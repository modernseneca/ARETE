package org.arete.discipline;

import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/** Date-specific, foreground-only briefing. Narration and the health analysis stay on the phone. */
final class AuraDailyBrief {
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final CalendarActivity a;
    private final LifeConnections connections;
    private final LocalDate selected,today=LocalDate.now();
    private int meetings;
    private String schedule="";
    private final ExecutorService executor;
    private final Dialog dialog;
    private EveningReview voice;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable deadline=this::finishGuidance;
    private final Runnable readTimeout=this::failedRead;
    private ScrollView scroll;
    private TextView loading;
    private int generation;
    private LinearLayout body;
    private TextView listen,status;
    private AuraInsights.Report data;
    private Future<?> coaching;
    private String script="",choice="";
    private boolean scheduleRead,calendarFailed,deadlinePassed,ready,paused,closed;

    AuraDailyBrief(CalendarActivity a,LifeConnections connections,LocalDate selected,
                   ExecutorService executor) {
        this.a=a;
        this.selected=selected;
        this.connections=connections;
        this.executor=executor;
        dialog=new Dialog(a);
    }

    boolean visible() {return !closed&&dialog.isShowing();}
    void dismiss() {release();if(dialog.isShowing())dialog.dismiss();}
    private void release() {
        if(closed)return;
        closed=true;
        main.removeCallbacksAndMessages(null);
        if(coaching!=null)coaching.cancel(true);
        if(voice!=null)voice.close();
        a.briefClosed(this);
    }

    void show() {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOnDismissListener(d->release());
        LinearLayout surface=a.column();
        surface.setTag("aura-daily-panel");
        a.pad(surface,20,13,20,17);
        surface.setBackground(fill(a.dark()?0xff201f2b:0xfffcfbff,27));
        LinearLayout header=a.row();
        header.addView(new AuraHorizon(a),new LinearLayout.LayoutParams(a.d(39),a.d(39)));
        LinearLayout heading=a.column();
        a.pad(heading,10,0,4,0);
        a.add(heading,a.text("Daily brief",18,a.ink(),MEDIUM),0);
        String date=selected.format(DateTimeFormatter.ofPattern("EEEE, d MMMM",Locale.getDefault()));
        a.add(heading,a.text(date,13,a.muted(),Typeface.DEFAULT),1);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(a.iconControl("close","Close daily brief",this::dismiss),new LinearLayout.LayoutParams(a.d(48),a.d(48)));
        a.add(surface,header,0);
        divider(surface,11);
        scroll=new ScrollView(a);
        scroll.setTag("brief-scroll");
        scroll.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        body=a.column();
        a.pad(body,1,17,5,16);
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        surface.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        status=a.text("",12,a.muted(),MEDIUM);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.add(surface,status,5);
        listen=a.button("Listen to Aura",true,this::toggleVoice);
        listen.setTag("brief-play");
        listen.setEnabled(false);
        listen.setAlpha(.5f);
        listen.setMinHeight(a.d(50));
        a.add(surface,listen,10);
        dialog.setContentView(surface);
        Window w=dialog.getWindow();
        w.setWindowAnimations(0);
        w.setBackgroundDrawableResource(android.R.color.transparent);
        w.setGravity(Gravity.CENTER);
        w.setDimAmount(.34f);
        int width=Math.min(444,a.getResources().getConfiguration().screenWidthDp-26);
        int height=Math.min(a.d(790),(int)(a.getResources().getDisplayMetrics().heightPixels*.84f));
        w.setLayout(a.d(width),height);
        dialog.show();
        if(a.motion()) {
            surface.setAlpha(.25f);
            surface.animate().alpha(1).setDuration(145).start();
        }
        beginRead();
    }

    private void beginRead() {
        if(!visible())return;
        int ticket=++generation;
        ready=paused=scheduleRead=calendarFailed=deadlinePassed=false;
        if(voice!=null){voice.close();voice=null;}
        if(coaching!=null){coaching.cancel(true);coaching=null;}
        data=null;
        meetings=0;
        script=schedule=choice="";
        status.setVisibility(View.GONE);
        listen.setText(R.string.aura_listen);
        listen.setEnabled(false);
        listen.setAlpha(.5f);
        listen.setVisibility(View.VISIBLE);
        scroll.scrollTo(0,0);
        body.removeAllViews();
        loading=a.text("Looking over your day…",16,a.muted(),MEDIUM);
        loading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.add(body,loading,4);
        // Static placeholders keep the wait calm, including with reduced motion enabled.
        for(float fraction:new float[]{.95f,.86f,.6f}) {
            LinearLayout line=a.row();
            line.setWeightSum(1f);
            View mark=new View(a);
            mark.setBackground(fill(a.dark()?0x17ffffff:0x102f274b,5));
            line.addView(mark,new LinearLayout.LayoutParams(0,a.d(10),fraction));
            a.add(body,line,13);
        }
        main.postDelayed(deadline,2500);
        main.postDelayed(readTimeout,8000);
        AuraInsights.read(a,today,selected,report->{
            if(!visible()||ticket!=generation||ready)return;
            data=report;
            continueRead(ticket);
        });
        connections.planningEvents(selected,selected,ZoneId.systemDefault(),linked->{
            if(!visible()||ticket!=generation||ready||scheduleRead)return;
            readSchedule(linked);
            continueRead(ticket);
        });
    }

    private void continueRead(int ticket) {
        if(data==null) {
            loading.setText(R.string.aura_check_plan);
        } else if(data.plannerFailed) {
            failedRead();
        } else if(!scheduleRead) {
            loading.setText(R.string.aura_check_calendar);
        } else if(!deadlinePassed&&!calendarFailed&&selected.equals(today)&&onlineEnabled()) {
            loading.setText(R.string.aura_prepare_advice);
            requestGuidance(ticket);
        } else present();
    }

    // Fall back to local guidance without cutting off Health Connect's separate read.
    private void finishGuidance() {
        if(!visible()||ready)return;
        deadlinePassed=true;
        if(!scheduleRead)readSchedule(null);
        if(data!=null)present();
    }

    private void failedRead() {
        if(!visible()||ready)return;
        ready=true;
        main.removeCallbacks(deadline);
        main.removeCallbacks(readTimeout);
        body.removeAllViews();
        paragraph("I couldn’t read your plan this time.",0);
        a.add(body,a.button("Retry brief",false,this::beginRead),14);
        listen.setVisibility(View.GONE);
    }

    private void readSchedule(java.util.List<DeviceCalendar.Occurrence> linked) {
        scheduleRead=true;
        calendarFailed=linked==null;
        boolean current=selected.equals(today);
        LocalTime now=LocalTime.now(), upcoming=null;
        String title="";
        try {
            for(CalendarStore.Entry item:new CalendarStore(a).on(selected)) {
                if(!item.event)continue;
                meetings++;
                if(current&&item.start!=null&&item.start.isAfter(now)&&(upcoming==null||item.start.isBefore(upcoming))) {
                    upcoming=item.start;
                    title=item.title;
                }
            }
        } catch(RuntimeException unavailable) {
            calendarFailed=true;
            schedule="I couldn’t check your calendar this time.";
            return;
        }
        if(linked!=null)for(DeviceCalendar.Occurrence item:linked) {
            meetings++;
            if(current&&!item.allDay&&item.startDate.equals(selected)&&item.start!=null&&item.start.isAfter(now)
                &&(upcoming==null||item.start.isBefore(upcoming))) {
                upcoming=item.start;
                title=item.title;
            }
        }
        if(meetings>0) {
            schedule=(current?"You have ":"You had ")+meetings+(meetings==1?" event":" events")+" on your calendar";
            if(upcoming!=null) {
                String name=title==null?"":title.trim().replaceAll("\\s+"," ");
                if(name.length()>56)name=name.substring(0,53).trim()+"…";
                schedule+=(name.isEmpty()?". Your next one is":". Next is “"+name+"”")+" at "+
                    upcoming.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.is24HourFormat(a)?"HH:mm":"h:mm a",Locale.ENGLISH));
            }
            schedule+=".";
        }
        if(linked==null)schedule=(schedule+" I couldn’t check your linked calendars.").trim();
    }

    private void requestGuidance(int ticket) {
        AuraInsights.Day d=data.day(today);
        // Only a planner strategy code comes back. Names, health and history never enter this prompt.
        String request="Pick a coaching approach for my "+DailyReviewData.Period.at(java.time.ZonedDateTime.now()).title+
            " with "+meetings+" calendar events, "+d.tasksOpen+" open tasks due today and "+d.habitsOpen+
            " remaining habits. Reply with a single letter. A focus on a task, B pair a habit with a routine, "+
            "C take a break between events, D make space for tomorrow. No draft.";
        ZoneId zone=ZoneId.systemDefault();
        coaching=executor.submit(()->{
            String answer="";
            try {answer=CalendarAi.ask(a,request,today,zone).trim().toUpperCase(Locale.ROOT);}
            catch(IOException|RuntimeException ignored) {}
            String strategy=answer.matches("[ABCD][.]?")?answer.substring(0,1):"";
            main.post(()->{
                if(!visible()||ticket!=generation||ready)return;
                if(onlineEnabled())choice=strategy;
                present();
            });
        });
    }

    private boolean onlineEnabled() {
        return a.getSharedPreferences("arete_ai_brief",0).getBoolean("automatic",true)&&CalendarAi.configured(a);
    }

    private void present() {
        if(ready||!visible()||data==null)return;
        ready=true;
        main.removeCallbacks(deadline);
        main.removeCallbacks(readTimeout);
        if(coaching!=null&&!coaching.isDone())coaching.cancel(true);
        AuraInsights.Brief b=data.brief(selected);
        body.removeAllViews();
        boolean current=today.equals(selected);
        DailyReviewData.Period period=DailyReviewData.Period.at(java.time.ZonedDateTime.now());
        String name=connections.name().trim();
        String greeting=current?period.greeting+(name.isEmpty()?"":", "+name.split("\\s+")[0])+".":"Looking back";
        TextView title=a.text(greeting,24,a.ink(),MEDIUM);
        title.setLetterSpacing(-.038f);
        a.add(body,title,0);
        String note=b.message;
        if(current&&HealthTilesData.granted(a,HealthTilesData.READ_EXERCISE)) {
            Long minutes=connections.health().exerciseMinutes;
            if(minutes!=null&&minutes>0) {
                String training="You’ve logged "+minutes+(minutes==1?" minute":" minutes")+" of exercise.";
                note=data.day(selected).sleepMinutes==null&&data.day(selected).steps==null?
                    training+"\n\n"+note:note.replace("\n\n"," "+training+"\n\n");
            }
        }
        for(String part:note.split("\n\n"))paragraph(part,10);
        if(!schedule.isEmpty())paragraph(schedule,10);
        if(calendarFailed) {
            if(connections.calendarNeedsAccess())
                a.add(body,a.button("Reconnect calendar",false,()->{dismiss();connections.connectCalendar();}),12);
            else a.add(body,a.button("Retry calendar",false,this::beginRead),12);
        }
        String advice=b.coaching(data,selected,choice,meetings,period==DailyReviewData.Period.EVENING);
        subheading(body,"In short",17);
        paragraph(b.takeaway,4);

        LinearLayout guide=a.column();
        guide.setBackground(fill(a.dark()?0xff302c43:0xffefecfc,17));
        a.pad(guide,14,13,14,14);
        subheading(guide,"Aura’s advice",0);
        a.add(guide,copy(advice),5);
        a.add(body,guide,15);
        divider(body,19);
        subheading(body,"Previous 7 days",17);
        a.add(body,a.text(b.range,13,a.muted(),Typeface.DEFAULT),2);
        metric("Avg. sleep",reading(b.sleep));
        metric("Avg. steps",reading(b.steps));
        metric("Habits",b.habits);
        metric("Tasks",b.tasks);
        AuraInsights.Day day=data.day(selected);
        boolean missingSleep=data.sleepConnected&&((!data.nightInProgress&&day.sleepMinutes==null)||b.sleep.startsWith("No readings"));
        boolean missingSteps=data.stepsConnected&&(day.steps==null||b.steps.startsWith("No readings"));
        if(data.healthFailed||missingSleep||missingSteps) {
            if(data.healthFailed)paragraph("Some readings were unavailable.",12);
            a.add(body,a.button("Retry readings",false,this::beginRead),12);
        }
        if((!data.stepsConnected||!data.sleepConnected)&&connections.healthAvailable()) {
            String label=data.healthUnavailable?"Connect steps and sleep":data.stepsConnected?"Connect sleep":"Connect steps";
            a.add(body,a.button(label,false,()->{dismiss();connections.connectHealth();}),14);
        }
        script=(greeting+" "+note+" "+schedule+" In short, "+b.takeaway+" "+advice+
            " Over the previous seven days. "+spoken("Average sleep",b.sleep)+spoken("Average steps",b.steps)+
            " Habits. "+b.habits+". Tasks. "+b.tasks+".")
            .replace(" · ",", ").replaceAll("(\\d+)h\\b","$1 hours").replaceAll("(\\d+)m\\b","$1 minutes")
            .replaceAll("\\b1 hours\\b","1 hour").replaceAll("\\b1 minutes\\b","1 minute")
            .replaceAll("\\s+"," ").trim();
        listen.setAlpha(1);
        listen.setEnabled(true);
    }

    private String reading(String value) {
        if(!value.isEmpty())return value;
        return data.healthFailed?"Unavailable":"Not connected";
    }

    private String spoken(String label,String value) {
        return value.isEmpty()?"":label+", "+value+". ";
    }

    private GradientDrawable fill(int color,int radius) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(a.d(radius));
        return shape;
    }

    private void divider(LinearLayout parent,int margin) {
        View line=new View(a);
        line.setBackgroundColor(a.dark()?0x22ffffff:0x170d0b25);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,Math.max(1,a.d(.7f)));
        p.topMargin=a.d(margin);
        parent.addView(line,p);
    }

    private void metric(String label,String value) {
        LinearLayout row=a.row();
        TextView title=a.text(label,14,a.muted(),Typeface.DEFAULT);
        row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView number=a.text(value,14,a.ink(),MEDIUM);
        number.setGravity(Gravity.END);
        android.content.res.Configuration config=a.getResources().getConfiguration();
        if(config.screenWidthDp/config.fontScale<305) {
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.START);
            title.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            number.setGravity(Gravity.START);
            a.add(row,number,3);
        } else row.addView(number,new LinearLayout.LayoutParams(0,-2,2f));
        a.add(body,row,12);
    }

    private void subheading(LinearLayout parent,String value,int margin) {
        TextView heading=a.text(value,17,a.ink(),MEDIUM);
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        a.add(parent,heading,margin);
    }

    private TextView copy(String value) {
        TextView text=a.text(value,15,a.ink(),Typeface.DEFAULT);
        text.setLineSpacing(a.d(3),1f);
        return text;
    }

    private void paragraph(String value,int margin) {
        a.add(body,copy(value),margin);
    }

    private void toggleVoice() {
        if(!ready||!visible()||script.isEmpty())return;
        if(voice==null) {
            int ticket=generation;
            voice=new EveningReview(a,(state,message)->{
                if(ticket==generation&&ready)voiceChanged(state,message);
            });
        }
        if(voice.active()) {
            paused=true;
            voice.pauseBriefing();
            voice.stop();
        } else {
            paused=false;
            voice.listenLocal(script,EveningReviewActivity.preferredVoice(a),voice.canResume());
        }
    }

    private void voiceChanged(EveningReview.Playback state,String message) {
        if(!visible())return;
        status.setVisibility(View.VISIBLE);
        boolean fail=state==EveningReview.Playback.UNAVAILABLE||state==EveningReview.Playback.ERROR;
        listen.setText(state.active()?"Pause":paused?"Resume":fail?"Retry":"Replay");
        status.setText(fail?message:state==EveningReview.Playback.PREPARING?"Preparing voice…":
            state==EveningReview.Playback.SPEAKING?"Speaking on your phone":paused?"Paused":"Brief complete");
    }
}