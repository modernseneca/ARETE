package org.arete.discipline;

import android.app.Instrumentation;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import org.arete.discipline.MistWidgets.Kind;
import org.json.JSONArray;


import java.time.LocalDate;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

/** Optional integration test for an isolated emulator with appwidget grantbind enabled. */
final class WidgetHostChecks {
    private final Instrumentation tests;
    private final Context c;
    private final AppWidgetManager manager;
    private final AppWidgetHost host;
    private final EnumMap<Kind, Integer> ids = new EnumMap<>(Kind.class);
    private final EnumMap<Kind, AppWidgetHostView> views = new EnumMap<>(Kind.class);

    private WidgetHostChecks(Instrumentation tests) throws Exception {
        this.tests = tests;
        c = tests.getTargetContext();
        manager = AppWidgetManager.getInstance(c);
        host = main(() -> new AppWidgetHost(c, 0x4d490000 | (android.os.Process.myPid() & 0xffff)));
    }

    static void run(Instrumentation tests) throws Exception {
        new WidgetHostChecks(tests).exercise();
    }

    private void exercise() throws Exception {
        Store previous = new Store(c);
        LocalDate today = LocalDate.now();
        SharedPreferences sky = c.getSharedPreferences("arete_widget_outdoors", Context.MODE_PRIVATE);
        Map<String, ?> originalSky = sky.getAll();
        LocalDate selected = today.plusDays(1);
        try {
            Store fixture = new Store(c);
            fixture.data = Store.fresh();
            fixture.get("habits").put(Store.obj("id", "walk", "name", "Walk", "start", today.toString()));
            fixture.get("habits").put(Store.obj("id", "read", "name", "Read", "start", today.toString()));
            fixture.save();
            CalendarStore calendar = new CalendarStore(c);
            CalendarStore.Entry task = calendar.save(new CalendarStore.Entry(null, "Call Leo", today, null, null,
                "", false, false), 20);
            calendar.save(new CalendarStore.Entry(null, "Check-in", selected, null, null, "", true, false));
            fakeWeather(sky);
            main(() -> { host.startListening(); return null; });
            for (Kind kind : Kind.values()) bind(kind);
            for (Kind kind : Kind.values()) {
                await("first update for " + kind.key, () -> ready(kind));
                check(views.get(kind).getAppWidgetId() == ids.get(kind), kind.key + " host ID");
            }

            main(()->{
                View list=views.get(Kind.TASKS).findViewById(R.id.mist_tasks_rows);
                View firstRow=views.get(Kind.TASKS).findViewById(R.id.mist_task_0);
                float dp=c.getResources().getDisplayMetrics().density;
                int w=Math.round(dp*350),h=Math.round(dp*222);
                View placed=views.get(Kind.TASKS);
                placed.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
                placed.layout(0,0,w,h);
                check(firstRow.getTop()<=dp*2 && firstRow.getHeight()>0 && list.getHeight()>firstRow.getHeight(),"single task starts at top");
                return null;
            });
            click(Kind.WEEK, R.id.mist_day_3);
            await("calendar date and appointment", () ->
                selected.toString().equals(prefs(Kind.WEEK).getString("selected", "")) &&
                text(Kind.WEEK, R.id.mist_week_title).equals("Check-in") &&
                text(Kind.WEEK, R.id.mist_week_reset).equals("Today"));
            click(Kind.WEEK, R.id.mist_week_reset);
            await("return to today", () -> today.toString().equals(prefs(Kind.WEEK).getString("selected", ""))
                && text(Kind.WEEK, R.id.mist_week_title).equals("Call Leo"));
            for (Kind kind : new Kind[]{Kind.WEEK,Kind.TASKS}) {
                for (int control : new int[]{R.id.mist_action_add,R.id.mist_action_call}) {
                    check(main(() -> views.get(kind).findViewById(control).hasOnClickListeners()),
                        "pinned action " + kind + " " + control);
                }
            }
            click(Kind.WEEK, R.id.mist_week_mark);
            await("week completion", () -> text(Kind.WEEK, R.id.mist_week_reset).equals("Undo")
                && text(Kind.TASKS, R.id.mist_task_count).equals("1 of 1 done"));
            click(Kind.WEEK, R.id.mist_week_reset);
            await("week undo", () -> text(Kind.WEEK, R.id.mist_week_title).equals("Call Leo")
                && text(Kind.TASKS, R.id.mist_task_count).equals("0 of 1 done"));

            long anchor = calendar.nextRepeatReminder(task.id);
            click(Kind.TASKS, R.id.mist_task_0);
            await("complete task", () -> text(Kind.TASKS, R.id.mist_task_count).equals("1 of 1 done"));
            check(calendar.find(task.id).done && calendar.repeatReminder(task.id) == 0, "stop repeat on completion");
            click(Kind.TASKS, R.id.mist_task_0);
            await("undo task", () -> text(Kind.TASKS, R.id.mist_task_count).equals("0 of 1 done"));
            check(!calendar.find(task.id).done && calendar.nextRepeatReminder(task.id) == anchor && anchor > 0,
                "restore exact repeat anchor");

            CalendarStore.Entry second = calendar.save(new CalendarStore.Entry(null, "Next action",today,
                null,null,"",false,false));
            LauncherWidgets.refresh(c);
            await("next task prepared", () -> text(Kind.TASKS,R.id.mist_task_count).equals("0 of 2 done"));
            await("tasks stacked in entry order",()->{
                android.view.ViewGroup list=views.get(Kind.TASKS).findViewById(R.id.mist_tasks_rows);
                return list.getChildCount()==2 && "Call Leo".equals(text(Kind.TASKS,R.id.mist_task_name_0))
                    && "Next action".contentEquals(((TextView)list.getChildAt(1).findViewById(R.id.mist_task_name_0)).getText());
            });
            String before = textOnMain(Kind.TASKS,R.id.mist_task_name_0);
            click(Kind.TASKS, R.id.mist_task_0);
            await("advance to next task", () -> !before.equals(text(Kind.TASKS,R.id.mist_task_name_0))
                && views.get(Kind.TASKS).findViewById(R.id.mist_task_undo).getVisibility()==View.VISIBLE);
            click(Kind.TASKS, R.id.mist_task_undo);
            await("undo with another pending", () -> text(Kind.TASKS,R.id.mist_task_count).equals("0 of 2 done"));
            String beforeWeek = textOnMain(Kind.WEEK,R.id.mist_week_title);
            resizeWeek(121, 1);
            click(Kind.WEEK, R.id.mist_week_mark);
            await("compact completion shows next item", () ->
                !beforeWeek.equals(text(Kind.WEEK, R.id.mist_week_title))
                && views.get(Kind.WEEK).findViewById(R.id.mist_week_undo).getVisibility()==View.VISIBLE);
            click(Kind.WEEK, R.id.mist_week_undo);
            await("compact undo", () -> text(Kind.WEEK, R.id.mist_week_title).equals(beforeWeek));
            java.util.List<String> more = new java.util.ArrayList<>();
            for (int i=0; i<3; i++) more.add(calendar.save(new CalendarStore.Entry(null, "Meeting "+i,
                today,null,null,"",true,false)).id);
            resizeWeek(246, 3);
            resizeWeek(330, 5);
            resizeWeek(154, 1);
            for (String entry : more) calendar.remove(entry);
            calendar.remove(second.id);
            LauncherWidgets.refresh(c);

            check(textOnMain(Kind.HABIT,R.id.mist_habit_name).equals("Walk"), "first habit is visible");
            click(Kind.HABIT, R.id.mist_habit_log);
            await("log habit", () -> text(Kind.HABIT, R.id.mist_habit_count).equals("1 of 2 done"));
            check(new Store(c).done("walk", today.toString()), "persist habit");
            click(Kind.HABIT, R.id.mist_habit_log);
            await("undo habit", () -> text(Kind.HABIT, R.id.mist_habit_count).equals("0 of 2 done"));
            check(!new Store(c).done("walk", today.toString()), "undo persisted habit");

            click(Kind.SUNSET, R.id.mist_sky_toggle);
            await("show hourly", () -> prefs(Kind.SUNSET).getBoolean("hours", false)
                && text(Kind.SUNSET, R.id.mist_sky_mode).startsWith("Daylight")
                && text(Kind.SUNSET, R.id.mist_sky_temp0).contains("22"));
            click(Kind.SUNSET, R.id.mist_sky_toggle);
            await("show daylight", () -> text(Kind.SUNSET, R.id.mist_sky_mode).startsWith("Hourly"));

            for (boolean sleep : new boolean[]{true, false}) {
                String key = sleep ? "sleep" : "steps";
                int button = sleep ? R.id.mist_sleep_toggle : R.id.mist_steps_toggle;
                int value = sleep ? R.id.mist_sleep_value : R.id.mist_steps_value;
                check(textOnMain(Kind.REST, value).equals("Tap to show"), "private by default " + key);
                click(Kind.REST, button);
                await("reveal " + key, () -> prefs(Kind.REST).getBoolean(key, false)
                    && !text(Kind.REST, value).equals("Tap to show"));
                click(Kind.REST, button);
                await("hide " + key, () -> !prefs(Kind.REST).getBoolean(key, true)
                    && text(Kind.REST, value).equals("Tap to show"));
            }

            await("agenda shows appointment", () -> text(Kind.GLANCE,R.id.mist_agenda_title).equals("Check-in"));
            for (int i=0; i<9; i++) more.add(calendar.save(new CalendarStore.Entry(null,"Later "+i,
                today.plusDays(i+2),null,null,"",true,false)).id);
            LauncherWidgets.refresh(c);
            await("more dates", () -> views.get(Kind.GLANCE).findViewById(R.id.mist_agenda_next).getVisibility()==View.VISIBLE);
            click(Kind.GLANCE,R.id.mist_agenda_next);
            await("next events", () -> text(Kind.GLANCE,R.id.mist_agenda_title).startsWith("Later"));
            click(Kind.GLANCE,R.id.mist_agenda_prev);
            await("earlier events", () -> text(Kind.GLANCE,R.id.mist_agenda_title).equals("Check-in"));
            check(!prefs(Kind.REST).contains("agendaPage") && !prefs(Kind.WEEK).contains("steps"),
                "actions remain scoped to the bound provider");
            launchChecks(today,selected);
        } finally {
            try {
                main(() -> { host.stopListening(); return null; });
            } finally {
                try {
                    for (int id : ids.values()) {
                        host.deleteAppWidgetId(id);
                        MistWidgets.prefs(c, id).edit().clear().apply();
                    }
                } finally {
                    restoreWeather(sky, originalSky);
                    previous.save();
                }
            }
        }
    }

    private void resizeWeek(int height, int rows) throws Exception {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            // Include a second landscape size and slightly imprecise legacy bounds.
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height + 5);
            java.util.ArrayList<android.util.SizeF> sizes = new java.util.ArrayList<>();
            sizes.add(new android.util.SizeF(510, 112));
            sizes.add(new android.util.SizeF(332, height));
            options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes);
            check(MistWidgets.closestSize(options,332,height+5).getHeight()==height, "exact size");
        }
        manager.updateAppWidgetOptions(ids.get(Kind.WEEK), options);
        await("resize to " + rows + " rows", () -> {
            android.view.ViewGroup list = views.get(Kind.WEEK).findViewById(R.id.mist_week_rows);
            View header = views.get(Kind.WEEK).findViewById(R.id.mist_week_header);
            return list != null && list.getChildCount()==rows && header != null
                && (header.getVisibility()==View.VISIBLE)==(height>=148);
        });
    }

    // Exercise the actual PendingIntents installed by AppWidgetService, including the private alias.
    private void launchChecks(LocalDate today, LocalDate selected) throws Exception {
        click(Kind.WEEK, R.id.mist_day_3);
        await("appointment day", () -> text(Kind.WEEK,R.id.mist_week_title).equals("Check-in"));
        destination(Kind.WEEK, R.id.mist_week_month, "Show month");
        editor(Kind.WEEK,selected);
        editor(Kind.TASKS,today);
        destination(Kind.WEEK, R.id.mist_week_appointment, "Mark as important");
        destination(Kind.TASKS, R.id.mist_task_body, "Mark as important");
        destination(Kind.TASKS, R.id.mist_task_header, "New task");
        destination(Kind.HABIT, R.id.mist_habit_progress, "New habit");
        destination(Kind.GLANCE, R.id.mist_agenda_event, "Mark as important");
        destination(Kind.GLANCE, R.id.mist_agenda_day, "Show month");
        destination(Kind.GLANCE, R.id.mist_agenda_add, "New item");
        visible("Event",true);
        checkSettings();
        int[] days = {R.id.mist_day_0,R.id.mist_day_1,R.id.mist_day_2,R.id.mist_day_3,
            R.id.mist_day_4,R.id.mist_day_5,R.id.mist_day_6};
        for (int i=0; i<days.length; i++) {
            LocalDate date = today.plusDays(i-3);
            click(Kind.WEEK,days[i]);
            await("weekday " + i, () -> date.toString().equals(prefs(Kind.WEEK).getString("selected",""))
                && text(Kind.WEEK,R.id.mist_week_title).equals(date.equals(today) ? "Call Leo" :
                    date.equals(selected) ? "Check-in" : date.isAfter(selected) ? "Later "+(java.time.temporal.ChronoUnit.DAYS.between(today, date)-2) : "Nothing planned"));
        }
        LocalDate empty = today.minusDays(2);
        click(Kind.WEEK,days[1]);
        await("empty date", () -> empty.toString().equals(prefs(Kind.WEEK).getString("selected",""))
            && text(Kind.WEEK,R.id.mist_week_title).equals("Nothing planned"));
        destination(Kind.WEEK,R.id.mist_week_appointment,"New item");
        visible("Event",true);
        visible(empty.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)),false);
        destination(Kind.REST, R.id.mist_rest_open, "Calendar & health");
        launch(Kind.SUNSET, R.id.mist_sky_city, WidgetWeatherActivity.class, false);
        launch(Kind.WEEK, R.id.mist_action_call, EveningReviewActivity.class, true);
        launch(Kind.TASKS, R.id.mist_action_call, EveningReviewActivity.class, true);
        launch(Kind.AURA, R.id.mist_primary, EveningReviewActivity.class, true);
        launch(Kind.REVIEW, R.id.mist_play, EveningReviewActivity.class, false);
        launch(Kind.AURA, R.id.mist_mic, EveningReviewActivity.class, true);
        destination(Kind.BRIEF, R.id.mist_brief_open, "Listen to Aura");
        destination(Kind.WEEK, R.id.mist_action_brief, "Listen to Aura");
    }

    private View control(View root,String label) {
        if(label.contentEquals(String.valueOf(root.getContentDescription())) ||
           root instanceof TextView t && label.contentEquals(t.getText())) return root;
        if(root instanceof android.view.ViewGroup group) for(int i=0;i<group.getChildCount();i++) {
            View found=control(group.getChildAt(i),label);
            if(found!=null)return found;
        }
        return null;
    }

    private void capture(String name) throws Exception {
        tests.waitForIdleSync();
        SystemClock.sleep(300);
        android.graphics.Bitmap image=tests.getUiAutomation().takeScreenshot();
        if(image!=null) {
            try(java.io.FileOutputStream out=c.openFileOutput("sample_"+name+".png",Context.MODE_PRIVATE)){
                image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
            }
            image.recycle();
        }
    }

    private void checkSettings() throws Exception {
        for (Kind kind : Kind.values()) {
            WidgetSettingsActivity page=(WidgetSettingsActivity)tests.startActivitySync(
                new android.content.Intent(c,WidgetSettingsActivity.class)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,ids.get(kind))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
            await("configure "+kind.key,page::hasWindowFocus);
            View root=page.getWindow().getDecorView();
            check(main(()->control(root,"Dark").performClick() && control(root,"Sage tint").performClick()),"colors");
            main(()->{
                android.widget.SeekBar bar=(android.widget.SeekBar)control(root,"Background opacity");
                bar.onKeyDown(android.view.KeyEvent.KEYCODE_DPAD_LEFT,new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_DPAD_LEFT));
                return null;
            });
            if(kind==Kind.WEEK) {
                check(main(()->control(root,"7 days").performClick()),"week choice");
                check(main(()->control(root,"Save").performClick()),"save");
                await("save seven dates", () -> views.get(Kind.WEEK).findViewById(R.id.mist_day_6).getVisibility()==View.VISIBLE
                    && prefs(Kind.WEEK).getInt("days",0)==7);
                check(prefs(kind).getInt(WidgetLook.ALPHA,100)<100,"opacity saved");
                check(prefs(kind).getInt(WidgetLook.TINT,0)==2,"tint saved");
                int expected=Math.round(prefs(kind).getInt(WidgetLook.ALPHA,100)*2.55f);
                await("opacity in actual widget",()->((android.widget.ImageView)views.get(kind)
                    .findViewById(R.id.mist_surface)).getImageAlpha()==expected);
            } else if(kind==Kind.GLANCE) {
                capture("settings");
                check(main(()->control(root,"Linked").performClick() && control(root,"30 days").performClick()),
                    "select linked calendars");
                check(main(()->((View)control(root,"Background").getParent()).performClick()),"switch panel off");
                check(main(()->!control(root,"Background opacity").isEnabled()),"disable opacity");
                check(main(()->control(root,"Save").performClick()),"save calendar");
                await("transparent linked agenda",()->prefs(kind).getInt("range",0)==30
                    && "linked".equals(prefs(kind).getString("calendars",""))
                    && ((android.widget.ImageView)views.get(kind).findViewById(R.id.mist_surface)).getImageAlpha()==0
                    && text(kind,R.id.mist_agenda_title).equals("Connect a calendar"));
                check(prefs(Kind.WEEK).getInt("days",0)==7,"separate preferences");
            } else {
                check(main(()->control(root,"Cancel").performClick()),"cancel");
                check(!prefs(kind).contains(WidgetLook.MODE),"cancel leaves "+kind.key+" unchanged");
            }
        }
    }

    private void foreground() throws Exception {
        android.app.Activity screen = tests.startActivitySync(new android.content.Intent(c,CalendarActivity.class)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await("foreground for launcher tap", screen::hasWindowFocus);
    }

    private void editor(Kind kind, LocalDate date) throws Exception {
        destination(kind, R.id.mist_action_add, "New item");
        visible("Task", true);
        visible(date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)), false);
    }

    private void destination(Kind kind, int button, String expected) throws Exception {
        foreground();
        click(kind,button);
        visible(expected,false);
    }

    private void visible(String label, boolean selected) {
        long until = SystemClock.elapsedRealtime() + 6000;
        do {
            android.view.accessibility.AccessibilityNodeInfo root = tests.getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (android.view.accessibility.AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                    // The refreshed detail view exposes the bookmark as an accessible icon button.
                    if ("Mark as important".equals(label)) {
                        if (label.contentEquals(String.valueOf(node.getContentDescription())) && node.isClickable()
                                && node.isEnabled() && node.isVisibleToUser()) return;
                    } else if (label.contentEquals(String.valueOf(node.getText())) && (!selected || node.isSelected())) return;
                }
            }
            SystemClock.sleep(120);
        } while (SystemClock.elapsedRealtime() < until);
        throw new AssertionError("Missing launcher destination " + label);
    }

    private void launch(Kind kind, int button, Class<?> target, boolean call) throws Exception {
        foreground();
        Instrumentation.ActivityMonitor monitor = tests.addMonitor(target.getName(), null, false);
        try {
            click(kind,button);
            android.app.Activity page = tests.waitForMonitorWithTimeout(monitor,6000);
            check(page!=null, kind.key + " opens " + target.getSimpleName());
            check(page.getIntent().getBooleanExtra("arete.call",false)==call,kind.key + " call mode");
            if(kind==Kind.AURA && button==R.id.mist_mic) {
                capture("aura");
                View root=page.getWindow().getDecorView();
                check(main(()->control(root,"Type a message").performClick()),"open call keyboard");
                visible("Send to Aura",false);
                android.view.accessibility.AccessibilityNodeInfo dialog=tests.getUiAutomation().getRootInActiveWindow();
                check(dialog.findAccessibilityNodeInfosByText("Cancel").get(0).performAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"close message");
                await("return to call",page::hasWindowFocus);
                check(main(()->control(root,"End call with Aura").performClick()),"hang up");
                await("leave call",page::isFinishing);
                return;
            }
            if(kind==Kind.SUNSET) {
                await("widget list",page::hasWindowFocus);
                View root=page.getWindow().getDecorView();
                for(Kind k:Kind.values()) {
                    check(main(()->control(root,"Customize "+c.getString(k.name))!=null),"settings shortcut "+k.key);
                }
            }
            tests.runOnMainSync(page::finish);
        } finally {
            tests.removeMonitor(monitor);
        }
    }

    private void bind(Kind kind) throws Exception {
        ComponentName provider = new ComponentName(c, kind.type);
        int id = host.allocateAppWidgetId();
        ids.put(kind, id);
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, kind.width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, kind.width);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, kind.height);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, kind.height);
        check(manager.bindAppWidgetIdIfAllowed(id, provider, options), "grant widget binding for " + kind.key);
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        check(info != null && provider.equals(info.provider), "bound provider " + kind.key);
        check(new ComponentName(c,WidgetSettingsActivity.class).equals(info.configure),kind.key+" settings exposed");
        if (android.os.Build.VERSION.SDK_INT>=31)check((info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE)!=0,kind.key+" editable");
        views.put(kind, main(() -> host.createView(c, id, info)));
    }

    /** Initial placeholder layouts have no click listeners until the provider has rendered. */
    private boolean ready(Kind kind) {
        int entry = switch (kind) {
            case WEEK -> R.id.mist_day_0;
            case TASKS -> R.id.mist_task_0;
            case HABIT -> R.id.mist_habit_log;
            case AURA -> R.id.mist_mic;
            case REVIEW -> R.id.mist_play;
            case REST -> R.id.mist_sleep_toggle;
            case SUNSET -> R.id.mist_sky_toggle;
            case GLANCE -> R.id.mist_agenda_add;
            case BRIEF -> R.id.mist_brief_open;
        };
        View control = views.get(kind).findViewById(entry);
        return control != null && control.hasOnClickListeners();
    }

    private void click(Kind kind, int control) throws Exception {
        check(main(() -> {
            View button = views.get(kind).findViewById(control);
            return button != null && button.getVisibility() == View.VISIBLE && button.performClick();
        }), "click " + kind.key + " " + c.getResources().getResourceEntryName(control));
    }

    private SharedPreferences prefs(Kind kind) {
        return MistWidgets.prefs(c, ids.get(kind));
    }

    private String textOnMain(Kind kind, int field) throws Exception {
        return main(() -> text(kind, field));
    }

    private String text(Kind kind, int field) {
        TextView view = views.get(kind).findViewById(field);
        return view == null ? "" : view.getText().toString();
    }

    private <T> T main(Callable<T> request) throws Exception {
        FutureTask<T> result = new FutureTask<>(request);
        tests.runOnMainSync(result);
        return result.get();
    }

    private void await(String action, BooleanSupplier ready) throws Exception {
        long until = SystemClock.elapsedRealtime() + 12_000;
        do {
            if (main(ready::getAsBoolean)) return;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < until);
        throw new AssertionError("AppWidgetHost timeout " + action);
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError("AppWidgetHost " + message);
    }

    private static void fakeWeather(SharedPreferences sky) {
        long now = System.currentTimeMillis();
        JSONArray hours = new JSONArray(), temperatures = new JSONArray();
        for (int i = 0; i < 5; i++) {
            hours.put(now / 1000 + 1800 + i * 3600);
            temperatures.put(22 + i);
        }
        sky.edit().clear().putInt("city", 7411).putString("name", "Fixture")
            .putString("zone", "UTC").putInt("degrees", 21).putInt("conditions", 0)
            .putLong("observed", now).putLong("retry", now + 600_000)
            .putString("hourly", Store.obj("time", hours, "temperature_2m", temperatures).toString()).apply();
    }

    private static void restoreWeather(SharedPreferences sky, Map<String, ?> before) {
        SharedPreferences.Editor edit = sky.edit().clear();
        for (Map.Entry<String, ?> item : before.entrySet()) {
            String key = item.getKey();
            Object value = item.getValue();
            if (value instanceof String s) edit.putString(key, s);
            else if (value instanceof Integer i) edit.putInt(key, i);
            else if (value instanceof Boolean b) edit.putBoolean(key, b);
            else if (value instanceof Long n) edit.putLong(key, n);
        }
        edit.apply();
    }
}
