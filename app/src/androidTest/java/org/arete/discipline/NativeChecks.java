package org.arete.discipline;
import android.app.*;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.*;
/** Run on an isolated emulator only. Tests Android JSON, persistence, reminders and text EPUB parsing. */
public final class NativeChecks extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        healthFixture=args!=null&&"true".equals(args.getString("healthFixture"));
        calendarMovement=args!=null&&"true".equals(args.getString("calendarMovement"));
        dashboard=args!=null&&"true".equals(args.getString("dashboard"));
        host=args!=null&&"true".equals(args.getString("widgetHost"));
        start();
    }
    private boolean host,dashboard,healthFixture,calendarMovement;
    void check(boolean v,String message) {
        if(!v)throw new AssertionError(message);
    }
    void entry(ZipOutputStream z,String name,String text)throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private void checkDailyPlanning() {
        android.content.Context context=getTargetContext();
        String channel="arete_daily_planning";
        android.content.SharedPreferences prefs=context.getSharedPreferences(channel,0);
        java.time.ZonedDateTime now=java.time.ZonedDateTime.now();
        int minute=now.getHour()*60+now.getMinute();
        java.time.ZonedDateTime day=now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        long due=day.toInstant().toEpochMilli();
        check(DailyPlanningReminder.next(now,minute,"",due).equals(day),"pending window survives a sync");
        check(DailyPlanningReminder.next(now,minute,day.toLocalDate().toString(),due).equals(day.plusDays(1)),
            "daily prompt not repeated after delivery");
        java.time.ZonedDateTime late=java.time.ZonedDateTime.parse("2026-12-31T23:59+03:00[Africa/Dar_es_Salaam]");
        java.time.ZonedDateTime after=late.plusMinutes(2);
        long queued=late.toInstant().toEpochMilli();
        check(late.equals(DailyPlanningReminder.pending(after,1439,"",queued)),
            "a delayed 23:59 prompt belongs to the previous date");
        check(late.equals(DailyPlanningReminder.next(after,1439,"",queued)),
            "midnight sync preserves an undelivered prompt");
        check(DailyPlanningReminder.pending(after,1439,"2026-12-31",queued)==null
            && DailyPlanningReminder.next(after,1439,"2026-12-31",queued).equals(late.plusDays(1)),
            "a delayed prompt is not duplicated and does not consume the new day");
        check(DailyPlanningReminder.pending(after,1438,"",queued)==null
            && DailyPlanningReminder.pending(after.withZoneSameInstant(ZoneId.of("UTC")),1439,"",queued)==null,
            "changing time or time zone invalidates the previous trigger");
        check(DailyPlanningReminder.pending(late.minusSeconds(1),1439,"",queued)==null
            && DailyPlanningReminder.pending(late.plusMinutes(90),1439,"",queued)==null,
            "early and expired prompts are rejected");
        java.time.ZonedDateTime spring=java.time.ZonedDateTime.parse("2026-03-08T00:00-05:00[America/New_York]");
        check(DailyPlanningReminder.next(spring,150,"",0).getHour()==3,"nonexistent spring hour adjusted");
        if(!AlarmOptions.notifications(context)||!prefs.getAll().isEmpty())return;
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        try {
            prefs.edit().putInt("minuteOfDay",minute).remove("lastLocalDay").apply();
            DailyPlanningReminder.refresh(context);
            NotificationChannel quiet=manager.getNotificationChannel(channel);
            check(quiet!=null&&quiet.getImportance()==NotificationManager.IMPORTANCE_LOW&&quiet.getSound()==null,
                "daily planner has a separate silent channel");
            DailyPlanningReminder receiver=new DailyPlanningReminder();
            receiver.onReceive(context,new android.content.Intent().putExtra("plannedAt",due-60000));
            check(!prefs.contains("lastLocalDay"),"stale alarm ignored");
            receiver.onReceive(context,new android.content.Intent().putExtra("plannedAt",due));
            check(!prefs.contains("lastLocalDay"),"superseded same-minute alarm ignored");
            prefs.edit().putLong("plannedAt",due).apply();
            receiver.onReceive(context,new android.content.Intent().putExtra("plannedAt",due));
            check(prefs.contains("lastLocalDay")&&prefs.getLong("plannedAt",0)>due,"next alert scheduled after delivery");
            Notification shown=null;
            for(int pass=0;pass<25&&shown==null;pass++) {
                for(android.service.notification.StatusBarNotification n:manager.getActiveNotifications())
                    if(channel.equals(n.getTag()))shown=n.getNotification();
                if(shown==null)android.os.SystemClock.sleep(60);
            }
            check(shown!=null&&shown.contentIntent!=null&&shown.visibility==Notification.VISIBILITY_PRIVATE,
                "daily notification posted with private visibility and an action");
        } finally {
            manager.cancel(channel,1);
            prefs.edit().clear().apply();
            android.content.Intent active=new android.content.Intent(context,DailyPlanningReminder.class);
            PendingIntent token=PendingIntent.getBroadcast(context,0,active,
                PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
            if(token!=null)context.getSystemService(AlarmManager.class).cancel(token);
        }
    }

    private void checkReminderChannels() {
        NotificationManager manager=getTargetContext().getSystemService(NotificationManager.class);
        Uri notificationTone=RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        for(boolean timed:new boolean[]{true,false}) {
            String oldId=timed?"arete_alarm_alerts":"arete_reminders";
            String newId=timed?"arete_priority_timed":"arete_priority_daily";
            NotificationChannel previous=manager.getNotificationChannel(newId);
            NotificationChannel legacy=manager.getNotificationChannel(oldId);
            String selected=timed?ReminderScheduler.alertChannelId(getTargetContext()):
                ReminderScheduler.dailyChannelId(getTargetContext());
            boolean retain=previous==null&&legacy!=null&&ReminderScheduler.preserveLegacyChannel(legacy,timed);
            check(selected.equals(retain?oldId:newId),"the active reminder category respects existing settings");
            NotificationChannel active=manager.getNotificationChannel(selected);
            check(active!=null,"the active reminder category is registered");
            if(!retain) {
                if(previous==null||Build.VERSION.SDK_INT>=29&&!previous.hasUserSetImportance())
                    check(active.getImportance()==NotificationManager.IMPORTANCE_HIGH,"default reminder priority is high");
                if(previous==null||Build.VERSION.SDK_INT>=30&&!previous.hasUserSetSound()) {
                    check(notificationTone.equals(active.getSound()),"default reminders use the phone notification tone");
                    check(active.getAudioAttributes().getUsage()==AudioAttributes.USAGE_NOTIFICATION,
                        "the reminder tone uses normal notification audio");
                }
            }

            NotificationChannel example=new NotificationChannel("unused-test-channel","Test",
                timed?NotificationManager.IMPORTANCE_HIGH:NotificationManager.IMPORTANCE_DEFAULT);
            AudioAttributes audio=new AudioAttributes.Builder().setUsage(timed?AudioAttributes.USAGE_ALARM:
                AudioAttributes.USAGE_NOTIFICATION).build();
            example.setSound(timed?RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM):notificationTone,audio);
            example.enableVibration(timed);
            check(!ReminderScheduler.preserveLegacyChannel(example,timed),"an unchanged older category can use the new default");
            example.setSound(null,audio);
            check(ReminderScheduler.preserveLegacyChannel(example,timed),"a silent older category retains its setting");
        }
    }
    private void checkArchiveDates(Store store,JSONObject habit) {
        ZoneId zone=ZoneId.of("Africa/Dar_es_Salaam");
        LocalDate today=LocalDate.of(2026,12,3);
        String tomorrow=today.plusDays(1).toString();
        long now=today.atTime(9,0).atZone(zone).toInstant().toEpochMilli();
        long time=today.atTime(10,0).atZone(zone).toInstant().toEpochMilli();
        long end=today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        JSONObject reminder=Store.obj("daily",true,"time","10:00","endDate",tomorrow,"next",time);
        check(ReminderScheduler.next(reminder,now,zone)==time,"last active day still schedules a reminder");
        check(ReminderScheduler.next(reminder,time,zone)==0,"next reminder cannot land on archive date");
        check(ReminderScheduler.due(reminder,time,zone),"reminder still fires before archive date");
        check(!ReminderScheduler.due(reminder,end,zone),"delayed reminder cannot fire on archive date");
        Store.put(reminder,"next",end);
        check(!ReminderScheduler.due(reminder,end-500,zone),"reminder on archive date cannot fire early");
        Store.put(reminder,"endDate",today.toString());
        check(ReminderScheduler.next(reminder,now,zone)==0,"archive date today stops scheduling");
        Store.put(reminder,"endDate",today.minusDays(1).toString());
        check(ReminderScheduler.next(reminder,now,zone)==0,"archive date in the past stops scheduling");
        reminder.remove("endDate");
        check(ReminderScheduler.next(reminder,now,zone)==time,"old reminders without archive dates still work");

        String savedEnd=LocalDate.now().plusDays(1).toString();
        Store.put(habit,"end",savedEnd);
        store.save();
        JSONArray scheduled=ReminderScheduler.read(getTargetContext());
        JSONObject saved=scheduled.optJSONObject(0);
        check(saved!=null&&saved.optString("endDate").equals(savedEnd),"habit archive date persisted in reminder");
        saved.remove("endDate");
        ReminderScheduler.save(getTargetContext(),scheduled);
        ReminderScheduler.refresh(getTargetContext());
        saved=ReminderScheduler.read(getTargetContext()).optJSONObject(0);
        check(saved!=null&&saved.optString("endDate").equals(savedEnd),"refresh restores old reminder archive date");
        check(saved.optLong("next")==0,"finished habit cannot reschedule onto archive date");
        habit.remove("end");
        store.save();
    }
    private void checkReminderBoundaries() {
        ZoneId zone=ZoneId.of("Africa/Dar_es_Salaam");
        LocalDate day=LocalDate.of(2026,12,31);
        long due=day.atTime(23,59).atZone(zone).toInstant().toEpochMilli();
        long tomorrow=day.plusDays(1).atTime(23,59).atZone(zone).toInstant().toEpochMilli();
        JSONObject item=Store.obj("id","h-midnight","daily",true,"time","23:59","next",due);
        check(!ReminderScheduler.due(item,due-1,zone),"another alarm must not deliver this one early");
        check(ReminderScheduler.nextDaily(item,due,due+120_000,zone)==due,
            "an undelivered habit survives foreground sync across midnight");
        check(ReminderScheduler.nextDaily(item,due,due+ReminderScheduler.DELIVERY_GRACE_MS,zone)==tomorrow,
            "stale missed habits are not replayed");
        check(ReminderScheduler.nextDaily(item,due,due+1,ZoneId.of("UTC"))!=due,
            "a zone change cannot recover yesterday's obsolete local time");
        Store.put(item,"skipDate",day.toString());
        check(ReminderScheduler.nextDaily(item,due,due+1,zone)==tomorrow,"a completed habit stays silent");
        item.remove("skipDate");
        Store.put(item,"last",day.toString());
        check(ReminderScheduler.nextDaily(item,due,due+120_000,zone)==tomorrow,
            "a late delivery does not suppress the following local day");
        check(ReminderScheduler.next(item,due-86_400_000+1,zone)==tomorrow,
            "a clock rollback cannot deliver the same local date twice");
        ZoneId ny=ZoneId.of("America/New_York");
        long fallback=Instant.parse("2026-11-01T05:30:00Z").toEpochMilli();
        JSONObject dst=Store.obj("daily",true,"time","01:30");
        check(ReminderScheduler.next(dst,fallback,ny)==fallback+25*3_600_000L,
            "autumn clock change keeps one daily reminder, not two");
        for(int minutes:new int[]{1,10,20}) {
            JSONObject repeat=Store.obj("id","t-call-leo","at",due,RepeatReminder.MINUTES,minutes);
            long step=minutes*60_000L;
            check(ReminderScheduler.next(repeat,due-1,zone)==due,"first reminder uses its chosen time");
            check(ReminderScheduler.next(repeat,due+step*3-1,zone)==due+step*3,
                "missed repeats do not drift or skip the next boundary");
            Store.put(repeat,"lastRepeatAt",due+step*3);
            check(ReminderScheduler.next(repeat,due,zone)==due+step*4,"rollback preserves repeat progress");
        }
        for(String prefix:new String[]{"t-","st-","e-","se-","ze-"}) {
            android.content.Intent intent=ReminderScheduler.openIntent(getTargetContext(),prefix+"id-1");
            check("id-1".equals(intent.getStringExtra(LauncherWidgets.EXTRA_EVENT_ID))
                &&"reminder".equals(intent.getStringExtra(LauncherWidgets.EXTRA_DESTINATION)),
                "notification deep link "+prefix);
        }
        LocalDate dayAfterTomorrow=LocalDate.now().plusDays(2);
        java.time.LocalDateTime spokenAt=dayAfterTomorrow.atTime(23,59,59,842_000_000);
        SpokenPlan draft=SpokenPlan.parse("Remind me in one minute to call Leo",dayAfterTomorrow,
            spokenAt,RepeatReminder.MAX_MINUTES);
        java.time.LocalDateTime reminder=draft.reminderAt(draft.date,draft.start);
        check(reminder.equals(spokenAt.plusMinutes(1))&&draft.start.equals(java.time.LocalTime.MIDNIGHT),
            "a one-minute voice alert at :59 keeps the full minute across midnight");
        check(draft.reminderAt(draft.date,java.time.LocalTime.NOON).equals(draft.date.atTime(12,0)),
            "edited voice draft respects the user's replacement time");
        CalendarStore calendar=new CalendarStore(getTargetContext());
        CalendarStore.Entry task=calendar.save(new CalendarStore.Entry(null,draft.title,draft.date,
            draft.start,null,"",false,false),0,reminder);
        long exact=reminder.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        check(queued("t-"+task.id).optLong("next")==exact&&queued("st-"+task.id)==null,
            "calendar save keeps the exact reminder without an earlier automatic start");
        check(calendar.remove(task.id)&&queued("t-"+task.id)==null,"removing a task cancels its queue entry");

        JSONArray many=new JSONArray();
        long first=System.currentTimeMillis()+3_600_000L;
        for(int i=0;i<301;i++)many.put(Store.obj("id","t-batch-"+i,"at",first+i*60_000L,"alarm",true));
        ReminderScheduler.sync(getTargetContext(),many.toString());
        check(ReminderScheduler.read(getTargetContext()).length()==301,"later alerts survive large schedules");
        ReminderScheduler.sync(getTargetContext(),"[]");
    }

    private JSONObject queued(String id) {
        for(JSONObject item:Store.items(ReminderScheduler.read(getTargetContext())))
            if(id.equals(item.optString("id")))return item;
        return null;
    }

    private Notification posted(NotificationManager manager,String key) {
        for(android.service.notification.StatusBarNotification n:manager.getActiveNotifications())
            if(key.equals(n.getTag()))return n.getNotification();
        return null;
    }

    /** Wait for Android's actual broadcast, rather than calling the receiver in the test. */
    private String checkTimedDelivery() throws Exception {
        android.content.Context context=getTargetContext();
        String channel=ReminderScheduler.alertChannelId(context);
        if(!AlarmOptions.notifications(context)||!AlarmOptions.channelEnabled(context,channel))
            return "SKIPPED (notifications blocked)";
        if(!AlarmOptions.exact(context))return "SKIPPED (no exact alarm access)";
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        android.content.SharedPreferences choices=context.getSharedPreferences("arete_alert_choices",0);
        boolean hadOption=choices.contains(AlarmOptions.FULL_SCREEN);
        boolean previous=AlarmOptions.enabled(context,AlarmOptions.FULL_SCREEN);
        String id="native-probe",key="t-"+id;
        Store fixture=new Store(context);
        try {
            AlarmOptions.set(context,AlarmOptions.FULL_SCREEN,false);
            manager.cancel(key,1);
            fixture.data=Store.fresh();
            long target=System.currentTimeMillis()+4_000L;
            fixture.get("tasks").put(Store.obj("id",id,"name","Delivery probe","due",Store.today(),
                RepeatReminder.ANCHOR,target,RepeatReminder.MINUTES,20));
            fixture.save();
            new Store(context).sync();
            check(queued(key)!=null&&queued(key).optLong("next")==target,"sync preserves first alarm");
            Notification shown=null;
            for(int pass=0;pass<320&&shown==null;pass++) {
                android.os.SystemClock.sleep(50);
                shown=posted(manager,key);
            }
            check(shown!=null&&shown.when>=target&&channel.equals(shown.getChannelId()),
                "Android delivered a timed task at or after the requested instant");
            check(shown.actions!=null&&shown.actions.length==3,"snooze, complete and stop are available");
            // NotificationManager may expose the post just before the receiver stores the next alarm.
            for(int pass=0;pass<50&&queued(key).optLong("next")==target;pass++)android.os.SystemClock.sleep(40);
            check(queued(key).optLong("next")==target+20*60_000L,"repeat stays anchored after real delivery");
            check(!ReminderScheduler.snooze(context,key,target-1),"stale snooze cannot affect this alert");
            long before=System.currentTimeMillis();
            shown.actions[0].actionIntent.send();
            for(int pass=0;pass<80&&queued(key).optLong("snoozeAt")==0;pass++)android.os.SystemClock.sleep(50);
            new Store(context).sync();
            long snoozed=queued(key).optLong("next");
            check(snoozed>=before+600_000L&&snoozed<=System.currentTimeMillis()+600_000L,
                "real snooze button queues ten minutes and survives sync");
            check(!ReminderScheduler.canCompleteTask(context,key,target),"snoozed action cannot be replayed");
            new CalendarStore(context).setDone(id,true);
            check(queued(key)==null,"completing the task cancels the pending snooze and repeat");
            return "PASS (posted "+(shown.when-target)+" ms after target, repeat and snooze checked)";
        } finally {
            manager.cancel(key,1);
            fixture.data=Store.fresh();
            fixture.save();
            if(hadOption)AlarmOptions.set(context,AlarmOptions.FULL_SCREEN,previous);
            else choices.edit().remove(AlarmOptions.FULL_SCREEN).apply();
        }
    }

    private void checkTaskUndo() {
        CalendarStore editor=new CalendarStore(getTargetContext());
        CalendarStore other=new CalendarStore(getTargetContext());
        CalendarStore.Entry task=editor.save(new CalendarStore.Entry(null,"Repeat fixture",LocalDate.now(),
            null,null,"",false,false),20);
        String key="t-"+task.id;
        try {
            long anchor=editor.nextRepeatReminder(task.id);
            CalendarStore.CompletionUndo completion=editor.completeForUndo(task.id);
            check(completion!=null&&other.find(task.id).done&&queued(key)==null,
                "completion cancels active reminders immediately");
            check(editor.undoCompletion(completion)&&!other.find(task.id).done
                &&other.repeatReminder(task.id)==20&&other.nextRepeatReminder(task.id)==anchor,
                "undo reinstates the original interval and exact anchor");
            check(!editor.undoCompletion(completion),"undo cannot be replayed");

            CalendarStore.Entry original=editor.find(task.id);
            CalendarStore.Entry stale=new CalendarStore.Entry(task.id,"Stale edit",task.date,null,null,"",false,false);
            other.setDone(task.id,true);
            boolean blocked=false;
            try {editor.saveEdited(original,stale,20,20);}
            catch(IllegalArgumentException expected) {blocked=true;}
            check(blocked&&editor.find(task.id).done&&editor.find(task.id).title.equals(task.title)
                &&queued(key)==null,"an editor cannot silently reopen a task completed elsewhere");

            other.setDone(task.id,false);
            check(other.repeatReminder(task.id)==0,"ordinary reopen keeps old reminders stopped");
            other.setRepeatReminder(task.id,20);
            original=editor.find(task.id);
            other.setRepeatReminder(task.id,0);
            blocked=false;
            try {editor.saveEdited(original,stale,20,10);}
            catch(IllegalArgumentException expected) {blocked=true;}
            check(blocked&&other.repeatReminder(task.id)==0&&queued(key)==null,
                "a stale editor cannot re-enable a stopped interval");

            CalendarStore.Entry latest=editor.find(task.id);
            editor.saveEdited(latest,stale,0,10);
            check(other.repeatReminder(task.id)==10&&other.find(task.id).title.equals(stale.title),
                "a current editor can change both title and interval");
            CalendarStore.CompletionUndo obsolete=editor.completeForUndo(task.id);
            other.setImportant(task.id,true);
            check(!editor.undoCompletion(obsolete)&&other.find(task.id).done&&other.find(task.id).important
                &&queued(key)==null,"undo cannot override a later task edit");

            other.setDone(task.id,false);
            CalendarStore.CompletionUndo prior=editor.completeForUndo(task.id);
            other.setDone(task.id,false);
            other.setDone(task.id,true);
            check(!editor.undoCompletion(prior)&&editor.find(task.id).done,
                "a later completion invalidates the old undo even if the task looks identical");
        } finally {
            editor.remove(task.id);
        }
    }

    private void checkLargeBackup(Store store,Set<String> guides)throws JSONException {
        JSONObject backup=Store.fresh();
        JSONArray journals=Store.array(backup,"journal"),tasks=Store.array(backup,"tasks");
        for(int i=0;i<501;i++) {
            journals.put(Store.obj("id","journal-"+i,"title","Reflection "+i,"text","Practice virtue."));
            tasks.put(Store.obj("id","task-"+i,"name","Task "+i,"due",Store.today()));
        }
        String json=backup.toString();
        check(json.getBytes(StandardCharsets.UTF_8).length<Store.MAX_BACKUP_BYTES,"large test backup within import limit");
        store.restore(new JSONObject(json),guides);
        check(store.get("journal").length()==501&&store.find("journal","journal-500")!=null,"restore all journal entries");
        check(store.get("tasks").length()==501&&store.find("tasks","task-500")!=null,"restore all tasks");
        String before=store.data.toString();
        boolean rejected=false;
        try {
            store.restore(Store.obj("version",1),guides);
        }
        catch(IllegalArgumentException expected) {
            rejected=true;
        }
        check(rejected&&store.data.toString().equals(before),"invalid backup leaves tracking data intact");
    }
    @Override public void onStart() {
        Bundle results=new Bundle();
        try {
            if(calendarMovement) {
                CalendarMovementChecks.run(this);
                results.putString("stream","\nARETE_CALENDAR_CHECKS: PASS\n");
                finish(Activity.RESULT_OK,results);
                return;
            }
            if(dashboard) {
                ItemStyleDeviceChecks.run(getTargetContext());
                ItemPanelChecks.run(this);
                new TodayChecks(this).run(healthFixture);
                CalendarMovementChecks.run(this);
                results.putString("stream","\nARETE_TODAY_CHECKS: PASS\n");
                finish(Activity.RESULT_OK,results);
                return;
            }
            checkReminderChannels();
            Instant sameInstant=Instant.parse("2026-12-03T02:00:00Z");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("Africa/Dar_es_Salaam")))==DayTheme.MORNING,"morning from local zone");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("UTC")))==DayTheme.NIGHT,"night at the same instant");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("Asia/Tokyo")).plusHours(1))==DayTheme.DAY,"day starts at noon");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("Asia/Tokyo")).plusHours(6))==DayTheme.EVENING,"evening begins at 17:00");
            String[] portraitGuides={"marcus","seneca","aristotle","socrates","plato","zeno","cleanthes",
                "chrysippus","diogenes","epicurus","nietzsche","schopenhauer","laozi","confucius"};
            Set<Integer> imageIds=new HashSet<>();
            for(String id:portraitGuides) {
                GuidePortrait portrait=GuidePortrait.find(id);
                check(portrait!=null,"portrait record "+id);
                check(imageIds.add(portrait.image),"unique portrait per guide "+id);
                check(getTargetContext().getResources().getResourceEntryName(portrait.image).equals("portrait_"+id),
                    "image resource follows guide identity "+id);
                check(!portrait.credit.isEmpty()&&portrait.url.startsWith("https://"),"credited portrait "+id);
                BitmapFactory.Options bounds=new BitmapFactory.Options();
                bounds.inJustDecodeBounds=true;
                BitmapFactory.decodeResource(getTargetContext().getResources(),portrait.image,bounds);
                check(bounds.outWidth>0&&bounds.outHeight>0,"readable portrait "+id);
            }
            check(GuidePortrait.find("marcus")!=null,"Marcus portrait");
            check(GuidePortrait.find("nietzsche")!=null,"Nietzsche photograph");
            check(GuidePortrait.find("schopenhauer")!=null,"Schopenhauer photograph");
            check(GuidePortrait.find("epictetus")==null,"unverified portraits excluded");
            Store store=new Store(getTargetContext());
            store.data=Store.fresh();
            store.save();
            check(store.stats(LocalDate.now())[1]==0,"a new user chooses their own habits");
            store.get("habits").put(Store.obj("id","reading","name","Read philosophy",
                "target","20 minutes","icon","book","time","","start",Store.today()));
            store.toggle("reading",Store.today());
            Store again=new Store(getTargetContext());
            check(again.done("reading",Store.today()),"persistent habit");
            check(again.stats(LocalDate.now())[0]==1,"daily count");
            JSONObject h=again.find("habits","reading");
            Store.put(h,"time","23:55");
            again.save();
            check(ReminderScheduler.read(getTargetContext()).length()>0,"reminder serialized");
            checkArchiveDates(again,h);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(ZipOutputStream z=new ZipOutputStream(bytes)) {
                entry(z,"META-INF/container.xml","<container xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>");
                entry(z,"OPS/book.opf","<package xmlns='http://www.idpf.org/2007/opf'><metadata xmlns:dc='http://purl.org/dc/elements/1.1/'><dc:title>Test Book</dc:title><dc:creator>Test Author</dc:creator></metadata><manifest><item id='x' href='one.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='x'/></spine></package>");
                entry(z,"OPS/one.xhtml","<html><head><title>Hidden title</title></head><body><p>Practice virtue.</p><script>NOT READER TEXT</script></body></html>");
            }
            JSONObject book=EpubBook.parse(new ByteArrayInputStream(bytes.toByteArray()));
            check(book.optString("title").equals("Test Book"),"EPUB metadata");
            String text=book.getJSONArray("chapters").getJSONObject(0).optString("text");
            check(text.contains("Practice virtue.")&&!text.contains("NOT READER TEXT"),"safe native EPUB text");
            JSONObject backup=new JSONObject(again.data.toString());
            Store.put(backup,"philosopher","confucius");
            Store.put(backup,"batterySaver",true);
            TodayBoard board=new TodayBoard(backup);
            check(board.visible(TodayBoard.Tile.REFLECTION),"older layouts show reflection");
            board.move(TodayBoard.Tile.RHYTHM,-1);
            board.setVisible(TodayBoard.Tile.REFLECTION,false);
            board.write(backup);
            Set<String> guides=new HashSet<>(Arrays.asList("marcus","confucius"));
            again.restore(backup,guides);
            Store restored=new Store(getTargetContext());
            check(restored.find("habits","reading")!=null&&restored.done("reading",Store.today()),
                "existing habits and check-ins survive import");
            check("confucius".equals(restored.data.optString("philosopher")),"expanded guide restored");
            check(restored.data.optBoolean("batterySaver"),"battery preference restored");
            TodayBoard layout=new TodayBoard(restored.data);
            check(layout.order.get(1)==TodayBoard.Tile.RHYTHM,"widget order restored");
            check(!layout.visible(TodayBoard.Tile.REFLECTION),"widget visibility restored");
            check(layout.order.size()==TodayBoard.Tile.values().length,"each widget appears once");
            Store.put(backup,"philosopher","unknown");
            again.restore(backup,guides);
            check("marcus".equals(again.data.optString("philosopher")),"unknown guide falls back");
            checkLargeBackup(again,guides);
            DeviceCalendarProviderChecks.run(getTargetContext());
            CalendarStore calendar=new CalendarStore(getTargetContext());
            CalendarStore.Entry event=calendar.save(new CalendarStore.Entry(null,"Calendar fixture",LocalDate.now(),
                java.time.LocalTime.of(11,0),java.time.LocalTime.of(12,0),"fixture notes",true,false));
            CalendarStore.Entry task=calendar.save(new CalendarStore.Entry(null,"Calendar task fixture",LocalDate.now(),
                java.time.LocalTime.of(13,0),null,"task notes",false,false));
            CalendarStore.Entry important=calendar.save(new CalendarStore.Entry(null,"Priority fixture",LocalDate.now(),
                null,null,"",false,false));
            calendar.setImportant(important.id,true);
            LivingPlan first=new LivingPlan(calendar.on(LocalDate.now()),java.util.Collections.emptyList(),
                java.time.ZonedDateTime.now(),"",java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            check(first.focus!=null&&first.focus.id.equals(important.id),"an important open task leads Today");
            check(calendar.remove(important.id),"priority fixture removed");
            check(calendar.setDone(task.id,true).done,"calendar task completion persisted");
            Store snapshot=new Store(getTargetContext());
            JSONObject currentBackup=new JSONObject(snapshot.data.toString());
            snapshot.restore(currentBackup,guides);
            check(calendar.find(event.id).event&&calendar.find(event.id).notes.equals("fixture notes"),"calendar events restored");
            check(calendar.find(task.id).start.equals(java.time.LocalTime.of(13,0))&&calendar.find(task.id).done,"calendar task metadata restored");
            currentBackup.remove("calendarEvents");
            snapshot.restore(currentBackup,guides);
            check(calendar.find(event.id)!=null,"legacy backup preserves new events");
            check(calendar.remove(event.id)&&calendar.find(event.id)==null,"calendar event removed");
            checkDailyPlanning();
            checkReminderBoundaries();
            checkTaskUndo();
            WidgetPlannerChecks.run(getTargetContext());
            WidgetWellnessChecks.run(getTargetContext());
            WidgetRenderChecks.run(this);
            if(host)WidgetHostChecks.run(this);
            String delivery=checkTimedDelivery();
            again.data=Store.fresh();
            again.save();
            results.putString("stream","\nARETE_TIMED_DELIVERY: "+delivery+"\nARETE_NATIVE_CHECKS: PASS\n");
            finish(Activity.RESULT_OK,results);
        }
        catch(Throwable error) {
            results.putString("stream","\nARETE_NATIVE_CHECKS: FAIL: "+android.util.Log.getStackTraceString(error)+"\n");
            finish(Activity.RESULT_CANCELED,results);
        }
    }
}
