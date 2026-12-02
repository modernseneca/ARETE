package org.arete.discipline;
import android.content.*;
import org.json.*;
import java.time.*;
import java.util.*;
final class Store {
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
        JSONObject s=obj("version",1,"philosopher","marcus","logs",new JSONObject(),"reviewTime","","reducedMotion",false,"font",20);
        JSONArray a=new JSONArray();
        for(String[] h:new String[][] {
            {
                "reading","Read philosophy","20 minutes","book"
            }, {
                "finance","Trading / finance","Follow my plan","chart"
            }, {
                "exercise","Movement","30 minutes","activity"
            }, {
                "reflection","Evening reflection","5 minutes","moon"
            }
        })a.put(obj("id",h[0],"name",h[1],"target",h[2],"icon",h[3],"time","","start",today()));
        put(s,"habits",a);
        return s;
    }
    void ensure() {
        for(String key:new String[] {
            "habits","tasks","goals","journal","lessons","books","focusSessions"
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
            return;
        }
        a.put(id);
        save();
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
        JSONArray a=get(key);
        for(int i=0;i<a.length();i++) {
            JSONObject o=a.optJSONObject(i);
            if(o!=null&&id.equals(o.optString("id"))) {
                a.remove(i);
                save();
                return;
            }
        }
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
        sync();
    }
    void sync() {
        JSONArray a=new JSONArray();
        String day=today();
        for(JSONObject h:active(LocalDate.now()))if(DailyMath.validTime(h.optString("time")))a.put(obj("id","h-"+h.optString("id"),"title",h.optString("name"),"daily",true,"time",h.optString("time"),"skipDate",done(h.optString("id"),day)?day:""));
        for(JSONObject t:items(get("tasks")))if(!t.optBoolean("done")) {
            try {
                long at=LocalDateTime.parse(t.optString("reminder")).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                if(at>System.currentTimeMillis())a.put(obj("id","t-"+t.optString("id"),"title",t.optString("name"),"daily",false,"at",at));
            }
            catch(Exception ignored) {
            }
        }
        if(DailyMath.validTime(data.optString("reviewTime")))a.put(obj("id","review","title","Evening examination","daily",true,"time",data.optString("reviewTime")));
        if(data.optLong("focusEnd")>System.currentTimeMillis())a.put(obj("id","focus","title","Focus session complete","daily",false,"at",data.optLong("focusEnd")));
        ReminderScheduler.sync(context,a.toString());
    }
    // V4 backups contain tracking data but never embedded EPUB chapter files.
    static String clip(String s,int n) {
        return s.substring(0,Math.min(n,s.length()));
    }
    void restore(JSONObject src,Set<String> guideIds) {
        if(src.optInt("version")!=1||src.optJSONArray("habits")==null||src.optJSONArray("tasks")==null||src.optJSONObject("logs")==null)throw new IllegalArgumentException("Not an Areté version 1 backup");
        JSONObject next=fresh();
        put(next,"habits",new JSONArray());
        Set<String> ids=new HashSet<>();
        for(JSONObject h:items(src.optJSONArray("habits"))) {
            if(ids.size()>=300)break;
            String id=h.optString("id");
            if(!id.matches("[A-Za-z0-9_-]{1,70}")||!ids.add(id))continue;
            JSONObject v=obj("id",id,"name",clip(h.optString("name","Habit"),100),"target",clip(h.optString("target"),120),"icon",clip(h.optString("icon","check"),24),"time",DailyMath.validTime(h.optString("time"))?h.optString("time"):"","start",DailyMath.validDate(h.optString("start"))?h.optString("start"):today());
            if(DailyMath.validDate(h.optString("end")))put(v,"end",h.optString("end"));
            array(next,"habits").put(v);
        }
        JSONObject logs=src.optJSONObject("logs");
        Iterator<String> it=logs.keys();
        int n=0;
        while(it.hasNext()&&n++<4000) {
            String d=it.next();
            JSONArray old=logs.optJSONArray(d);
            if(!DailyMath.validDate(d)||old==null)continue;
            JSONArray clean=new JSONArray();
            Set<String> seen=new HashSet<>();
            for(int j=0;j<Math.min(300,old.length());j++) {
                String id=old.optString(j);
                if(ids.contains(id)&&seen.add(id))clean.put(id);
            }
            put(object(next,"logs"),d,clean);
        }
        for(String k:new String[] {
            "tasks","goals","journal","focusSessions"
        }) {
            JSONArray old=src.optJSONArray(k),out=new JSONArray();
            if(old!=null)for(int i=0;i<Math.min(k.equals("focusSessions")?4000:500,old.length());i++) {
                JSONObject o=old.optJSONObject(i);
                if(o==null)continue;
                String id=o.optString("id",Store.id());
                if(!id.matches("[A-Za-z0-9_-]{1,70}"))id=Store.id();
                if(k.equals("tasks"))out.put(obj("id",id,"name",clip(o.optString("name","Task"),180),"due",DailyMath.validDate(o.optString("due"))?o.optString("due"):today(),"priority",clip(o.optString("priority","Normal"),20),"reminder",clip(o.optString("reminder"),30),"done",o.optBoolean("done")));
                else if(k.equals("goals"))out.put(obj("id",id,"name",clip(o.optString("name"),200),"why",clip(o.optString("why"),500),"target",Math.max(1,Math.min(100000,o.optInt("target",1))),"count",Math.max(0,Math.min(100000,o.optInt("count"))),"unit",clip(o.optString("unit"),40),"due",clip(o.optString("due"),10)));
                else if(k.equals("journal"))out.put(obj("id",id,"title",clip(o.optString("title"),200),"date",DailyMath.validDate(o.optString("date"))?o.optString("date"):today(),"text",clip(o.optString("text"),10000)));
                else if(DailyMath.validDate(o.optString("date"))&&o.optInt("minutes")>0&&o.optInt("minutes")<=180)out.put(obj("date",o.optString("date"),"minutes",o.optInt("minutes")));
            }
            put(next,k,out);
        }
        JSONArray l=src.optJSONArray("lessons"),clean=new JSONArray();
        if(l!=null)for(int i=0;i<Math.min(200,l.length());i++)if(l.opt(i) instanceof String)clean.put(clip(l.optString(i),100));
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
    }
}
