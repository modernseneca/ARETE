package org.arete.discipline;
import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import org.json.*;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
final class ReminderScheduler {
    private static final String LEGACY_DAILY="arete_reminders", LEGACY_TIMED="arete_alarm_alerts";
    private static final String DAILY_CHANNEL="arete_priority_daily", TIMED_CHANNEL="arete_priority_timed";
    static final long DELIVERY_GRACE_MS=900_000L;
    static final String SNOOZE_ACTION="org.arete.discipline.SNOOZE_REMINDER";
    static final String DONE_ACTION="org.arete.discipline.COMPLETE_REMINDER";
    static final String STOP_REPEAT_ACTION="org.arete.discipline.STOP_REPEAT_REMINDER";
    static final String DELIVERY="delivery";
    private static final String ACTION_AT="actionAt", SNOOZE_AT="snoozeAt", LAST_REPEAT_AT="lastRepeatAt";
    private static final long SNOOZE_MS=600_000L, ACTION_MAX_AGE_MS=86_400_000L;
    private static final long TIMED_GRACE_MS=3_600_000L;
    private static final String PREF="reminders";
    private static final String TEST="alert-test";
    private static final String TEST_AT="testAt", TEST_POSTED="testPosted", TEST_RESULT="testResult";
    static void ensureChannel(Context c) {
        alertChannelId(c);
        dailyChannelId(c);
    }

    static String alertChannelId(Context c) {return priorityChannel(c,true);}

    static String dailyChannelId(Context c) {return priorityChannel(c,false);}

    private static String priorityChannel(Context context,boolean timed) {
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        String id=timed?TIMED_CHANNEL:DAILY_CHANNEL;
        if(manager.getNotificationChannel(id)!=null)return id;

        // Android keeps channel sound and importance across app upgrades.
        NotificationChannel legacy=manager.getNotificationChannel(timed?LEGACY_TIMED:LEGACY_DAILY);
        if(legacy!=null&&preserveLegacyChannel(legacy,timed))return legacy.getId();

        NotificationChannel channel=new NotificationChannel(id,timed?"Priority timed reminders":"Priority daily reminders",
            NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(timed?"Timed events, task reminders and the focus timer":
            "Scheduled habits and the evening review");
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        channel.enableVibration(timed);
        manager.createNotificationChannel(channel);
        return id;
    }

    static boolean preserveLegacyChannel(NotificationChannel legacy,boolean timed) {
        int oldDefault=timed?NotificationManager.IMPORTANCE_HIGH:NotificationManager.IMPORTANCE_DEFAULT;
        int importance=legacy.getImportance();
        Uri oldSound=RingtoneManager.getDefaultUri(timed?RingtoneManager.TYPE_ALARM:RingtoneManager.TYPE_NOTIFICATION);
        boolean explicitDifferentPriority=importance!=NotificationManager.IMPORTANCE_HIGH
            &&(importance!=oldDefault||Build.VERSION.SDK_INT>=29&&legacy.hasUserSetImportance());
        return explicitDifferentPriority||!Objects.equals(oldSound,legacy.getSound())
            ||Build.VERSION.SDK_INT>=30&&legacy.hasUserSetSound()
            ||legacy.shouldVibrate()!=timed||legacy.getVibrationPattern()!=null||legacy.shouldShowLights()
            ||!legacy.canShowBadge()||legacy.canBypassDnd()||legacy.getGroup()!=null
            ||legacy.getLockscreenVisibility()>=Notification.VISIBILITY_SECRET;
    }
    static JSONArray read(Context c) {
        try {
            return new JSONArray(c.getSharedPreferences(PREF,0).getString("items","[]"));
        }
        catch(JSONException e) {
            return new JSONArray();
        }
    }
    private static JSONArray readWithHabitEndDates(Context c) {
        JSONArray a=read(c);
        Store store=null;
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o==null||!o.optBoolean("daily")||o.has("endDate"))continue;
            String id=o.optString("id");
            if(!id.startsWith("h-"))continue;
            if(store==null)store=new Store(c);
            JSONObject habit=store.find("habits",id.substring(2));
            if(habit!=null)Store.put(o,"endDate",habit.optString("end"));
        }
        return a;
    }
    static void save(Context c,JSONArray a) {
        c.getSharedPreferences(PREF,0).edit().putString("items",a.toString()).apply();
    }
    static PendingIntent alarm(Context c) {
        return alarm(c,true);
    }
    private static PendingIntent alarm(Context c,boolean timed) {
        return PendingIntent.getBroadcast(c,timed?54:55,new Intent(c,ReminderReceiver.class),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static void schedule(Context c,JSONArray a) {
        AlarmManager m=c.getSystemService(AlarmManager.class);
        JSONObject nextTimed=null,nextDaily=null;
        long now=System.currentTimeMillis();
        ZoneId zone=ZoneId.systemDefault();
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o==null)continue;
            long target=o.optLong("next");
            if(target<=0)continue;
            if(ended(o,Instant.ofEpochMilli(Math.max(now,target)).atZone(zone).toLocalDate())) {
                Store.put(o,"next",0);
            } else if(isAlarm(o)) {
                if(nextTimed==null||target<nextTimed.optLong("next"))nextTimed=o;
            } else if(nextDaily==null||target<nextDaily.optLong("next")) {
                nextDaily=o;
            }
        }
        save(c,a);
        // A deferred daily reminder must not delay a time-sensitive calendar alarm.
        scheduleNext(c,m,nextTimed,true);
        scheduleNext(c,m,nextDaily,false);
    }
    private static void scheduleNext(Context c,AlarmManager manager,JSONObject item,boolean timed) {
        PendingIntent pending=alarm(c,timed);
        if(item==null) {
            manager.cancel(pending);
            return;
        }
        long trigger=Math.max(System.currentTimeMillis()+100,item.optLong("next"));
        if(AlarmOptions.exact(c))try {
            if(timed)manager.setAlarmClock(new AlarmManager.AlarmClockInfo(trigger,open(c,item)),pending);
            else manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,pending);
            return;
        } catch(SecurityException revoked) {
            // Android may revoke special access between the check and the call.
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,pending);
    }

    static synchronized long scheduleTest(Context c) {
        if(!AlarmOptions.notifications(c)||!AlarmOptions.channelEnabled(c,alertChannelId(c)))return 0;
        JSONArray items=read(c);
        for(int i=items.length()-1;i>=0;i--) {
            JSONObject item=items.optJSONObject(i);
            if(item!=null&&TEST.equals(item.optString("id")))items.remove(i);
        }
        long target=System.currentTimeMillis()+20_000L;
        items.put(Store.obj("id",TEST,"title","Aretē test alert","kind","Alert settings test",
            "at",target,"next",target,"alarm",true));
        c.getSystemService(NotificationManager.class).cancel(TEST,1);
        c.getSharedPreferences(PREF,0).edit().putLong(TEST_AT,target).remove(TEST_POSTED).remove(TEST_RESULT).apply();
        schedule(c,items);
        return target;
    }

    static String testStatus(Context c) {
        SharedPreferences status=c.getSharedPreferences(PREF,0);
        long target=status.getLong(TEST_AT,0);
        if(target==0)return "Schedule a test, then lock your phone. It uses the same alert channel as task reminders.";
        long posted=status.getLong(TEST_POSTED,0);
        if(posted>0)return "Android accepted the test notification at "+testTime(c,posted)+
            ". If it was silent, check the reminder sound, volume and Do Not Disturb.";
        String result=status.getString(TEST_RESULT,"");
        if(!result.isEmpty())return result;
        if(target>System.currentTimeMillis())return "Test scheduled for "+testTime(c,target)+". You can lock your phone now.";
        return "The test was due at "+testTime(c,target)+". Android hasn’t delivered it yet.";
    }

    private static String testTime(Context c,long at) {
        return android.text.format.DateFormat.getTimeFormat(c).format(new java.util.Date(at));
    }
    static long next(JSONObject o,long now) {
        return next(o,now,ZoneId.systemDefault());
    }
    static long next(JSONObject o,long now,ZoneId zone) {
        if(repeats(o))return RepeatReminder.next(o.optLong("at"),o.optInt(RepeatReminder.MINUTES),
            Math.max(now,o.optLong(LAST_REPEAT_AT)));
        if(!o.optBoolean("daily")) return o.optLong("at")>now?o.optLong("at"):0;
        try {
            LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
            LocalTime time=LocalTime.parse(o.optString("time"));
            // Check each candidate, even after the clock moves back across midnight.
            // Only today's elapsed time, one completed date and one delivery can be excluded.
            for(int offset=0;offset<=3;offset++) {
                LocalDate day=today.plusDays(offset);
                if(ended(o,day))return 0;
                if(day.toString().equals(o.optString("skipDate"))||day.toString().equals(o.optString("last")))continue;
                long at=day.atTime(time).atZone(zone).toInstant().toEpochMilli();
                if(at>now)return at;
            }
            return 0;
        }
        catch(Exception e) {
            return 0;
        }
    }
    private static boolean ended(JSONObject reminder,LocalDate date) {
        String end=reminder.optString("endDate");
        if(end.isEmpty())return false;
        try {
            return !date.isBefore(LocalDate.parse(end));
        }
        catch(DateTimeParseException ignored) {
            return false;
        }
    }
    static boolean due(JSONObject o,long now,ZoneId zone) {
        long target=o.optLong("next");
        return target>0&&target<=now&&!ended(o,Instant.ofEpochMilli(now).atZone(zone).toLocalDate());
    }

    // A foreground sync or reboot can beat the broadcast by milliseconds. Keep a pending
    // local-time occurrence only if it still matches this zone, date and check-in state.
    static long nextDaily(JSONObject item,long queued,long now,ZoneId zone) {
        if(queued>0&&queued<=now&&now-queued<DELIVERY_GRACE_MS
            &&!ended(item,Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
            &&next(item,queued-1,zone)==queued)return queued;
        return next(item,now,zone);
    }

    private static long grace(JSONObject item) {
        return isAlarm(item)?TIMED_GRACE_MS:DELIVERY_GRACE_MS;
    }

    private static long recoverQueued(JSONObject item,long now,long fresh) {
        // Turning the clock back must not replay a previously delivered one-time alert.
        if(!repeats(item)&&item.optLong(ACTION_AT)>0)return 0;
        long queued=item.optLong("next");
        if(queued>0&&queued<=now&&now-queued<grace(item)&&queued>item.optLong(LAST_REPEAT_AT))return queued;
        return fresh;
    }

    private static boolean repeats(JSONObject o) {
        return o.optString("id").startsWith("t-") && !o.optBoolean("daily")
            && RepeatReminder.valid(o.optLong("at"),o.optInt(RepeatReminder.MINUTES));
    }

    private static boolean sameOccurrenceRule(JSONObject first, JSONObject second) {
        return first.optLong("at")==second.optLong("at")
            && first.optInt(RepeatReminder.MINUTES)==second.optInt(RepeatReminder.MINUTES);
    }

    static synchronized long nextRepeatReminder(Context context,String id,long anchor,int minutes) {
        long now=System.currentTimeMillis();
        JSONArray reminders=read(context);
        for(int i=0;i<reminders.length();i++) {
            JSONObject item=reminders.optJSONObject(i);
            if(item!=null&&("t-"+id).equals(item.optString("id"))
                &&item.optLong("at")==anchor&&item.optInt(RepeatReminder.MINUTES)==minutes) {
                long queued=item.optLong("next");
                if(queued>0&&queued>=now-grace(item))return queued;
                return next(item,now);
            }
        }
        return RepeatReminder.next(anchor,minutes,now);
    }
    static synchronized void sync(Context c,String json) {
        try {
            JSONArray input=new JSONArray(json), old=read(c), out=new JSONArray();
            List<JSONObject> schedule=new ArrayList<>();
            Map<String,JSONObject> map=new HashMap<>();
            for(int i=0;i<old.length();i++) {
                JSONObject o=old.optJSONObject(i);
                if(o!=null)map.put(o.optString("id"),o);
            }
            long now=System.currentTimeMillis();
            Set<String> seen=new HashSet<>();
            Set<String> keepNotifications=new HashSet<>();
            ZoneId zone=ZoneId.systemDefault();
            for(int i=0;i<input.length();i++) {
                JSONObject item=input.optJSONObject(i);
                if(item==null)continue;
                String id=item.optString("id");
                if(!id.matches("[A-Za-z0-9_-]{1,80}")||!seen.add(id))continue;
                JSONObject o=new JSONObject();
                o.put("id",id);
                String title=item.optString("title","Daily commitment");
                o.put("title",title.substring(0,Math.min(120,title.length())));
                o.put("daily",item.optBoolean("daily"));
                o.put("time",item.optString("time"));
                o.put("at",item.optLong("at"));
                if(repeats(item))o.put(RepeatReminder.MINUTES,item.optInt(RepeatReminder.MINUTES));
                o.put("skipDate",item.optString("skipDate"));
                o.put("alarm",item.optBoolean("alarm"));
                o.put("linked",item.optBoolean("linked"));
                if(o.optBoolean("linked")) {
                    o.put("linkedCalendarId",item.optLong("linkedCalendarId",-1L));
                    o.put("linkedEnd",item.optBoolean("linkedEnd"));
                }
                o.put("kind",item.optString("kind"));
                if(item.has("endDate"))o.put("endDate",item.optString("endDate"));
                JSONObject previous=map.get(id);
                boolean sameDaily=o.optBoolean("daily")&&previous!=null&&previous.optBoolean("daily")
                    &&previous.optString("time").equals(o.optString("time"));
                boolean sameRule=!o.optBoolean("daily")&&previous!=null&&sameOccurrenceRule(previous,o);
                if(sameDaily) {
                    o.put("last",previous.optString("last"));
                    if(o.optString("skipDate").isEmpty())keepNotifications.add(id);
                }
                if(sameRule)keepNotifications.add(id);
                if(sameRule&&repeats(o))o.put(LAST_REPEAT_AT,previous.optLong(LAST_REPEAT_AT));
                long time=sameDaily?nextDaily(o,previous.optLong("next"),now,zone):next(o,now,zone);
                if(sameRule) {
                    time=recoverQueued(previous,now,time);
                    if(hasLiveAction(previous,now))o.put(ACTION_AT,previous.optLong(ACTION_AT));
                    if(hasPendingSnooze(previous,now)) {
                        time=previous.optLong(SNOOZE_AT);
                        o.put(SNOOZE_AT,time);
                    }
                }
                if(time<=0&&!o.optBoolean("daily")&&!hasLiveAction(o,now))continue;
                o.put("next",time);
                schedule.add(o);
            }
            // The foreground focus ticker records a finished session and removes its timer.
            // If the alarm broadcast is still pending, keep it exactly once. A timer ended
            // manually before its deadline remains cancelled.
            JSONObject focus=map.get("focus");
            if(focus!=null&&!seen.contains("focus")&&recoverQueued(focus,now,0)>0)schedule.add(focus);
            // The linked-calendar cache keeps recent occurrences for a shorter time than alert actions.
            for(JSONObject previous:map.values()) {
                if(!seen.contains(previous.optString("id"))&&previous.optBoolean("linked")
                    &&previous.optLong("at")<now-DELIVERY_GRACE_MS
                    &&(hasLiveAction(previous,now)||hasPendingSnooze(previous,now))
                    &&LinkedAlarmJob.shouldDeliver(c,previous)) {
                    schedule.add(previous);
                    keepNotifications.add(previous.optString("id"));
                }
            }
            schedule.sort(Comparator.comparingLong(o->o.optLong("next")>0?o.optLong("next"):Long.MAX_VALUE));
            // Only two PendingIntents are registered, independent of the queue length.
            // Discarding later items would lose their reminders until the next app launch.
            for(JSONObject item:schedule)out.put(item);
            JSONObject test=map.get(TEST);
            if(test!=null&&test.optLong("next")>0)out.put(test);
            schedule(c,out);
            for(JSONObject previous:map.values()) {
                String key=previous.optString("id");
                if(!keepNotifications.contains(key)&&(repeats(previous)||previous.has(ACTION_AT)
                    ||previous.optBoolean("daily")&&!previous.optString("last").isEmpty())) {
                    c.getSystemService(NotificationManager.class).cancel(key,1);
                }
            }
            DailyPlanningReminder.refresh(c);
        }
        catch(JSONException ignored) {
        }
    }
    static synchronized void refresh(Context c) {
        JSONArray a=readWithHabitEndDates(c);
        long now=System.currentTimeMillis();
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o!=null)try {
                if(o.optBoolean("daily"))o.put("next",nextDaily(o,o.optLong("next"),now,ZoneId.systemDefault()));
                else o.put("next",hasPendingSnooze(o,now)?o.optLong(SNOOZE_AT):recoverQueued(o,now,next(o,now)));
            }
            catch(JSONException ignored) {
            }
        }
        schedule(c,a);
    }
    static synchronized void fire(Context c) {
        JSONArray a=readWithHabitEndDates(c);
        long now=System.currentTimeMillis();
        ZoneId zone=ZoneId.systemDefault();
        String alerts=alertChannelId(c),daily=dailyChannelId(c);
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o==null||!due(o,now,zone))continue;
            long delivery=o.optLong("next");
            boolean snoozed=o.optLong(SNOOZE_AT)==delivery;
            boolean linked=o.optBoolean("linked");
            String channel=isAlarm(o)?alerts:daily;
            boolean allowed=nm.areNotificationsEnabled()&&AlarmOptions.channelEnabled(c,channel);
            if(TEST.equals(o.optString("id"))) {
                SharedPreferences.Editor result=c.getSharedPreferences(PREF,0).edit();
                if(allowed&&post(c,nm,o,channel,false,false))result.putLong(TEST_POSTED,now);
                else result.putString(TEST_RESULT,"Android ran the test. Check notification permissions and the reminder category.");
                result.apply();
                a.remove(i--);
                continue;
            }
            if(repeats(o)&&!activeRepeat(c,o)) {
                nm.cancel(o.optString("id"),1);
                a.remove(i--);
                continue;
            }
            if(allowed&&now-delivery<grace(o)&&(!linked
                ||(snoozed?LinkedAlarmJob.stillScheduled(c,o):LinkedAlarmJob.shouldDeliver(c,o)))) {
                if(canSnooze(o))Store.put(o,ACTION_AT,delivery);
                post(c,nm,o,channel,snoozed,isAlarm(o)&&now-delivery>120_000L);
            }
            try {
                o.remove(SNOOZE_AT);
                // A 23:59 alarm delivered at 00:01 belongs to yesterday.
                if(o.optBoolean("daily"))o.put("last",Instant.ofEpochMilli(delivery).atZone(zone).toLocalDate().toString());
                if(repeats(o))o.put(LAST_REPEAT_AT,Math.max(delivery,o.optLong(LAST_REPEAT_AT)));
                o.put("next",next(o,now,zone));
            }
            catch(JSONException ignored) {
            }
        }
        schedule(c,a);
    }

    private static boolean hasLiveAction(JSONObject item,long now) {
        long actionAt=item.optLong(ACTION_AT);
        return actionAt>0&&actionAt>=now-ACTION_MAX_AGE_MS;
    }

    private static boolean hasPendingSnooze(JSONObject item,long now) {
        long snoozeAt=item.optLong(SNOOZE_AT);
        return snoozeAt>0&&snoozeAt>=now-DELIVERY_GRACE_MS;
    }

    private static String taskId(String key) {
        if(key==null)return null;
        int prefix=key.startsWith("st-")?3:key.startsWith("t-")?2:0;
        return prefix>0&&key.length()>prefix?key.substring(prefix):null;
    }

    private static boolean activeRepeat(Context context,JSONObject item) {
        String id=taskId(item.optString("id"));
        if(id==null)return false;
        JSONObject task=new Store(context).find("tasks",id);
        return task!=null&&!task.optBoolean("done")
            &&task.optLong(RepeatReminder.ANCHOR)==item.optLong("at")
            &&task.optInt(RepeatReminder.MINUTES)==item.optInt(RepeatReminder.MINUTES);
    }

    private static boolean canSnooze(JSONObject item) {
        String key=item.optString("id");
        return !item.optBoolean("daily")&&(item.optBoolean("linked")||taskId(key)!=null
            ||key.startsWith("e-")||key.startsWith("se-")||key.startsWith("ze-"));
    }

    private static JSONObject delivered(JSONArray items,String key,long delivery,long now) {
        if(key==null||delivery<=0)return null;
        for(int i=0;i<items.length();i++) {
            JSONObject item=items.optJSONObject(i);
            if(item!=null&&key.equals(item.optString("id"))&&delivery==item.optLong(ACTION_AT)
                &&hasLiveAction(item,now))return item;
        }
        return null;
    }

    static boolean canSnooze(Context context,String key,long delivery) {
        JSONObject item=delivered(read(context),key,delivery,System.currentTimeMillis());
        return item!=null&&canSnooze(item);
    }

    static boolean canCompleteTask(Context context,String key,long delivery) {
        return taskId(key)!=null&&canSnooze(context,key,delivery);
    }

    static boolean canStopRepeat(Context context,String key,long delivery) {
        JSONObject item=delivered(read(context),key,delivery,System.currentTimeMillis());
        return item!=null&&repeats(item);
    }

    static synchronized boolean snooze(Context context,String key,long delivery) {
        JSONArray items=read(context);
        long now=System.currentTimeMillis();
        JSONObject item=delivered(items,key,delivery,now);
        if(item==null||!canSnooze(item)||item.optBoolean("linked")&&!LinkedAlarmJob.stillScheduled(context,item))return false;
        item.remove(ACTION_AT);
        Store.put(item,SNOOZE_AT,now+SNOOZE_MS);
        Store.put(item,"next",now+SNOOZE_MS);
        schedule(context,items);
        context.getSystemService(NotificationManager.class).cancel(key,1);
        return true;
    }

    static synchronized boolean consumeTaskAction(Context context,String key,long delivery) {
        return consumeAction(context,key,delivery,false);
    }

    static synchronized boolean consumeRepeatAction(Context context,String key,long delivery) {
        return consumeAction(context,key,delivery,true);
    }

    private static boolean consumeAction(Context context,String key,long delivery,boolean requireRepeat) {
        JSONArray items=read(context);
        JSONObject item=delivered(items,key,delivery,System.currentTimeMillis());
        if(item==null||taskId(key)==null||requireRepeat&&!repeats(item))return false;
        item.remove(ACTION_AT);
        save(context,items);
        return true;
    }

    static boolean markDone(Context context,String key,long delivery) {
        String id=taskId(key);
        if(id==null||requiresUnlock(context))return false;
        if(!new CalendarStore(context).completeFromReminder(id,key,delivery))return false;
        NotificationManager notification=context.getSystemService(NotificationManager.class);
        notification.cancel("t-"+id,1);
        notification.cancel("st-"+id,1);
        return true;
    }

    static boolean stopRepeat(Context context,String key,long delivery) {
        String id=taskId(key);
        if(id==null||requiresUnlock(context)||!new CalendarStore(context).stopRepeatFromReminder(id,key,delivery))return false;
        context.getSystemService(NotificationManager.class).cancel(key,1);
        return true;
    }

    private static boolean requiresUnlock(Context context) {
        KeyguardManager lock=context.getSystemService(KeyguardManager.class);
        return lock!=null&&lock.isDeviceSecure()&&lock.isKeyguardLocked();
    }
    private static boolean isAlarm(JSONObject item) {
        String key=item.optString("id");
        return item.optBoolean("alarm")||"focus".equals(key)||key.startsWith("e-")||key.startsWith("t-");
    }

    static Intent openIntent(Context c,String key) {
        if(key==null)key="";
        Class<?> destination=key.equals("focus")?MainActivity.class:
            key.equals("review")?EveningReviewActivity.class:CalendarActivity.class;
        Intent intent=new Intent(c,destination).setData(Uri.parse("arete://reminder/open/"+key))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if(key.startsWith("h-"))intent.putExtra(LauncherWidgets.EXTRA_DESTINATION,"habits")
            .putExtra(LauncherWidgets.EXTRA_EVENT_ID,key.substring(2));
        else if(key.startsWith("d-")||key.startsWith("zd-"))
            intent.putExtra(LauncherWidgets.EXTRA_DESTINATION,"agenda");
        else if(taskId(key)!=null||key.startsWith("e-")||key.startsWith("se-")||key.startsWith("ze-"))
            intent.putExtra(LauncherWidgets.EXTRA_DESTINATION,"reminder")
                .putExtra(LauncherWidgets.EXTRA_EVENT_ID,key.substring(key.indexOf('-')+1));
        return intent;
    }

    private static PendingIntent open(Context c,JSONObject item) {
        return PendingIntent.getActivity(c,0,openIntent(c,item.optString("id")),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static boolean post(Context c,NotificationManager manager,JSONObject item,String channel,
                                boolean snoozed,boolean late) {
        String key=item.optString("id"),title=item.optString("title");
        if(key.equals("review"))title=DailyReviewData.Period.at(ZonedDateTime.now()).title;
        boolean timed=isAlarm(item),showTitle=AlarmOptions.enabled(c,AlarmOptions.TITLES);
        String kind=item.optString("kind");
        if(kind.isEmpty())kind=item.optBoolean("linked")?"Event starts now":"Scheduled reminder";
        if(snoozed)kind="Snoozed reminder";
        if(late)kind="Reminder due at "+testTime(c,item.optLong("next"));
        Notification.Builder notification=new Notification.Builder(c,channel)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(kind)
            .setContentIntent(open(c,item)).setAutoCancel(true)
            .setCategory(LEGACY_TIMED.equals(channel)?Notification.CATEGORY_ALARM:Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_HIGH)
            .setVisibility(showTitle&&timed?Notification.VISIBILITY_PUBLIC:Notification.VISIBILITY_PRIVATE);
        if(timed) {
            Notification.Builder generic=new Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Aretē reminder").setContentText(kind).setContentIntent(open(c,item));
            long delivery=item.optLong(ACTION_AT);
            if(delivery>0&&canSnooze(item)) {
                Notification.Action snooze=snoozeAction(c,key,delivery);
                notification.addAction(snooze);
                generic.addAction(snooze);
                if(taskId(key)!=null) {
                    Notification.Action done=taskAction(c,key,delivery,title,kind,DONE_ACTION,"Mark done","done");
                    notification.addAction(done);
                    generic.addAction(done);
                    if(repeats(item)) {
                        Notification.Action stop=taskAction(c,key,delivery,title,kind,STOP_REPEAT_ACTION,
                            "Stop repeating","stop-repeat");
                        notification.addAction(stop);
                        generic.addAction(stop);
                    }
                }
            }
            notification.setPublicVersion(generic.build());
            if(AlarmOptions.enabled(c,AlarmOptions.FULL_SCREEN)&&AlarmOptions.fullScreenPermission(c)) {
                Intent popup=alertIntent(c,key,delivery,title,kind,"popup");
                notification.setFullScreenIntent(PendingIntent.getActivity(c,0,popup,
                    PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT),true);
            }
        }
        try {
            manager.notify(key,1,notification.build());
            return true;
        } catch(SecurityException ignored) {return false;}
    }

    private static Intent alertIntent(Context context,String key,long delivery,String title,String kind,String action) {
        return new Intent(context,ReminderAlertActivity.class)
            .setData(Uri.parse("arete://reminder/"+action+"/"+key+"/"+delivery))
            .putExtra(ReminderAlertActivity.KEY,key).putExtra(DELIVERY,delivery)
            .putExtra(ReminderAlertActivity.TITLE,title).putExtra(ReminderAlertActivity.KIND,kind)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    private static Notification.Action snoozeAction(Context context,String key,long delivery) {
        Intent snooze=new Intent(context,ReminderReceiver.class).setAction(SNOOZE_ACTION)
            .setData(Uri.parse("arete://reminder/snooze/"+key+"/"+delivery))
            .putExtra(ReminderAlertActivity.KEY,key).putExtra(DELIVERY,delivery);
        PendingIntent pending=PendingIntent.getBroadcast(context,0,snooze,PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Snooze 10 min",pending).build();
    }

    private static Notification.Action taskAction(Context context,String key,long delivery,String title,String kind,
                                                  String command,String label,String route) {
        Intent intent=alertIntent(context,key,delivery,title,kind,route).setAction(command);
        PendingIntent pending=PendingIntent.getActivity(context,0,intent,PendingIntent.FLAG_IMMUTABLE);
        Notification.Action.Builder action=new Notification.Action.Builder((android.graphics.drawable.Icon)null,label,pending);
        if(Build.VERSION.SDK_INT>=31)action.setAuthenticationRequired(true);
        return action.build();
    }
}
