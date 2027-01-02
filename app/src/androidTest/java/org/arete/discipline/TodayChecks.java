package org.arete.discipline;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Isolated emulator exercise with fabricated planner records. Never use on a personal device. */
final class TodayChecks {
    final Instrumentation t;
    final Context c;
    CalendarActivity a;
    View root;

    TodayChecks(Instrumentation t) {this.t=t;c=t.getTargetContext();}

    private <T> T main(Callable<T> request) throws Exception {
        FutureTask<T> task=new FutureTask<>(request);
        t.runOnMainSync(task);
        return task.get();
    }

    private static void check(boolean test,String note) {
        if(!test)throw new AssertionError(note);
    }

    private static View control(View v,String value) {
        if(value.contentEquals(String.valueOf(v.getContentDescription()))||value.equals(v.getTag())
            ||v instanceof TextView label&&value.contentEquals(label.getText()))return v;
        if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++) {
            View match=control(group.getChildAt(i),value);
            if(match!=null)return match;
        }
        return null;
    }

    private void press(String name) throws Exception {
        check(main(()->{
            View v=control(root,name);
            return v!=null&&v.performClick();
        }),"tap "+name);
    }

    private android.view.accessibility.AccessibilityNodeInfo find(String text) {
        android.view.accessibility.AccessibilityNodeInfo window=t.getUiAutomation().getRootInActiveWindow();
        if(window!=null)for(android.view.accessibility.AccessibilityNodeInfo item:window.findAccessibilityNodeInfosByText(text))
            if(item.getText()!=null&&item.getText().toString().contains(text))return item;
        return null;
    }

    private void expect(String text) {
        for(int i=0;i<40;i++) {
            if(find(text)!=null)return;
            SystemClock.sleep(150);
        }
        throw new AssertionError("Missing "+text);
    }

    private void screen(String name) throws Exception {
        SystemClock.sleep(700);
        Bitmap picture=t.getUiAutomation().takeScreenshot();
        check(picture!=null,"screenshot "+name);
        try(FileOutputStream out=c.openFileOutput("qa-"+name+".png",Context.MODE_PRIVATE)) {
            picture.compress(Bitmap.CompressFormat.PNG,100,out);
        }
        picture.recycle();
    }

    private void open() throws Exception {
        a=(CalendarActivity)t.startActivitySync(new Intent(c,CalendarActivity.class)
            .setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        root=main(()->a.getWindow().getDecorView());
        SystemClock.sleep(940);
        check(main(()->control(root,"today-sky")!=null&&control(root,"timeline-now")!=null),"landing and live rail");
        check(main(()->((ViewGroup)control(root,"recent-progress")).getChildCount()==7),"seven dates");
    }

    private View popupControl(String label) {
        for(View window:android.view.inspector.WindowInspector.getGlobalWindowViews()) {
            if(window==root||!window.hasWindowFocus())continue;
            View v=control(window,label);
            if(v!=null)return v;
        }
        return null;
    }

    private void popup(String label) throws Exception {
        for(int i=0;i<30;i++) {
            if(main(()->{
                View v=popupControl(label);
                while(v!=null&&!v.isClickable())v=v.getParent() instanceof View p?p:null;
                return v!=null&&v.performClick();
            })) {
                SystemClock.sleep(380);
                return;
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Missing popup action "+label);
    }

    private void checkDraft(CalendarStore calendar) throws Exception {
        String title="A quiet walk by the sea";
        press("Add");
        popup("Task");
        main(()->{((android.widget.EditText)popupControl("planner-title")).setText(title);return null;});
        popup("Repeat reminder · Off");
        popup("Every 20 minutes");
        t.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        SystemClock.sleep(650);
        check(calendar.search(title).isEmpty()&&PlannerDraft.pending(c).stream()
            .anyMatch(d->title.equals(d.entry.title)&&d.interval==20),"Back saves a draft only");
        press("Add");
        popup("Resume "+title);
        check(main(()->popupControl("Repeat reminder · Every 20 minutes")!=null),"interval restored");
        popup("Add task");
        check(PlannerDraft.pending(c).stream().noneMatch(d->title.equals(d.entry.title)),"saved draft gone");
        CalendarStore.Entry added=calendar.search(title).get(0);
        check(calendar.repeatReminder(added.id)==20&&calendar.nextRepeatReminder(added.id)>System.currentTimeMillis(),
            "saved repeat scheduled");
        if(AlarmOptions.exact(c)&&AlarmOptions.notifications(c)) {
            check(main(()->control(root,"View reminder")!=null),"View reminder available");
            screen("reminder");
            press("Undo");
            check(calendar.repeatReminder(added.id)==0&&calendar.find(added.id)!=null,"undo only removes reminder");
        }
        calendar.remove(added.id);
    }

    void run(boolean healthFixture) throws Exception {
        AuraMemoryDeviceChecks.run(c);
        SharedPreferences memory=c.getSharedPreferences("arete_aura_memory",0);
        java.util.Map<String,?> savedMemory=memory.getAll();
        Store before=new Store(c);
        SharedPreferences look=c.getSharedPreferences("arete_appearance",0);
        SharedPreferences profile=LifeConnections.preferences(c);
        int previous=look.getInt("mode",-1);
        String oldName=profile.getString("displayName",null);
        LocalDate today=LocalDate.now();
        try {
            memory.edit().clear().commit();
            look.edit().putInt("mode",1).commit();
            profile.edit().putString("displayName","Alex").commit();
            Store data=new Store(c);
            data.data=Store.fresh();
            data.get("habits").put(Store.obj("name","Evening walk","id","walk","start",today.minusDays(6).toString()));
            data.get("habits").put(Store.obj("name","Read","id","read","start",today.minusDays(6).toString()));
            for(int i:new int[]{0,1,2,4,5,6})data.toggle("read",today.minusDays(i).toString());
            for(int i:new int[]{1,4,6})data.toggle("walk",today.minusDays(i).toString());
            data.save();
            CalendarStore calendar=new CalendarStore(c);
            CalendarStore.Entry task=calendar.save(new CalendarStore.Entry(null,"Sketch the next chapter",today,null,null,"",false,false));
            calendar.save(new CalendarStore.Entry(null,"Catch up with Sam",today,LocalTime.of(18,30),LocalTime.of(19,0),"",true,false));
            calendar.save(new CalendarStore.Entry(null,"Dinner with friends",today,LocalTime.of(19,45),LocalTime.of(20,30),"",true,false));
            memory.edit().putInt(AuraMemory.key('M',today.minusDays(1).toEpochDay(),task.id),1)
                .putInt(AuraMemory.key('M',today.minusDays(2).toEpochDay(),task.id),1).commit();
            open();
            check(main(()->control(root,"aura-suggestion")!=null),"Aura notices repeated rescheduling");
            screen("today");
            press("routine-action");
            expect("Review new time");
            t.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            SystemClock.sleep(520);
            check(calendar.find(task.id).start==null,"Aura waits for confirmation");
            press("Review Aura memory");
            expect("Pause learning");
            screen("memory");
            t.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            SystemClock.sleep(520);
            press("routine-skip");
            check(main(()->control(root,"aura-suggestion")==null),"skip suppresses suggestion");
            screen("dashboard");
            press("today-daily-brief");
            expect("In short");
            expect("Listen to Aura");
            check(find("Pause")==null&&find("Speaking on your phone")==null,"silent on open");
            screen("brief");
            check(main(()->!a.hasWindowFocus()),"daily brief opens");
            if("org.arete.qa.silenttts".equals(android.provider.Settings.Secure.getString(c.getContentResolver(),"tts_default_synth"))) {
                check(find("Listen to Aura").performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"manual start");
                expect("Speaking on your phone");
                check(find("Pause").performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"pause");
                expect("Resume");
                screen("paused");
                check(find("Resume").performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"resume");
                expect("Speaking on your phone");
                if(healthFixture) {
                    expect("7h 42m");
                    expect("6,432");
                    expect("1,112 more");
                    check(find("Pause").performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"pause for reading");
                    expect("Resume");
                }
            }
            android.view.accessibility.AccessibilityNodeInfo reader=find("In short");
            while(reader!=null&&!reader.isScrollable())reader=reader.getParent();
            if(reader!=null) {
                for(int i=0;i<4;i++) {
                    if(!reader.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))break;
                    SystemClock.sleep(400);
                    if(!reader.refresh())break;
                }
            }
            screen("averages");
            expect("Previous 7 days");
            expect("Avg. sleep");
            expect("Avg. steps");
            if(healthFixture) {
                expect("7h · 7 of 7 nights");
                expect("5,600 · 7 of 7 days");
                expect("8 of 12 checked off");
            }
            t.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            SystemClock.sleep(520);
            check(main(()->a.hasWindowFocus()),"dismiss brief");
            main(()->((ViewGroup)control(root,"recent-progress")).getChildAt(5).performClick());
            expect("Listen to Aura");
            expect("Looking back");
            screen("history");
            if(healthFixture)expect("5,320");
            t.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            SystemClock.sleep(550);
            for(String label:new String[]{"Plan","You","Today","Plan","Today"}) {
                press(label);
                SystemClock.sleep(146);
            }
            SystemClock.sleep(620);
            check(main(()->control(root,"today-sky")!=null&&control(root,"today-sky").isShown()),"return from rapid navigation");
            if(DayTheme.current()==DayTheme.DAY||DayTheme.current()==DayTheme.MORNING) {
                press("Done");
                check(calendar.find(task.id).done,"focus completed");
                press("Undo");
                check(!calendar.find(task.id).done,"undo");
            }
            press("Check in Evening walk");
            check(new Store(c).done("walk",today.toString()),"dashboard habit check-in");
            if(DayTheme.current()==DayTheme.DAY||DayTheme.current()==DayTheme.MORNING) {
                press("Done");
                check(main(()->control(root,"A day well lived.")!=null),"completed day");
                screen("success");
                press("Undo");
            }
            if(android.os.Build.VERSION.SDK_INT>=29)checkDraft(calendar);
            press("Plan");
            SystemClock.sleep(500);
            main(()->((View)control(root,"Important").getParent()).performClick());
            SystemClock.sleep(480);
            check(main(()->control(root,"mist-empty-important")!=null),"important empty state");
            screen("empty");
            t.runOnMainSync(a::finish);
            SystemClock.sleep(530);
            look.edit().putInt("mode",2).commit();
            open();
            screen("dark");
            press("today-daily-brief");
            expect("Listen to Aura");
            expect("In short");
            screen("dark-brief");
        } finally {
            if(a!=null)t.runOnMainSync(a::finish);
            if(previous==-1)look.edit().remove("mode").commit();else look.edit().putInt("mode",previous).commit();
            profile.edit().putString("displayName",oldName).commit();
            before.save();
            SharedPreferences.Editor restore=memory.edit().clear();
            savedMemory.forEach((k,v)->{
                if(v instanceof Boolean b)restore.putBoolean(k,b);
                else if(v instanceof Integer i)restore.putInt(k,i);
                else if(v instanceof Long l)restore.putLong(k,l);
                else if(v instanceof String s)restore.putString(k,s);
            });
            restore.commit();
        }
    }
}