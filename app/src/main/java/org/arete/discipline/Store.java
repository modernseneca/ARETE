package org.arete.discipline;
import android.app.NotificationManager;
import android.content.*;
import org.json.*;
import java.time.*;
import java.util.*;
final class Store {
    static final int MAX_BACKUP_BYTES=5*1024*1024;
    final Context context;
    JSONObject data;
    Store(Context c) {
        context=c.getApplicationContext();
        try {
            data=new JSONObject(context.getSharedPreferences("native_state",0).getString("data",""));
        }
        catch(Exception e) {
            data=fresh();
        }
        ensure();
    }
    static JSONObject obj(Object... values) {
        JSONObject o=new JSONObject();
        for(int i=0;i+1<values.length;i+=2)put(o,(String)values[i],values[i+1]);
        return o;
    }
    static void put(JSONObject o,String key,Object v) {
        try {
            o.put(key,v);
        }
        catch(JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }
    static JSONArray array(JSONObject o,String key) {
        JSONArray a=o.optJSONArray(key);
        if(a==null) {
            a=new JSONArray();
            put(o,key,a);
        }
        return a;
    }
    static JSONObject object(JSONObject o,String key) {
        JSONObject a=o.optJSONObject(key);
        if(a==null) {
            a=new JSONObject();
            put(o,key,a);
        }
        return a;
    }
    static ArrayList<JSONObject> items(JSONArray a) {
        ArrayList<JSONObject> out=new ArrayList<>();
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o!=null)out.add(o);
        }
        return out;
    }
    static String id() {
        return UUID.randomUUID().toString();
    }
    static String today() {
        return LocalDate.now().toString();
    }
    static JSONObject fresh() {
        return obj("version",1,"philosopher","marcus","logs",new JSONObject(),"reviewTime","",
            "reducedMotion",false,"font",20,"habits",new JSONArray());
    }
    void ensure() {
        for(String key:new String[] {
            "habits","tasks","goals","journal","lessons","books","focusSessions","calendarEvents"
        })array(data,key);
        object(data,"logs");
        if(data.optInt("version")!=1)put(data,"version",1);
    }
    JSONArray get(String key) {
        return array(data,key);
    }
    ArrayList<JSONObject> active(LocalDate date) {
        ArrayList<JSONObject> out=new ArrayList<>();
        for(JSONObject h:items(get("habits")))if(DailyMath.active(h.optString("start",today()),h.optString("end"),date))out.add(h);
        return out;
    }
    boolean done(String id,String date) {
        JSONArray a=object(data,"logs").optJSONArray(date);
        if(a!=null)for(int i=0;i<a.length();i++)if(id.equals(a.optString(i)))return true;
        return false;
    }
    void toggle(String id,String date) {
        JSONObject logs=object(data,"logs");
        JSONArray a=array(logs,date);
        for(int i=0;i<a.length();i++)if(id.equals(a.optString(i))) {
            a.remove(i);
            save();
            AuraMemory.checkIn(context,id,date,false);
            return;
        }
        a.put(id);
        save();
        AuraMemory.checkIn(context,id,date,true);
    }
    int[] stats(LocalDate date) {
        ArrayList<JSONObject> a=active(date);
        int n=0;
        for(JSONObject h:a)if(done(h.optString("id"),date.toString()))n++;
        return new int[] {
            n,a.size()
        };
    }
    int streak(JSONObject h) {
        Set<String> dates=new HashSet<>();
        Iterator<String> keys=object(data,"logs").keys();
        while(keys.hasNext()) {
            String d=keys.next();
            if(done(h.optString("id"),d))dates.add(d);
        }
        return DailyMath.streak(dates,LocalDate.now(),h.optString("start",today()),h.optString("end"));
    }
    JSONObject find(String key,String id) {
        for(JSONObject o:items(get(key)))if(id.equals(o.optString("id")))return o;
        return null;
    }
    void remove(String key,String id) {
        if(removeEntry(key,id)) {
            save();
            if("tasks".equals(key)||"habits".equals(key))AuraMemory.forget(context,id);
        }
    }
    boolean deleteHabit(String id) {
        if(!removeEntry("habits",id))return false;
        JSONObject logs=object(data,"logs");
        Iterator<String> dates=logs.keys();
        while(dates.hasNext()) {
            JSONArray checkins=logs.optJSONArray(dates.next());
            if(checkins==null)continue;
            boolean removed=false;
            for(int i=checkins.length()-1;i>=0;i--)if(id.equals(checkins.optString(i))) {
                checkins.remove(i);
                removed=true;
            }
            if(removed&&checkins.length()==0)dates.remove();
        }
        save();
        AuraMemory.forget(context,id);
        context.getSystemService(NotificationManager.class).cancel("h-"+id,1);
        return true;
    }
    private boolean removeEntry(String key,String id) {
        JSONArray a=get(key);
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o!=null&&id.equals(o.optString("id"))) {
                a.remove(i);
                return true;
            }
        }
        return false;
    }
    boolean hasLesson(String id) {
        JSONArray a=get("lessons");
        for(int i=0;i<a.length();i++)if(id.equals(a.optString(i)))return true;
        return false;
    }
    void finishLesson(String id) {
        if(!hasLesson(id)) {
            get("lessons").put(id);
            save();
        }
    }
    int focusMinutes() {
        int n=0;
        for(JSONObject f:items(get("focusSessions")))n+=f.optInt("minutes");
        return n;
    }
    boolean finishFocus(long now) {
        long end=data.optLong("focusEnd");
        if(end>0&&end<=now) {
            get("focusSessions").put(obj("date",today(),"minutes",data.optInt("focusMinutes",25)));
            data.remove("focusEnd");
            data.remove("focusMinutes");
            save();
            return true;
        }
        return false;
    }
    void save() {
        ensure();
        context.getSharedPreferences("native_state",0).edit().putString("data",data.toString()).apply();
        LauncherWidgets.refresh(context);
        sync();
    }
    void sync() {
        JSONArray a=new JSONArray();
        String day=today();
        for(JSONObject h:active(LocalDate.now()))if(DailyMath.validTime(h.optString("time")))a.put(obj("id","h-"+h.optString("id"),"title",h.optString("name"),"daily",true,"time",h.optString("time"),"endDate",h.optString("end"),"skipDate",done(h.optString("id"),day)?day:""));
        addCalendarReminders(a,get("tasks"),"t-");
        addCalendarReminders(a,get("calendarEvents"),"e-");
        JSONArray linked=LinkedAlarmJob.scheduled(context);
        for(int i=0;i<linked.length();i++)a.put(linked.optJSONObject(i));
        if(DailyMath.validTime(data.optString("reviewTime")))a.put(obj("id","review","title","Evening examination","daily",true,"time",data.optString("reviewTime")));
        if(data.optLong("focusEnd")>0)a.put(obj("id","focus","title","Focus session complete","daily",false,"at",data.optLong("focusEnd"),"alarm",true,"kind","Focus timer complete"));
        ReminderScheduler.sync(context,a.toString());
    }

    private void addCalendarReminders(JSONArray schedule,JSONArray entries,String prefix) {
        boolean starts=AlarmOptions.enabled(context,AlarmOptions.STARTS);
        boolean event="e-".equals(prefix);
        ZoneId zone=ZoneId.systemDefault();
        for(JSONObject item:items(entries)) {
            if(item.optBoolean("done"))continue;
            String id=prefix+item.optString("id");
            long reminder=reminderMillis(item.optString("reminder"),zone);
            String title=item.optString("name");
            int repeat=item.optInt(RepeatReminder.MINUTES);
            long anchor=item.optLong(RepeatReminder.ANCHOR);
            if(!event&&RepeatReminder.valid(anchor,repeat)) {
                reminder=anchor;
                schedule.put(obj("id",id,"title",title,"at",anchor,"alarm",true,
                    RepeatReminder.MINUTES,repeat,"kind","Repeating task reminder"));
            } else if(reminder>0)schedule.put(obj("id",id,"title",title,"at",reminder,"alarm",true,
                "kind",event?"Event reminder":"Task reminder"));
            String date=item.optString("due");
            long start=reminderMillis(date+"T"+item.optString("calendarStart"),zone);
            // Dictated relative reminders retain seconds while the editor shows minutes.
            // The automatically generated start must not ring before the requested delay.
            if(starts&&start>0&&!sameReminderMinute(start,reminder))schedule.put(obj("id","s"+id,"title",title,"at",start,"alarm",true,
                "kind",event?"Event starts now":"Task starts now"));
            if(event&&AlarmOptions.enabled(context,AlarmOptions.ENDS)) {
                long end=reminderMillis(date+"T"+item.optString("calendarEnd"),zone);
                if(end>start&&start>0&&!sameReminderMinute(end,reminder))schedule.put(obj("id","z"+id,"title",title,"at",end,"alarm",true,
                    "kind","Event ends now"));
            }
        }
    }

    private static boolean sameReminderMinute(long automatic,long explicit) {
        return explicit>0&&automatic/60_000L==explicit/60_000L;
    }

    private static long reminderMillis(String localDateTime,ZoneId zone) {
        try {return LocalDateTime.parse(localDateTime).atZone(zone).toInstant().toEpochMilli();}
        catch(DateTimeException ignored) {return 0;}
    }

    // V4 backups contain tracking data but never embedded EPUB chapter files.
    static String clip(String s,int n) {
        return s.substring(0,Math.min(n,s.length()));
    }
    void restore(JSONObject src,Set<String> guideIds) {
        if(src.optInt("version")!=1||src.optJSONArray("habits")==null||src.optJSONArray("tasks")==null||src.optJSONObject("logs")==null)throw new IllegalArgumentException("Not an Aretē version 1 backup");
        JSONObject next=fresh();
        Set<String> ids=new HashSet<>();
        JSONArray habits=src.optJSONArray("habits");
        for(int i=0;i<habits.length();i++) {
            JSONObject h=habits.optJSONObject(i);
            if(h==null)continue;
            String id=h.optString("id");
            if(!id.matches("[A-Za-z0-9_-]{1,70}")||!ids.add(id))continue;
            JSONObject v=obj("id",id,"name",clip(h.optString("name","Habit"),100),"target",clip(h.optString("target"),120),"icon",clip(h.optString("icon","check"),24),"time",DailyMath.validTime(h.optString("time"))?h.optString("time"):"","start",DailyMath.validDate(h.optString("start"))?h.optString("start"):today());
            if(DailyMath.validDate(h.optString("end")))put(v,"end",h.optString("end"));
            ItemStyle.restore(h,v);
            array(next,"habits").put(v);
        }
        JSONObject logs=src.optJSONObject("logs");
        Iterator<String> it=logs.keys();
        while(it.hasNext()) {
            String d=it.next();
            JSONArray old=logs.optJSONArray(d);
            if(!DailyMath.validDate(d)||old==null)continue;
            JSONArray clean=new JSONArray();
            Set<String> seen=new HashSet<>();
            for(int j=0;j<old.length();j++) {
                String id=old.optString(j);
                if(ids.contains(id)&&seen.add(id))clean.put(id);
            }
            put(object(next,"logs"),d,clean);
        }
        for(String k:new String[] {
            "tasks","goals","journal","focusSessions","calendarEvents"
        }) {
            JSONArray old=src.optJSONArray(k),out=new JSONArray();
            if(k.equals("calendarEvents")&&old==null) {
                put(next,k,get(k));
                continue;
            }
            if(old!=null)for(int i=0;i<old.length();i++) {
                JSONObject o=old.optJSONObject(i);
                if(o==null)continue;
                String id=o.optString("id");
                if(!id.matches("[A-Za-z0-9_-]{1,70}"))id=Store.id();
                if(k.equals("tasks")||k.equals("calendarEvents")) {
                    JSONObject item=obj("id",id,"name",clip(o.optString("name","Task"),180),
                        "due",DailyMath.validDate(o.optString("due"))?o.optString("due"):today(),
                        "priority",clip(o.optString("priority","Normal"),20),
                        "reminder",clip(o.optString("reminder"),30),"done",k.equals("tasks")&&o.optBoolean("done"));
                    String start=o.optString("calendarStart"), end=o.optString("calendarEnd");
                    if(DailyMath.validTime(start)) {
                        put(item,"calendarStart",start);
                        if(DailyMath.validTime(end)&&end.compareTo(start)>0)put(item,"calendarEnd",end);
                    }
                    put(item,"calendarNotes",clip(o.optString("calendarNotes"),5000));
                    if(o.has("calendarImportant"))put(item,"calendarImportant",o.optBoolean("calendarImportant"));
                    ItemStyle.restore(o,item);
                    if(item.optBoolean("done")&&DailyMath.validDate(o.optString("completedOn")))
                        put(item,"completedOn",o.optString("completedOn"));
                    int repeat=o.optInt(RepeatReminder.MINUTES);
                    long anchor=o.optLong(RepeatReminder.ANCHOR);
                    if(k.equals("tasks")&&!item.optBoolean("done")&&RepeatReminder.valid(anchor,repeat)) {
                        put(item,RepeatReminder.MINUTES,repeat);
                        put(item,RepeatReminder.ANCHOR,anchor);
                        item.remove("reminder");
                    }
                    out.put(item);
                }
                else if(k.equals("goals"))out.put(obj("id",id,"name",clip(o.optString("name"),200),"why",clip(o.optString("why"),500),"target",Math.max(1,Math.min(100000,o.optInt("target",1))),"count",Math.max(0,Math.min(100000,o.optInt("count"))),"unit",clip(o.optString("unit"),40),"due",clip(o.optString("due"),10)));
                else if(k.equals("journal"))out.put(obj("id",id,"title",clip(o.optString("title"),200),"date",DailyMath.validDate(o.optString("date"))?o.optString("date"):today(),"text",clip(o.optString("text"),10000)));
                else if(DailyMath.validDate(o.optString("date"))&&o.optInt("minutes")>0&&o.optInt("minutes")<=180)out.put(obj("date",o.optString("date"),"minutes",o.optInt("minutes")));
            }
            put(next,k,out);
        }
        JSONArray l=src.optJSONArray("lessons"),clean=new JSONArray();
        if(l!=null)for(int i=0;i<l.length();i++)if(l.opt(i) instanceof String)clean.put(clip(l.optString(i),100));
        put(next,"lessons",clean);
        String p=src.optString("philosopher");
        put(next,"philosopher",guideIds.contains(p)?p:"marcus");
        put(next,"font",Math.max(15,Math.min(28,src.optInt("font",20))));
        put(next,"reviewTime",DailyMath.validTime(src.optString("reviewTime"))?src.optString("reviewTime"):"");
        put(next,"reducedMotion",src.optBoolean("reducedMotion"));
        put(next,"batterySaver",src.optBoolean("batterySaver"));
        TodayBoard layout=new TodayBoard(src.has("todayOrder")||src.has("todayHidden")?src:data);
        layout.write(next);
        put(next,"books",get("books"));
        data=next;
        save();
        AuraMemory.clear(context);
    }
}
