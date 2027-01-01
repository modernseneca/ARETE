package org.arete.discipline;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.RemoteViews;
import java.time.ZonedDateTime;

/** One provider per launcher entry. Actions are explicit, immutable and scoped to the placed copy. */
public abstract class MistWidgets extends AppWidgetProvider {
    private final Kind kind;
    private MistWidgets(Kind kind) {this.kind=kind;}
    enum Kind {
        WEEK(Week.class,"week",R.string.mist_name_week,R.string.mist_desc_week,332,246),
        TASKS(Tasks.class,"tasks",R.string.mist_name_tasks,R.string.mist_desc_tasks,332,182),
        HABIT(Habit.class,"habit",R.string.mist_name_habit,R.string.mist_desc_habit,332,222),
        AURA(Aura.class,"aura",R.string.mist_name_aura,R.string.mist_desc_aura,332,68),
        REVIEW(Review.class,"review",R.string.mist_name_review,R.string.mist_desc_review,332,96),
        SUNSET(Sunset.class,"sunset",R.string.mist_name_sunset,R.string.mist_desc_sunset,332,154),
        REST(Rest.class,"rest",R.string.mist_name_rest,R.string.mist_desc_rest,332,154),
        GLANCE(Glance.class,"glance",R.string.mist_name_glance,R.string.mist_desc_glance,332,278),
        BRIEF(Brief.class,"brief",R.string.mist_name_brief,R.string.mist_desc_brief,156,64);
        final Class<? extends MistWidgets> type;
        final String key;
        final int name,description,width,height;
        Kind(Class<? extends MistWidgets> type,String key,int name,int description,int width,int height) {
            this.type=type;this.key=key;this.name=name;this.description=description;
            this.width=width;this.height=height;
        }
    }

    public static final class Brief extends MistWidgets {public Brief(){super(Kind.BRIEF);}}
    public static final class Week extends MistWidgets {public Week(){super(Kind.WEEK);}}
    public static final class Tasks extends MistWidgets {public Tasks(){super(Kind.TASKS);}}
    public static final class Habit extends MistWidgets {public Habit(){super(Kind.HABIT);}}
    public static final class Aura extends MistWidgets {public Aura(){super(Kind.AURA);}}
    public static final class Review extends MistWidgets {public Review(){super(Kind.REVIEW);}}
    public static final class Sunset extends MistWidgets {public Sunset(){super(Kind.SUNSET);}}
    public static final class Rest extends MistWidgets {public Rest(){super(Kind.REST);}}
    public static final class Glance extends MistWidgets {public Glance(){super(Kind.GLANCE);}}

    static int ink(boolean dark) {return dark?0xfff8f6ff:0xff201e2c;}
    static int muted(boolean dark) {return dark?0xffc3c0d7:0xff5e5a71;}
    static int accent(boolean dark) {return dark?0xffcfc0ff:0xff5545a1;}
    static int panel(boolean dark) {return dark?R.drawable.mist_frame_night:R.drawable.mist_frame_day;}

    static SharedPreferences prefs(Context c,int id) {
        return c.getSharedPreferences("arete_home_v2_"+id,Context.MODE_PRIVATE);
    }
    private static int[] ids(Context c, AppWidgetManager manager,Kind kind) {
        return manager==null?new int[0]:manager.getAppWidgetIds(new ComponentName(c,kind.type));
    }
    static boolean hasRest(Context c) {return ids(c,AppWidgetManager.getInstance(c),Kind.REST).length!=0;}
    static boolean showSteps(Context c) {
        for(int id:ids(c,AppWidgetManager.getInstance(c),Kind.REST))
            if(prefs(c,id).getBoolean("steps",false))return true;
        return false;
    }
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids) {
        PendingResult result=goAsync();
        Context app=c.getApplicationContext();
        LauncherWidgets.READER.execute(()->{
            try {renderIds(app,manager,kind,ids,ZonedDateTime.now());}
            finally {if(result!=null)result.finish();}
        });
    }
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options) {
        onUpdate(c,m,new int[]{id});
    }
    @Override public void onDeleted(Context c,int[] ids) {
        for(int id:ids)prefs(c,id).edit().clear().apply();
        if(kind==Kind.REST)LauncherWidgets.refresh(c);
    }
    @Override public void onDisabled(Context c) {
        if(kind==Kind.REST){
            LauncherWidgetHealth.prune(c,hasRest(c));
            LauncherWidgets.refresh(c);
        }
    }

    static void refreshAll(Context c,AppWidgetManager m) {
        if(m==null)return;
        ZonedDateTime now=ZonedDateTime.now();
        for(Kind kind:Kind.values())renderIds(c,m,kind,ids(c,m,kind),now);
    }
    static void renderIds(Context c,AppWidgetManager m,Kind kind,int[] ids,ZonedDateTime now) {
        if(ids.length==0)return;

        for(int id:ids) {
            try {
                AppWidgetProviderInfo info=m.getAppWidgetInfo(id);
                if(info==null||!info.provider.equals(new ComponentName(c,kind.type)))continue;
                Bundle b=m.getAppWidgetOptions(id);
                boolean landscape=c.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
                int width=b.getInt(landscape?AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH:AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
                int height=b.getInt(landscape?AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT:AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
                if (width <= 0) width = kind.width;
                if (height <= 0) height = kind.height;
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    android.util.SizeF exact = closestSize(b, width, height);
                    if (exact != null) {
                        width = Math.round(exact.getWidth());
                        height = Math.round(exact.getHeight());
                    }
                }
                boolean dark=WidgetLook.dark(c,id,now);
                m.updateAppWidget(id,render(c,id,kind,now,dark,width,height,false));
            } catch(RuntimeException unavailable) {
                Log.w("AreteWidgets","Refresh failed for "+kind.key,unavailable);
                RemoteViews safe=new RemoteViews(c.getPackageName(),R.layout.mist_fallback);
                safe.setTextViewText(R.id.mist_retry,c.getString(kind.name)+"  ·  Open Aretē");
                safe.setOnClickPendingIntent(R.id.mist_retry,open(c,id,"today",""));
                try {m.updateAppWidget(id,safe);}catch(RuntimeException ignored){ /* Removed during refresh. */ }
            }
        }
    }
    // A launcher's legacy width and height bounds can describe different orientations.
    // Use the nearest real pair when supplied, without duplicating bitmap-heavy RemoteViews.
    @androidx.annotation.RequiresApi(31)
    @SuppressWarnings("deprecation")
    static android.util.SizeF closestSize(Bundle options, int width, int height) {
        java.util.ArrayList<android.util.SizeF> sizes =
            options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
        android.util.SizeF best = null;
        float distance = Float.MAX_VALUE;
        if (sizes != null) for (android.util.SizeF size : sizes) {
            if (size == null || size.getWidth() < 1 || size.getHeight() < 1) continue;
            float delta = Math.abs(size.getWidth()-width) + Math.abs(size.getHeight()-height);
            if (delta < distance) {
                best = size;
                distance = delta;
            }
        }
        return best;
    }

    static RemoteViews render(Context c,int id,Kind kind,ZonedDateTime now,boolean dark,int w,int h,boolean preview) {
        RemoteViews views = switch(kind) {
            case GLANCE -> MistAgenda.render(c,id,now,dark,w,h,preview);
            case WEEK,TASKS,HABIT -> MistPlanner.render(c,id,kind.key,now,dark,w,h,preview);
            case REST,SUNSET -> MistWellness.render(c,id,kind.key,now,dark,w,h,preview);
            case AURA,REVIEW,BRIEF -> MistAura.render(c,id,kind,now,dark,w,h,preview);
        };
        WidgetLook.apply(c,id,kind,views,dark,w,h);
        return views;
    }

    private static Intent unique(Intent in,int id,String action,String value) {
        return in.setData(new Uri.Builder().scheme("arete").authority("home")
            .appendPath(String.valueOf(id)).appendPath(action).appendPath(value==null?"":value).build())
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
    }
    static PendingIntent open(Context c,int id,String destination,String value) {
        Intent in=new Intent().setAction("org.arete.discipline.WIDGET_OPEN")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if("weather".equals(destination))in.setClass(c,WidgetWeatherActivity.class);
        else in.setClassName(c,c.getPackageName()+".MistLaunch");
        in.putExtra(LauncherWidgets.EXTRA_DESTINATION,destination);
        if(value!=null&&!value.isEmpty()) {
            boolean date="agenda".equals(destination)||"addEvent".equals(destination)||"addTask".equals(destination);
            in.putExtra(date?LauncherWidgets.EXTRA_EVENT_DAY:LauncherWidgets.EXTRA_EVENT_ID,value);
        }
        return PendingIntent.getActivity(c,id,unique(in,id,destination,value),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static PendingIntent action(Context c,int id,String key,String value) {
        Intent in=new Intent(c,Tap.class).putExtra("key",key).putExtra("value",value);
        return PendingIntent.getBroadcast(c,id,unique(in,id,key,value),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }

    public static final class Tap extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent in) {
            int id=in.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);
            String key=in.getStringExtra("key"), value=in.getStringExtra("value");
            if(id<1||key==null)return;
            AppWidgetProviderInfo info=AppWidgetManager.getInstance(c).getAppWidgetInfo(id);
            if(info==null)return;
            Kind owner=switch(key) {
                case "selectDay","weekTask" -> Kind.WEEK;
                case "task","taskPage" -> Kind.TASKS;
                case "checkin","habitPage" -> Kind.HABIT;
                case "agendaPage" -> Kind.GLANCE;
                case "hours" -> Kind.SUNSET;
                case "sleep","steps" -> Kind.REST;
                default -> null;
            };
            if(owner==null||!info.provider.equals(new ComponentName(c,owner.type)))return;
            SharedPreferences data=prefs(c,id);
            try {
                switch(key) {
                    case "hours","sleep","steps" -> data.edit().putBoolean(key,!data.getBoolean(key,false)).apply();
                    case "agendaPage" -> MistAgenda.page(c,id,value);
                    default -> MistPlanner.act(c,id,key,value);
                }
            } catch(IllegalArgumentException stale) {
                Log.i("AreteWidgets","Expired widget action");
            }
            LauncherWidgets.refreshBroadcast(c,goAsync());
        }
    }
}
