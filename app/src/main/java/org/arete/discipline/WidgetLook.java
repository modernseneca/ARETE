package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.widget.RemoteViews;

import java.time.ZonedDateTime;

/** One configuration per placed widget. Preview edits never write to the live widget. */
final class WidgetLook {
    private WidgetLook() {}
    static final int APP=0, PHONE=1, LIGHT=2, DARK=3;
    static final String MODE="lookMode", PANEL="lookPanel", ALPHA="lookOpacity", TINT="lookTint";
    static final int[][] COLORS={
        {0xfff7f4ff,0xffe3ddff,0xff292445,0xff443864},
        {0xfffafafa,0xffeaeafa,0xff131319,0xff24242b},
        {0xfff5fff7,0xffc9ede1,0xff132c2c,0xff204942},
        {0xfffff6f2,0xffffdbd5,0xff361f30,0xff542b43},
        {0xfff1f8ff,0xffc8defe,0xff16263d,0xff244568}
    };
    private static final int[][] TINTS={
        {0,0},
        {R.drawable.mist_stone_light,R.drawable.mist_stone_dark},
        {R.drawable.mist_sage_light,R.drawable.mist_sage_dark},
        {R.drawable.mist_rose_light,R.drawable.mist_rose_dark},
        {R.drawable.mist_ocean_light,R.drawable.mist_ocean_dark}
    };

    static int number(Context c,int id,String key,int fallback) {
        if(c instanceof WidgetSettingsActivity editor && editor.options!=null)
            return editor.options.getInt(key,fallback);
        return MistWidgets.prefs(c,id).getInt(key,fallback);
    }
    static String choice(Context c,int id,String key,String fallback) {
        if(c instanceof WidgetSettingsActivity editor && editor.options!=null)
            return editor.options.getString(key,fallback);
        return MistWidgets.prefs(c,id).getString(key,fallback);
    }
    static boolean flag(Context c,int id,String key,boolean fallback) {
        if(c instanceof WidgetSettingsActivity editor && editor.options!=null)
            return editor.options.getBoolean(key,fallback);
        return MistWidgets.prefs(c,id).getBoolean(key,fallback);
    }
    static boolean dark(Context c,int id,ZonedDateTime now) {
        int style=number(c,id,MODE,APP);
        if(style==PHONE) return (c.getResources().getConfiguration().uiMode &
            Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        if(style==DARK || style==LIGHT) return style==DARK;
        int mode=c.getSharedPreferences("arete_appearance",Context.MODE_PRIVATE).getInt("mode",0);
        return mode==2 || (mode==0 && DayTheme.at(now).dark);
    }
    static void apply(Context c,int id,MistWidgets.Kind kind,RemoteViews views,boolean dark,int width,int height) {
        int surface=kind==MistWidgets.Kind.REVIEW ? R.id.mist_sky : R.id.mist_surface;
        int tint=number(c,id,TINT,0);
        if(tint>0 && tint<TINTS.length) views.setImageViewResource(surface,TINTS[tint][dark?1:0]);
        int percent=flag(c,id,PANEL,true)?number(c,id,ALPHA,100):0;
        // Only the background fades. Text, waveforms and touch controls stay fully opaque.
        views.setInt(surface,"setImageAlpha",Math.round(Math.max(0,Math.min(100,percent))*2.55f));
    }

    static Bundle read(SharedPreferences p) {
        Bundle b=new Bundle();
        b.putInt(MODE,p.getInt(MODE,APP));
        b.putBoolean(PANEL,p.getBoolean(PANEL,true));
        b.putInt(ALPHA,p.getInt(ALPHA,100));
        b.putInt(TINT,p.getInt(TINT,0));
        b.putBoolean("details",p.getBoolean("details",true));
        b.putBoolean("history",p.getBoolean("history",true));
        b.putInt("days",p.getInt("days",5));
        b.putInt("range",p.getInt("range",14));
        b.putString("calendars",p.getString("calendars","all"));
        return b;
    }
    static void save(SharedPreferences p, Bundle b, MistWidgets.Kind kind) {
        SharedPreferences.Editor e=p.edit().putInt(MODE,b.getInt(MODE)).putBoolean(PANEL,b.getBoolean(PANEL))
            .putInt(ALPHA,b.getInt(ALPHA)).putInt(TINT,b.getInt(TINT));
        switch (kind) {
            case TASKS,REVIEW,AURA,BRIEF -> e.putBoolean("details",b.getBoolean("details"));
            case HABIT -> e.putBoolean("history",b.getBoolean("history"));
            case WEEK -> e.putInt("days",b.getInt("days"));
            case GLANCE -> e.putString("calendars",b.getString("calendars")).putInt("range",b.getInt("range"));
            default -> {}
        }
        e.apply();
    }
}
