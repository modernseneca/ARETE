package org.arete.discipline;

import android.Manifest;
import android.accounts.AccountManager;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.widget.Toast;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** User-authorized Android calendar and Health Connect data for the selected day. */
final class LifeConnections {
    private static final int CHOOSE_GOOGLE=201, READ_CALENDAR=202, READ_HEALTH=203;
    private final Activity owner;
    private final Runnable changed;
    private final SharedPreferences preferences;
    private final DeviceCalendar calendar;
    private final ExecutorService reader=Executors.newSingleThreadExecutor();
    private final ContentObserver calendarObserver=new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            gridRange=null;
            loadCalendar(day);
        }
    };
    private LocalDate day=LocalDate.now();
    private boolean observing,closed;
    private ZoneId readyCalendarZone;
    private long revision,healthRevision;
    private List<DeviceCalendar.Occurrence> occurrences=new ArrayList<>();
    private GridRange gridRange;
    private List<DeviceCalendar.Occurrence> gridOccurrences=Collections.emptyList();
    private HealthTilesData.Snapshot health=new HealthTilesData.Snapshot(null,null,null);

    private record GridRange(LocalDate first,LocalDate last,ZoneId zone,Set<Long> calendars) {}

    LifeConnections(Activity owner,Runnable changed) {
        this.owner=owner;
        this.changed=changed;
        calendar=new DeviceCalendar(owner);
        preferences=preferences(owner);
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("arete_connections",Context.MODE_PRIVATE);
    }

    List<DeviceCalendar.Occurrence> events() {return occurrences;}

    List<DeviceCalendar.Occurrence> gridEvents(LocalDate first,LocalDate last) {
        Set<Long> ids=selection();
        if(closed||ids.isEmpty()||!calendar.hasPermission())return Collections.emptyList();
        GridRange next=new GridRange(first,last,ZoneId.systemDefault(),ids);
        if(!next.equals(gridRange)) {
            gridRange=next;
            gridOccurrences=occurrences;
            reader.execute(()-> {
                List<DeviceCalendar.Occurrence> result;
                try {result=calendar.between(first,last,next.zone(),ids);}
                catch(RuntimeException unavailable) {return;}
                owner.runOnUiThread(()-> {
                    if(closed||gridRange!=next)return;
                    gridOccurrences=result;
                    changed.run();
                });
            });
        }
        return gridOccurrences;
    }

    boolean availabilityReady(LocalDate selected) {
        return selection().isEmpty()||calendar.hasPermission()&&day.equals(selected)&&ZoneId.systemDefault().equals(readyCalendarZone);
    }
    HealthTilesData.Snapshot health() {return health;}
    String account() {return preferences.getString("googleAccount","");}
    boolean calendarLinked() {return calendar.hasPermission()&&!selection().isEmpty();}
    boolean calendarNeedsAccess() {return !calendar.hasPermission()&&!selection().isEmpty();}
    boolean healthAvailable() {return HealthTilesData.isAvailable(owner);}

    String name() {return displayName(owner);}

    static String displayName(Context context) {
        SharedPreferences profile=preferences(context);
        String saved=profile.getString("displayName","").trim();
        if(!saved.isEmpty())return saved;
        String accountName=AreteAccounts.displayName(context);
        if(!accountName.isEmpty())return accountName;
        String account=profile.getString("googleAccount","");
        if(account.isEmpty())return "";
        String prefix=account.split("@",2)[0].split("[._+0-9-]",2)[0].trim();
        if(prefix.isEmpty())return "";
        return prefix.substring(0,1).toUpperCase(java.util.Locale.getDefault())+prefix.substring(1);
    }

    void name(String value) {setDisplayName(owner,value);}

    static void setDisplayName(Context context,String value) {
        preferences(context).edit().putString("displayName",Store.clip(value.trim(),60)).apply();
    }

    void foreground(LocalDate day) {
        gridRange=null;
        if(calendarLinked()&&!observing) {
            try {
                owner.getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI,true,calendarObserver);
                observing=true;
            } catch(SecurityException ignored) {}
        }
        loadCalendar(day);
        loadHealth();
        LauncherWidgets.refresh(owner);
    }

    void background() {
        if(observing)owner.getContentResolver().unregisterContentObserver(calendarObserver);
        observing=false;
    }

    void close() {
        background();
        closed=true;
        reader.shutdownNow();
    }

    void loadCalendar(LocalDate selectedDay) {
        if(closed)return;
        if(!day.equals(selectedDay)||!calendarLinked()) {
            occurrences=new ArrayList<>();
            readyCalendarZone=null;
        }
        day=selectedDay;
        long ticket=++revision;
        if(!calendarLinked())return;
        Set<Long> ids=selection();
        ZoneId zone=ZoneId.systemDefault();
        reader.execute(()-> {
            List<DeviceCalendar.Occurrence> result=calendar.on(selectedDay,zone,ids);
            owner.runOnUiThread(()-> {
                if(closed||ticket!=revision)return;
                occurrences=result;
                readyCalendarZone=zone;
                LauncherWidgets.refresh(owner);
                changed.run();
            });
        });
    }

    /** Re-read the selected calendars immediately before previewing or confirming a plan. */
    void planningEvents(LocalDate first,LocalDate last,ZoneId zone,
                        Consumer<List<DeviceCalendar.Occurrence>> ready) {
        if(closed)return;
        Set<Long> ids=selection();
        if(ids.isEmpty()) {ready.accept(Collections.emptyList());return;}
        reader.execute(()-> {
            List<DeviceCalendar.Occurrence> result;
            try {result=calendar.forPlanning(first,last,zone,ids);}
            catch(RuntimeException unavailable) {result=null;}
            List<DeviceCalendar.Occurrence> events=result;
            owner.runOnUiThread(()-> {
                if(closed)return;
                boolean current=zone.equals(ZoneId.systemDefault())&&ids.equals(selection())&&calendar.hasPermission();
                ready.accept(current?events:null);
            });
        });
    }

    void loadHealth() {
        long ticket=++healthRevision;
        ZonedDateTime observedAt=ZonedDateTime.now();
        HealthTilesData.read(owner,result-> {
            if(closed||ticket!=healthRevision)return;
            health=result;
            LauncherWidgets.cacheHealth(owner,result,observedAt);
            changed.run();
        });
    }

    void chooseGoogle() {
        try {
            Intent choose=AccountManager.newChooseAccountIntent(null,null,new String[]{"com.google"},
                "Choose the Google account whose calendars you want to see in Aretē",null,null,null);
            owner.startActivityForResult(choose,CHOOSE_GOOGLE);
        } catch(ActivityNotFoundException error) {
            message("This device does not have a Google account picker");
        }
    }

    boolean activityResult(int request,int result,Intent data) {
        if(request!=CHOOSE_GOOGLE)return false;
        if(result==Activity.RESULT_OK&&data!=null&&"com.google".equals(data.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE))) {
            String chosen=data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
            if(chosen!=null&&!chosen.isEmpty()) {
                preferences.edit().putString("googleAccount",chosen).remove("calendarIds").apply();
                LauncherWidgets.refresh(owner);
                updateLinkedAlarms();
                occurrences=new ArrayList<>();
                connectCalendar();
                changed.run();
            }
        }
        return true;
    }

    void disconnect() {
        preferences.edit().remove("googleAccount").remove("calendarIds").apply();
        LauncherWidgets.refresh(owner);
        updateLinkedAlarms();
        occurrences=new ArrayList<>();
        background();
        loadCalendar(day);
        changed.run();
    }

    void connectCalendar() {
        if(!calendar.hasPermission()) {
            new AlertDialog.Builder(owner).setTitle("Connect your calendar?")
                .setMessage("Aretē can read events to show what’s coming up and find free time. "
                    +"After you allow access, choose which calendars to use. You can keep planning without connecting one.")
                .setNegativeButton("Not now",null)
                .setPositiveButton("Continue",(dialog,which)->
                    owner.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},READ_CALENDAR))
                .show();
            return;
        }
        showCalendars();
    }

    void connectHealth() {
        if(!healthAvailable()) {
            message("Health tiles need Health Connect on Android 14 or later");
            return;
        }
        String[] missing=HealthTilesData.missingPermissions(owner);
        if(missing.length>0) {
            new AlertDialog.Builder(owner).setTitle("Connect Health Connect?")
                .setMessage("Aretē can read your steps, sleep and exercise totals from Health Connect. "
                    +"It shows them alongside your plans and can include them in optional spoken reviews generated on this phone.\n\n"
                    +"Access is optional and read-only. The information stays on this device.")
                .setNegativeButton("Not now",null)
                .setPositiveButton("Continue",(dialog,which)->owner.requestPermissions(missing,READ_HEALTH))
                .show();
            return;
        }
        Intent manage=new Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS")
            .putExtra(Intent.EXTRA_PACKAGE_NAME,owner.getPackageName());
        open(manage,"Open Health Connect in Android settings to manage access");
    }

    boolean permissionsResult(int request) {
        if(request==READ_CALENDAR) {
            if(calendar.hasPermission())showCalendars();
            else changed.run();
            return true;
        }
        if(request==READ_HEALTH) {
            loadHealth();
            return true;
        }
        return false;
    }

    private void showCalendars() {
        String account=account();
        Set<Long> current=selection();
        reader.execute(()-> {
            List<DeviceCalendar.Source> sources=new ArrayList<>(calendar.calendars());
            if(!account.isEmpty())sources.removeIf(source->!account.equalsIgnoreCase(source.account)||!"com.google".equals(source.accountType));
            owner.runOnUiThread(()-> {
                if(closed||!account.equals(account()))return;
                if(sources.isEmpty()) {
                    String text=account.isEmpty()?"Add a calendar account on this phone and enable its calendar sync.":
                        "Calendar sync for the chosen Google account has not supplied any calendars yet.";
                    new AlertDialog.Builder(owner).setTitle("No calendars available").setMessage(text)
                        .setPositiveButton("OK",null).show();
                    return;
                }
                String[] labels=new String[sources.size()];
                boolean[] chosen=new boolean[sources.size()];
                for(int i=0;i<sources.size();i++) {
                    DeviceCalendar.Source entry=sources.get(i);
                    labels[i]=entry.name;
                    chosen[i]=current.contains(entry.id);
                }
                AlertDialog picker=new AlertDialog.Builder(owner).setTitle("Choose calendars")
                    .setMultiChoiceItems(labels,chosen,(dialog,which,checked)->chosen[which]=checked)
                    .setNeutralButton("Clear all",null)
                    .setNegativeButton("Cancel",null).setPositiveButton("Connect",(dialog,which)-> {
                        Set<String> ids=new HashSet<>();
                        for(int i=0;i<chosen.length;i++)if(chosen[i])ids.add(Long.toString(sources.get(i).id));
                        preferences.edit().putStringSet("calendarIds",ids).apply();
                        updateLinkedAlarms();
                        occurrences=new ArrayList<>();
                        readyCalendarZone=null;
                        foreground(day);
                        changed.run();
                    }).show();
                picker.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                    for(int i=0;i<chosen.length;i++) {
                        chosen[i]=false;
                        picker.getListView().setItemChecked(i,false);
                    }
                });
            });
        });
    }

    void openEvent(DeviceCalendar.Occurrence item,boolean edit) {
        open(edit?calendar.edit(item):calendar.view(item),"No calendar app can open this event");
    }

    void saveToDevice(CalendarStore.Entry event) {
        open(calendar.insert(event,ZoneId.systemDefault(),null),"No calendar app can add this event");
    }

    private void updateLinkedAlarms() {
        if(AlarmOptions.enabled(owner,AlarmOptions.LINKED))LinkedAlarmJob.update(owner);
    }

    private Set<Long> selection() {return selectedCalendars(owner);}

    static Set<Long> selectedCalendars(Context context) {
        Set<Long> ids=new HashSet<>();
        for(String value:preferences(context).getStringSet("calendarIds",Collections.emptySet())) {
            try {ids.add(Long.valueOf(value));} catch(NumberFormatException ignored) {}
        }
        return ids;
    }

    private void open(Intent intent,String failure) {
        try {owner.startActivity(intent);} catch(ActivityNotFoundException|SecurityException error) {message(failure);}
    }

    private void message(String text) {Toast.makeText(owner,text,Toast.LENGTH_LONG).show();}
}
