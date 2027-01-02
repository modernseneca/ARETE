package org.arete.discipline;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.ZonedDateTime;

/** Only one suggestion is visible at a time. It never schedules anything by itself. */
final class AuraRoutine {
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);

    static void show(CalendarActivity a, LinearLayout parent, AuraMemory.Suggestion hint,
                     String action, Runnable accept, Runnable settings, Runnable skip, Runnable done, Runnable open, CalendarStore.Entry task) {
        LinearLayout note=a.column();
        note.setTag("aura-suggestion");
        note.setBackground(a.fill(a.d(23),a.dark()?0xff1f212e:0xfff3f5fb,Color.TRANSPARENT));
        a.pad(note,16,7,12,14);
        LinearLayout head=a.row();
        head.addView(MistHeader.orb(a,22),new LinearLayout.LayoutParams(a.d(23),a.d(23)));
        TextView title=a.text("Aura noticed",14,a.dark()?0xffc7c3ff:0xff5144a6,MEDIUM);
        a.pad(title,8,0,0,0);
        title.setMinimumHeight(a.d(44));
        title.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        head.setContentDescription("Why Aura suggested this. Open Aura memory");
        a.click(head,settings);
        boolean compact=a.getResources().getConfiguration().screenWidthDp<355
            ||a.getResources().getConfiguration().fontScale>1.18f;
        if(done!=null&&!compact) {
            TextView dismiss=a.button("Skip today",false,skip);
            dismiss.setTag("routine-skip");
            dismiss.setBackground(a.touch(a.d(20),Color.TRANSPARENT,Color.TRANSPARENT));
            head.addView(dismiss);
        }
        head.addView(a.iconControl("memory","Review Aura memory",settings),new LinearLayout.LayoutParams(a.d(44),a.d(44)));
        a.add(note,head,0);
        TextView name=a.text(hint.title,21,a.ink(),MEDIUM);
        name.setLetterSpacing(-.025f);
        if(open!=null)a.click(name,open);
        if(task==null)a.add(note,name,3);
        else {
            LinearLayout titleRow=a.row();
            if(task.style!=null) {
                titleRow.addView(ItemStyle.tile(a,task.style,36));
                a.pad(name,9,0,0,0);
            }
            titleRow.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            if(task.important)titleRow.addView(a.priorityMark());
            a.add(note,titleRow,3);
        }
        String reasonText=hint.message.replace("“"+hint.title+"”",hint.habit?"this habit":"this task");
        TextView reason=a.text(reasonText,15,a.muted(),Typeface.DEFAULT);
        reason.setLineSpacing(a.d(2),1f);
        a.add(note,reason,5);
        LinearLayout controls=a.row();
        TextView main=a.button(action,true,accept);
        main.setTag("routine-action");
        TextView quiet=done==null?a.button("Skip today",false,skip):a.button("Done",false,done);
        if(done==null) {
            quiet.setTag("routine-skip");
            quiet.setBackground(a.touch(a.d(22),Color.TRANSPARENT,Color.TRANSPARENT));
        }
        if(a.getResources().getConfiguration().fontScale>1.3f) {
            a.add(note,main,13);
            a.add(note,quiet,3);
        } else {
            controls.addView(main,new LinearLayout.LayoutParams(0,-2,1.3f));
            LinearLayout.LayoutParams second=new LinearLayout.LayoutParams(0,-2,1f);
            second.setMarginStart(a.d(8));
            controls.addView(quiet,second);
            a.add(note,controls,13);
        }
        if(done!=null&&compact) {
            TextView skipLink=a.button("Skip today",false,skip);
            skipLink.setTag("routine-skip");
            skipLink.setBackground(a.touch(a.d(22),Color.TRANSPARENT,Color.TRANSPARENT));
            a.add(note,skipLink,3);
        }
        a.add(parent,note,14);
    }

    static void settings(CalendarActivity a,Runnable changed) {
        AuraMemory.Report report=AuraMemory.read(a,ZonedDateTime.now());
        LinearLayout body=a.column();
        Dialog panel=a.sheet(body);
        LinearLayout head=a.row();
        head.addView(a.text("Aura memory",25,a.ink(),MEDIUM),new LinearLayout.LayoutParams(0,-2,1));
        head.addView(a.iconControl("close","Close memory",panel::dismiss),new LinearLayout.LayoutParams(a.d(46),a.d(46)));
        a.add(body,head,0);
        paragraph(a,body,report.enabled?
            "On this phone, Aura looks for patterns in the last 28 days of task timing, reschedules and habit check-ins. You always decide what changes.":
            "Learning is paused. Aura won’t record new patterns or make suggestions. Saved patterns can still be cleared here.");
        paragraph(a,body,"Routine memory stays on this device. It doesn’t use health data or send your history to the cloud.");
        a.add(body,a.button(report.enabled?"Pause learning":"Resume learning",true,()->{
            AuraMemory.setEnabled(a,!report.enabled);
            panel.dismiss();
            changed.run();
            settings(a,changed);
        }),14);
        a.add(body,a.text("What Aura noticed",17,a.ink(),MEDIUM),20);
        if(report.patterns.isEmpty())paragraph(a,body,report.enabled?
            "Keep checking in or planning your tasks. Aura waits for a repeated pattern before suggesting anything.":"Patterns are hidden while learning is paused.");
        else for(String line:report.patterns)paragraph(a,body,line);
        if(report.enabled) {
            a.add(body,a.text("Daily reminder",17,a.ink(),MEDIUM),20);
            paragraph(a,body,"Suggestions appear in Today. An optional daily reminder can let you know one is ready without showing its details.");
            a.add(body,a.button("Daily reminder · "+DailyPlanningReminder.summary(a),false,()->
                DailyPlanningReminder.configure(a,()->{panel.dismiss();changed.run();settings(a,changed);})),10);
        }
        a.add(body,a.button("Clear memory",false,()->{
            LinearLayout confirm=a.column();
            Dialog dialog=a.sheet(confirm);
            a.add(confirm,a.text("Clear Aura memory?",23,a.ink(),MEDIUM),0);
            paragraph(a,confirm,"Aura will forget learned routines and start fresh. Your tasks, habit history, calendar and reminders stay as they are.");
            a.add(confirm,a.button("Clear learned routines",true,()->{
                AuraMemory.clear(a);
                dialog.dismiss();
                panel.dismiss();
                changed.run();
                settings(a,changed);
            }),16);
            a.add(confirm,a.button("Cancel",false,dialog::dismiss),7);
            a.showSheet(dialog,confirm);
        }),10);
        a.showSheet(panel,body);
    }
    private static void paragraph(CalendarActivity a,LinearLayout body,String copy) {
        TextView line=a.text(copy,15,a.muted(),Typeface.DEFAULT);
        line.setLineSpacing(a.d(2),1f);
        a.add(body,line,9);
    }
}
