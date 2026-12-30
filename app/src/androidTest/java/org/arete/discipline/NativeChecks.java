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
        start();
    }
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
            again.data=Store.fresh();
            again.save();
            results.putString("stream","\nARETE_NATIVE_CHECKS: PASS\n");
            finish(Activity.RESULT_OK,results);
        }
        catch(Throwable error) {
            results.putString("stream","\nARETE_NATIVE_CHECKS: FAIL: "+error+"\n");
            finish(Activity.RESULT_CANCELED,results);
        }
    }
}
