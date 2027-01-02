package org.arete.discipline;

import android.Manifest;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.widget.Toast;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** One opt-in, quiet planning prompt per local day, independent of time-critical alerts. */
public final class DailyPlanningReminder extends BroadcastReceiver {
    static final int PERMISSION_REQUEST = 212;
    private static final String CHANNEL = "arete_daily_planning";
    private static final String MINUTE = "minuteOfDay";
    private static final String LAST = "lastLocalDay";
    private static final String TRIGGER = "plannedAt";
    private static final long LIFETIME = TimeUnit.MINUTES.toMillis(90);

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE);
    }

    static String summary(Context context) {
        int minute = preferences(context).getInt(MINUTE, -1);
        if (minute < 0) return "Off";
        return (allowed(context) ? "Daily around " : "Notifications off · ")
            + clock(context, LocalTime.ofSecondOfDay(minute * 60L));
    }

    static void configure(CalendarActivity owner, Runnable changed) {
        int selected = preferences(owner).getInt(MINUTE, -1);
        int start = selected < 0 ? 8 * 60 : selected;
        TimePickerSheet.show(owner, "Daily planning reminder", LocalTime.ofSecondOfDay(start * 60L),
            selected < 0 ? null : "Turn off", time -> {
                if (time == null) {
                    preferences(owner).edit().remove(MINUTE).apply();
                    cancel(owner);
                    changed.run();
                    return;
                }
                preferences(owner).edit().putInt(MINUTE, time.toSecondOfDay() / 60).apply();
                ensureChannel(owner);
                changed.run();
                if (Build.VERSION.SDK_INT >= 33 && owner.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    owner.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION_REQUEST);
                } else {
                    permissionResult(owner);
                }
            });
    }

    static void permissionResult(CalendarActivity owner) {
        if (!preferences(owner).contains(MINUTE)) return;
        refresh(owner);
        if (allowed(owner) || owner.isFinishing() || owner.isDestroyed()) return;
        new AlertDialog.Builder(owner).setTitle("Notifications are off")
            .setMessage("Your time is saved. Allow daily planning notifications to receive a quiet reminder.")
            .setNegativeButton("Later", null)
            .setPositiveButton("Open settings", (dialog, which) -> {
                Intent settings = new Intent(AlarmOptions.notifications(owner)
                    ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, owner.getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL);
                try {
                    owner.startActivity(settings);
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    Toast.makeText(owner, "Open Settings → Apps → Aretē → Notifications.", Toast.LENGTH_LONG).show();
                }
            }).show();
    }

    private static void ensureChannel(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Daily planning", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("A quiet prompt to choose or revisit your next task");
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private static boolean allowed(Context context) {
        return AlarmOptions.notifications(context) && AlarmOptions.channelEnabled(context, CHANNEL);
    }

    private static PendingIntent alarm(Context context, long trigger) {
        Intent intent = new Intent(context, DailyPlanningReminder.class).putExtra(TRIGGER, trigger);
        return PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void cancel(Context context) {
        preferences(context).edit().remove(TRIGGER).apply();
        context.getSystemService(AlarmManager.class).cancel(alarm(context, 0));
        context.getSystemService(NotificationManager.class).cancel(CHANNEL, 1);
    }

    // Android's inexact delivery window can span midnight. Validate the queued
    // alarm on its own local day, using the same DST rules as scheduling.
    static ZonedDateTime pending(ZonedDateTime now, int minute, String lastDay, long queued) {
        long age = now.toInstant().toEpochMilli() - queued;
        if (queued <= 0 || age < 0 || age >= LIFETIME) return null;
        ZonedDateTime planned = java.time.Instant.ofEpochMilli(queued).atZone(now.getZone());
        if (planned.toLocalDate().toString().equals(lastDay)) return null;
        LocalTime time = LocalTime.ofSecondOfDay(minute * 60L);
        return planned.toLocalDate().atTime(time).atZone(now.getZone()).equals(planned) ? planned : null;
    }

    static ZonedDateTime next(ZonedDateTime now, int minute, String lastDay, long queued) {
        ZonedDateTime due = pending(now, minute, lastDay, queued);
        if (due != null) return due;
        LocalTime time = LocalTime.ofSecondOfDay(minute * 60L);
        ZonedDateTime today = now.toLocalDate().atTime(time).atZone(now.getZone());
        if (today.isAfter(now) && !lastDay.equals(now.toLocalDate().toString())) return today;
        return now.toLocalDate().plusDays(1).atTime(time).atZone(now.getZone());
    }

    /** Store sync also runs at boot, on package replacement and after local clock or zone changes. */
    static void refresh(Context context) {
        SharedPreferences prefs = preferences(context);
        int minute = prefs.getInt(MINUTE, -1);
        if (minute < 0) return;
        ensureChannel(context);
        if (!allowed(context)) {
            cancel(context);
            return;
        }
        long target = next(ZonedDateTime.now(), minute, prefs.getString(LAST, ""),
            prefs.getLong(TRIGGER, 0)).toInstant().toEpochMilli();
        prefs.edit().putLong(TRIGGER, target).apply();
        // RTC defers to the next wake if asleep. This does not require exact alarm access.
        context.getSystemService(AlarmManager.class).setWindow(AlarmManager.RTC, target,
            TimeUnit.MINUTES.toMillis(15), alarm(context, target));
    }

    @Override public void onReceive(Context context, Intent intent) {
        SharedPreferences prefs = preferences(context);
        int minute = prefs.getInt(MINUTE, -1);
        if (minute < 0) return;
        ZonedDateTime now = ZonedDateTime.now();
        long queued = prefs.getLong(TRIGGER, 0);
        ZonedDateTime planned = pending(now, minute, prefs.getString(LAST, ""), queued);
        if (planned != null && intent.getLongExtra(TRIGGER, 0) == queued && allowed(context)) {
            prefs.edit().putString(LAST, planned.toLocalDate().toString()).apply();
            post(context, now);
        }
        refresh(context);
    }

    private static String clock(Context context, LocalTime time) {
        return DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a",
            Locale.getDefault()).format(time);
    }

    private static String cue(Context context, ZonedDateTime now) {
        if (AuraMemory.read(context, now).suggestion != null)
            return "Aura has a suggestion for today. Open Aretē to see it.";
        LivingPlan plan = new LivingPlan(context, new CalendarStore(context), now);
        if (plan.missed) return "One task could use a new time. Find a spot for it today.";
        if (plan.chosen) return "You picked a first task for today. Ready to start?";
        if (plan.focus != null) {
            if (plan.focus.start != null && plan.focus.start.isAfter(now.toLocalTime())) {
                return "Your next priority is set for " + clock(context, plan.focus.start) + ".";
            }
            return plan.focus.important ? "You marked a task as important. Take the next step."
                : "Pick a time for your next task.";
        }
        if (!plan.upcoming.isEmpty()) return "Your next event starts at " + clock(context, plan.upcoming.get(0).start) + ".";
        return now.getHour() >= 17 ? "Choose what comes first tomorrow." : "What would you like to make time for today?";
    }

    private static void post(Context context, ZonedDateTime now) {
        Intent open = new Intent(context, CalendarActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(LauncherWidgets.EXTRA_DESTINATION, "today");
        PendingIntent today = PendingIntent.getActivity(context, PERMISSION_REQUEST, open,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Today in Aretē").setContentText(cue(context, now))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(today).setAutoCancel(true).setTimeoutAfter(LIFETIME).build();
        try {
            context.getSystemService(NotificationManager.class).notify(CHANNEL, 1, notification);
        } catch (SecurityException revoked) {
            // The user can revoke the permission after delivery was checked.
        }
    }
}
