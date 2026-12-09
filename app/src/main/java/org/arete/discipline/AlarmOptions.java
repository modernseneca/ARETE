package org.arete.discipline;

import android.app.AlarmManager;
import android.app.ActivityManager;
import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.os.Build;

final class AlarmOptions {
    static final String STARTS = "timed_starts";
    static final String ENDS = "event_ends";
    static final String FULL_SCREEN = "full_screen";
    static final String TITLES = "lock_screen_titles";
    static final String LINKED = "linked_starts";

    private AlarmOptions() {}

    static boolean enabled(Context context,String option) {
        return preferences(context).getBoolean(option,STARTS.equals(option)||FULL_SCREEN.equals(option));
    }

    static void set(Context context,String option,boolean enabled) {
        preferences(context).edit().putBoolean(option,enabled).apply();
        if (LINKED.equals(option)) LinkedAlarmJob.update(context);
        else if (STARTS.equals(option)||ENDS.equals(option)) {
            new Store(context).sync();
            if(ENDS.equals(option)&&enabled(context,LINKED))LinkedAlarmJob.update(context);
        }
    }

    static boolean exact(Context context) {
        AlarmManager manager=context.getSystemService(AlarmManager.class);
        return manager!=null&&(Build.VERSION.SDK_INT<31||manager.canScheduleExactAlarms());
    }

    static boolean fullScreenPermission(Context context) {
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        return manager!=null&&(Build.VERSION.SDK_INT<34||manager.canUseFullScreenIntent());
    }

    static boolean notifications(Context context) {
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        return manager!=null&&manager.areNotificationsEnabled();
    }

    static boolean channelEnabled(Context context,String id) {
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        NotificationChannel channel=manager.getNotificationChannel(id);
        if(channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;
        if(Build.VERSION.SDK_INT>=28&&channel.getGroup()!=null) {
            NotificationChannelGroup group=manager.getNotificationChannelGroup(channel.getGroup());
            if(group!=null&&group.isBlocked())return false;
        }
        return true;
    }

    static boolean channelHighPriority(Context context,String id) {
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        NotificationChannel channel=manager.getNotificationChannel(id);
        return channel!=null&&channel.getImportance()>=NotificationManager.IMPORTANCE_HIGH
            &&channelEnabled(context,id);
    }

    static boolean alarmSounds(Context context) {
        NotificationChannel channel=context.getSystemService(NotificationManager.class)
            .getNotificationChannel(ReminderScheduler.alertChannelId(context));
        if(channel==null||channel.getImportance()<NotificationManager.IMPORTANCE_DEFAULT||channel.getSound()==null)return false;
        int type=RingtoneManager.getDefaultType(channel.getSound());
        return type<0||RingtoneManager.getActualDefaultRingtoneUri(context,type)!=null;
    }

    static boolean restricted(Context context) {
        ActivityManager manager=context.getSystemService(ActivityManager.class);
        return Build.VERSION.SDK_INT>=28&&manager!=null&&manager.isBackgroundRestricted();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("arete_alert_choices",Context.MODE_PRIVATE);
    }
}
