package org.arete.discipline;
import android.app.*;
import android.content.*;
import org.json.*;
import java.time.*;
import java.util.*;
final class ReminderScheduler {
    static final String CHANNEL="arete_reminders";
    private static final String PREF="reminders";
    static void ensureChannel(Context c) {
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Daily commitments",NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Your scheduled tasks, habits and reflections");
        c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
    static JSONArray read(Context c) {
        try {
            return new JSONArray(c.getSharedPreferences(PREF,0).getString("items","[]"));
        }
        catch(JSONException e) {
            return new JSONArray();
        }
    }
    static void save(Context c,JSONArray a) {
        c.getSharedPreferences(PREF,0).edit().putString("items",a.toString()).apply();
    }
    static PendingIntent alarm(Context c) {
        return PendingIntent.getBroadcast(c,54,new Intent(c,ReminderReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static void schedule(Context c,JSONArray a) {
        AlarmManager m=c.getSystemService(AlarmManager.class);
        m.cancel(alarm(c));
        long earliest=Long.MAX_VALUE;
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o!=null && o.optLong("next")>0) earliest=Math.min(earliest,o.optLong("next"));
        }
        if(earliest<Long.MAX_VALUE) m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,Math.max(System.currentTimeMillis()+1000,earliest),alarm(c));
        save(c,a);
    }
    static long next(JSONObject o,long now) {
        if(!o.optBoolean("daily")) return o.optLong("at")>now?o.optLong("at"):0;
        try {
            ZoneId zone=ZoneId.systemDefault();
            LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
            LocalTime time=LocalTime.parse(o.optString("time"));
            LocalDate day=today;
            long at=day.atTime(time).atZone(zone).toInstant().toEpochMilli();
            if(at<=now || today.toString().equals(o.optString("skipDate")) || today.toString().equals(o.optString("last"))) day=day.plusDays(1);
            return day.atTime(time).atZone(zone).toInstant().toEpochMilli();
        }
        catch(Exception e) {
            return 0;
        }
    }
    static synchronized void sync(Context c,String json) {
        try {
            JSONArray input=new JSONArray(json), old=read(c), out=new JSONArray();
            Map<String,JSONObject> map=new HashMap<>();
            for(int i=0;i<old.length();i++) {
                JSONObject o=old.optJSONObject(i);
                if(o!=null)map.put(o.optString("id"),o);
            }
            long now=System.currentTimeMillis();
            Set<String> seen=new HashSet<>();
            for(int i=0;i<Math.min(input.length(),300);i++) {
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
                o.put("skipDate",item.optString("skipDate"));
                JSONObject previous=map.get(id);
                if(previous!=null && previous.optString("time").equals(o.optString("time"))) o.put("last",previous.optString("last"));
                o.put("next",next(o,now));
                out.put(o);
            }
            schedule(c,out);
        }
        catch(JSONException ignored) {
        }
    }
    static synchronized void refresh(Context c) {
        JSONArray a=read(c);
        long now=System.currentTimeMillis();
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o!=null)try {
                o.put("next",next(o,now));
            }
            catch(JSONException ignored) {
            }
        }
        schedule(c,a);
    }
    static synchronized void fire(Context c) {
        JSONArray a=read(c);
        long now=System.currentTimeMillis();
        ensureChannel(c);
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o==null||o.optLong("next")<=0||o.optLong("next")>now+1000)continue;
            if(nm.areNotificationsEnabled()) {
                PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(o.optString("title")).setContentText("Areté • Return to your commitments.").setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
                try {
                    nm.notify(o.optString("id"),1,n);
                }
                catch(SecurityException ignored) {
                }
            }
            try {
                if(o.optBoolean("daily"))o.put("last",LocalDate.now().toString());
                o.put("next",next(o,now+2000));
            }
            catch(JSONException ignored) {
            }
        }
        schedule(c,a);
    }
}
