package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Manual create forms only. A draft is never a calendar record or an alarm. */
final class PlannerDraft {
    private static final String PREFS = "arete_planner_drafts";
    private static final long LIFE = TimeUnit.DAYS.toMillis(7);
    final String key;
    final CalendarStore.Entry entry;
    final int interval;
    final boolean meeting;
    boolean priority;
    final long saved;
    private final int generation;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
    static PlannerDraft start(Context c) {
        return new PlannerDraft(UUID.randomUUID().toString(), null, 0, false, 0, prefs(c).getInt("generation",0));
    }
    private PlannerDraft(String key, CalendarStore.Entry entry, int interval, boolean meeting, long saved, int generation) {
        this.key=key;
        this.entry=entry;
        this.interval=interval;
        this.meeting=meeting;
        this.saved=saved;
        this.generation=generation;
    }
    void keep(Context c,String name,String notes,LocalDate day,LocalTime start,LocalTime end,
              boolean event,boolean meeting,int interval) {
        keep(c,name,notes,day,start,end,event,meeting,interval,false);
    }
    void keep(Context c,String name,String notes,LocalDate day,LocalTime start,LocalTime end,
              boolean event,boolean meeting,int interval,boolean priority) {
        keep(c,name,notes,day,start,end,event,meeting,interval,priority,entry==null?null:entry.style);
    }
    void keep(Context c,String name,String notes,LocalDate day,LocalTime start,LocalTime end,
              boolean event,boolean meeting,int interval,boolean priority,ItemStyle style) {
        SharedPreferences store=prefs(c);
        if(store.getInt("generation",0)!=generation)return;
        if(name.trim().isEmpty()&&notes.trim().isEmpty()) {discard(c);return;}
        JSONObject row=Store.obj("title",name,"notes",notes,"date",day.toString(),
            "start",start==null?"":start.toString(),"end",end==null?"":end.toString(),
            "event",event,"priority",priority,"meeting",meeting,"repeat",event?0:interval,"saved",System.currentTimeMillis());
        if(style!=null)style.write(row);
        store.edit().putString(key,row.toString()).apply();
    }
    void discard(Context c) {prefs(c).edit().remove(key).apply();}
    static void clear(Context c) {
        SharedPreferences store=prefs(c);
        store.edit().clear().putInt("generation",store.getInt("generation",0)+1).apply();
    }
    private static LocalTime time(String s) {return s.isEmpty()?null:LocalTime.parse(s);}
    static List<PlannerDraft> pending(Context c) {
        List<PlannerDraft> drafts=new ArrayList<>();
        SharedPreferences store=prefs(c);
        int generation=store.getInt("generation",0);
        long now=System.currentTimeMillis();
        for(Map.Entry<String,?> raw:store.getAll().entrySet()) {
            if(!(raw.getValue() instanceof String))continue;
            try {
                JSONObject obj=new JSONObject((String)raw.getValue());
                long updated=obj.getLong("saved");
                if(now-updated<LIFE) {
                    CalendarStore.Entry entry=new CalendarStore.Entry(null,obj.getString("title"),
                        LocalDate.parse(obj.getString("date")),time(obj.getString("start")),time(obj.getString("end")),
                        obj.getString("notes"),obj.getBoolean("event"),false)
                        .withStyle(ItemStyle.saved(obj,obj.getBoolean("event")));
                    PlannerDraft draft=new PlannerDraft(raw.getKey(),entry,obj.optInt("repeat"),
                        obj.optBoolean("meeting"),updated,generation);
                    draft.priority=obj.optBoolean("priority");
                    drafts.add(draft);
                    continue;
                }
            }catch(org.json.JSONException|java.time.DateTimeException invalid) {
                // A partially restored form must not block the Add menu.
            }
            store.edit().remove(raw.getKey()).apply();
        }
        drafts.sort((x,y)->Long.compare(y.saved,x.saved));
        return drafts;
    }
}
