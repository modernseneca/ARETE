package org.arete.discipline;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.provider.CalendarContract;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Refreshes the next two weeks of opted-in calendar alarms when the provider changes. */
public final class LinkedAlarmJob extends JobService {
    private static final String CACHE = "arete_linked_alarms";
    private static final int WATCH = 12540;
    private static final int WINDOW = 12541;
    private static final ExecutorService READER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_LINKED = 150;
    private final SparseArray<JobParameters> running=new SparseArray<>();

    static void update(Context context) {
        Context app=context.getApplicationContext();
        watch(app);
        READER.execute(()-> {
            Runnable result=read(app);
            MAIN.post(result);
        });
    }

    private static void watch(Context context) {
        JobScheduler jobs=context.getSystemService(JobScheduler.class);
        if(jobs==null)return;
        if(!shouldRead(context)) {
            jobs.cancel(WATCH);
            jobs.cancel(WINDOW);
            return;
        }
        ComponentName service=new ComponentName(context,LinkedAlarmJob.class);
        if(jobs.getPendingJob(WATCH)==null)registerWatch(jobs,service);
        if(jobs.getPendingJob(WINDOW)==null) {
            jobs.schedule(new JobInfo.Builder(WINDOW,service).setPeriodic(TimeUnit.HOURS.toMillis(12)).build());
        }
    }

    private static boolean registerWatch(JobScheduler jobs,ComponentName service) {
        return jobs.schedule(new JobInfo.Builder(WATCH,service)
            .addTriggerContentUri(new JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI,
                JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .setTriggerContentUpdateDelay(2_000L).setTriggerContentMaxDelay(12_000L).build())==JobScheduler.RESULT_SUCCESS;
    }

    static JSONArray scheduled(Context context) {
        if(!shouldRead(context))return new JSONArray();
        try {
            return new JSONArray(context.getSharedPreferences(CACHE,MODE_PRIVATE).getString("items","[]"));
        } catch(JSONException ignored) {return new JSONArray();}
    }

    static boolean shouldRead(Context context) {
        return AlarmOptions.enabled(context,AlarmOptions.LINKED)
            &&new DeviceCalendar(context).hasPermission()&&!selection(context).isEmpty();
    }

    static boolean shouldDeliver(Context context,JSONObject reminder) {
        return shouldRead(context)&&selection(context).contains(reminder.optLong("linkedCalendarId",-1L))
            &&(!reminder.optBoolean("linkedEnd")||AlarmOptions.enabled(context,AlarmOptions.ENDS));
    }

    static boolean stillScheduled(Context context,JSONObject reminder) {
        if(!shouldDeliver(context,reminder))return false;
        boolean end=reminder.optBoolean("linkedEnd");
        long timing=reminder.optLong("at");
        ZoneId zone=ZoneId.systemDefault();
        LocalDate when=java.time.Instant.ofEpochMilli(timing).atZone(zone).toLocalDate();
        long calendar=reminder.optLong("linkedCalendarId");
        String expected=reminder.optString("id");
        // An occurrence can end just at midnight, so include the preceding date.
        for(DeviceCalendar.Occurrence event:new DeviceCalendar(context).between(when.minusDays(1),when,zone,
            java.util.Collections.singleton(calendar))) {
            if(event.allDay||(end?event.endMillis:event.beginMillis)!=timing)continue;
            String id=(end?"zd-":"d-")+calendar+"_"+event.eventId+"_"+event.beginMillis;
            if(expected.equals(id))return true;
        }
        return false;
    }

    private static Set<Long> selection(Context context) {
        Set<Long> ids=new HashSet<>();
        for(String value:LifeConnections.preferences(context).getStringSet("calendarIds",java.util.Collections.emptySet())) {
            try {ids.add(Long.parseLong(value));}
            catch(NumberFormatException ignored) {}
        }
        return ids;
    }

    private static Runnable read(Context context) {
        JSONArray upcoming=new JSONArray();
        boolean include=shouldRead(context);
        boolean ends=AlarmOptions.enabled(context,AlarmOptions.ENDS);
        Set<Long> selected=selection(context);
        if(include) {
            long recent=System.currentTimeMillis()-ReminderScheduler.DELIVERY_GRACE_MS;
            ZoneId zone=ZoneId.systemDefault();
            LocalDate today=LocalDate.now(zone);
            for(DeviceCalendar.Occurrence event:new DeviceCalendar(context).between(today.minusDays(1),today.plusDays(14),zone,selected)) {
                if(event.allDay)continue;
                String id="d-"+event.calendarId+"_"+event.eventId+"_"+event.beginMillis;
                if(event.beginMillis>recent)upcoming.put(Store.obj("id",id,"title",event.title,
                    "at",event.beginMillis,"alarm",true,"linked",true,"linkedCalendarId",event.calendarId,
                    "kind","Event starts now"));
                if(ends&&event.endMillis>recent&&event.endMillis>event.beginMillis)
                    upcoming.put(Store.obj("id","z"+id,"title",event.title,"at",event.endMillis,
                        "alarm",true,"linked",true,"linkedCalendarId",event.calendarId,"linkedEnd",true,
                        "kind","Event ends now"));
                if(upcoming.length()>=MAX_LINKED)break;
            }
        }
        return ()-> {
            if(include!=shouldRead(context)||ends!=AlarmOptions.enabled(context,AlarmOptions.ENDS)
                ||!selected.equals(selection(context)))return;
            context.getSharedPreferences(CACHE,MODE_PRIVATE).edit().putString("items",upcoming.toString()).apply();
            new Store(context).sync();
        };
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        int id=parameters.getJobId();
        running.put(id,parameters);
        READER.execute(()-> {
            Runnable result=read(getApplicationContext());
            MAIN.post(()-> {
                if(running.get(id)!=parameters)return;
                running.remove(id);
                result.run();
                JobScheduler jobs=getSystemService(JobScheduler.class);
                // Replacing the content watcher carries forward changes made during its run.
                if(id==WATCH&&jobs!=null&&shouldRead(this)
                    &&registerWatch(jobs,new ComponentName(this,LinkedAlarmJob.class)))return;
                jobFinished(parameters,false);
            });
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        running.remove(parameters.getJobId());
        return shouldRead(this);
    }
}
