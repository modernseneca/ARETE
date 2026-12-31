package org.arete.discipline;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Refresh from planner saves, clock changes and permission changes, even when no Activity is open. */
final class LauncherWidgets {
    private LauncherWidgets() {}
    static final String EXTRA_DESTINATION = "org.arete.discipline.extra.WIDGET_DESTINATION";
    static final String EXTRA_EVENT_ID = "org.arete.discipline.extra.WIDGET_EVENT_ID";
    static final String EXTRA_EVENT_DAY = "org.arete.discipline.extra.WIDGET_EVENT_DAY";
    static final ExecutorService READER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object REFRESH_TOKEN = new Object();

    static void refresh(Context c) {
        Context app=c.getApplicationContext();
        MAIN.post(()->{
            MAIN.removeCallbacksAndMessages(REFRESH_TOKEN);
            MAIN.postAtTime(()->refreshBroadcast(app,null),REFRESH_TOKEN,SystemClock.uptimeMillis()+160);
        });
    }

    static void refreshBroadcast(Context c,BroadcastReceiver.PendingResult result) {
        Context app=c.getApplicationContext();
        READER.execute(()->{
            try {
                LauncherWidgetHealth.prune(app,MistWidgets.hasRest(app));
                MistWidgets.refreshAll(app,AppWidgetManager.getInstance(app));
            }
            finally { if(result!=null)result.finish(); }
        });
    }

    static void cacheHealth(Context c,HealthTilesData.Snapshot snapshot,ZonedDateTime observedAt) {
        if(MistWidgets.hasRest(c)) {
            LauncherWidgetHealth.cache(c,snapshot,observedAt,true);
            refresh(c);
        }
    }
}
