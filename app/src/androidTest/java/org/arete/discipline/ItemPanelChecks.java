package org.arete.discipline;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Temporary records for the isolated emulator. Exercise the editors through their own controls. */
final class ItemPanelChecks {
    private static final String HABIT = "Morning coffee", TASK = "Call the architect";
    private static final String INTENTION = "Take ten quiet minutes before work.";
    private static final String NOTES = "Confirm the floor plan and agree on a time to visit.";
    private static final String ID = "qa-coffee";

    private final Instrumentation test;
    private final Context context;
    private CalendarActivity activity;
    private View root;

    private ItemPanelChecks(Instrumentation t) {
        test = t;
        context = t.getTargetContext();
    }

    static void run(Instrumentation t) throws Exception {
        if (Build.VERSION.SDK_INT < 29) return; // Dialog windows are available via WindowInspector from API 29.
        new ItemPanelChecks(t).exercise();
    }

    private void exercise() throws Exception {
        SharedPreferences state = context.getSharedPreferences("native_state",0);
        SharedPreferences look = context.getSharedPreferences("arete_appearance",0);
        SharedPreferences profile = LifeConnections.preferences(context);
        SharedPreferences memory = context.getSharedPreferences("arete_aura_memory",0);
        SharedPreferences briefing = context.getSharedPreferences("arete_ai_brief",0);
        String original = state.getString("data",null);
        String name = profile.getString("displayName",null);
        int mode = look.getInt("mode",-1);
        boolean automatic = briefing.getBoolean("automatic",true), configured = briefing.contains("automatic");
        Map<String,?> savedMemory = memory.getAll();
        LocalDate today = LocalDate.now();
        try {
            memory.edit().clear().putBoolean("enabled",false).commit();
            look.edit().putInt("mode",1).commit();
            profile.edit().putString("displayName","Alex").commit();
            briefing.edit().putBoolean("automatic",false).commit();
            Store data = new Store(context);
            data.data = Store.fresh();
            data.get("habits").put(Store.obj("id",ID,"name",HABIT,"start",today.minusDays(6).toString(),
                    "target",INTENTION,"icon","repeat","itemTint","blue"));
            for (int ago : new int[]{1,2,3,5,6})
                Store.array(data.data.getJSONObject("logs"),today.minusDays(ago).toString()).put(ID);
            data.save();
            CalendarStore calendar = new CalendarStore(context);
            String task = calendar.save(new CalendarStore.Entry(null,TASK,today,null,null,NOTES,false,false)).id;
            String event = calendar.save(new CalendarStore.Entry(null,"Studio day",today,null,null,"",true,false)).id;

            activity = (CalendarActivity)test.startActivitySync(new Intent(context,CalendarActivity.class)
                    .setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            root = main(() -> activity.getWindow().getDecorView());
            test.waitForIdleSync();
            SystemClock.sleep(650);
            habit(today);
            task(task);
            emoji("🏃",false);
            emoji("👩🏽‍💻",true);
            CalendarStore.Entry unchanged = new CalendarStore(context).find(event);
            check(unchanged != null && unchanged.event && !unchanged.important
                    && "Studio day".equals(unchanged.title), "event changed while editing another item");
        } finally {
            if (activity != null) test.runOnMainSync(activity::finish);
            test.waitForIdleSync();
            state.edit().putString("data",original).commit();
            if (mode == -1) look.edit().remove("mode").commit();
            else look.edit().putInt("mode",mode).commit();
            profile.edit().putString("displayName",name).commit();
            if (configured) briefing.edit().putBoolean("automatic",automatic).commit();
            else briefing.edit().remove("automatic").commit();
            SharedPreferences.Editor restore = memory.edit().clear();
            savedMemory.forEach((k,v) -> {
                if (v instanceof Boolean b) restore.putBoolean(k,b);
                else if (v instanceof Integer i) restore.putInt(k,i);
                else if (v instanceof Long l) restore.putLong(k,l);
                else if (v instanceof String s) restore.putString(k,s);
            });
            restore.commit();
            new Store(context).sync();
            LauncherWidgets.refresh(context);
        }
    }

    private void habit(LocalDate today) throws Exception {
        pressPage(HABIT);
        expect("Close details");
        pressDialog("Edit","Edit " + HABIT);
        pick("Coffee","Jade",true);
        expect("Save habit");
        screen("habit-edit");
        pressDialog("Save habit");

        Store restored = new Store(context);
        JSONObject row = restored.find("habits",ID);
        check(row != null && "coffee".equals(row.optString("icon")) && "jade".equals(row.optString("itemTint")),
                "habit did not save the Coffee icon and Jade color");
        check(INTENTION.equals(row.optString("target")) && restored.done(ID,today.minusDays(1).toString())
                && !restored.done(ID,today.toString()), "editing the habit changed its intention or check-ins");
        pressPage(HABIT);
        expect("Close details");
        expect(HABIT);
        screen("habit");
        pressDialog("Close details");
    }

    private void task(String id) throws Exception {
        pressPage(TASK);
        expect("Close details");
        pressDialog("Mark as important");
        expect("Remove from Important");
        check(new CalendarStore(context).find(id).important,"bookmark was not persisted");
        pressDialog("Close details");

        // Reopen from Today to prove the list connects to the updated entry.
        pressPage(TASK);
        expect("Remove from Important");
        pressDialog("Edit","Edit " + TASK);
        pick("Phone","Rose",false);
        pressDialog("Save changes");
        CalendarStore.Entry saved = new CalendarStore(context).find(id);
        check(saved != null && saved.important && !saved.done && !saved.event && NOTES.equals(saved.notes),
                "editing the task lost its bookmark, status or notes");
        check(saved.style != null && "phone".equals(saved.style.icon) && "rose".equals(saved.style.tint),
                "task did not save the Phone icon and Rose color");
        pressPage(TASK);
        expect("Remove from Important");
        expect(TASK);
        screen("task");
        pressDialog("Close details");
    }

    private void emoji(String expected, boolean custom) throws Exception {
        pressPage(HABIT);
        expect("Close details");
        pressDialog("Edit","Edit " + HABIT);
        pressDialog("Change icon and color");
        pressDialog("Emoji");
        if (custom) {
            expect("Custom emoji");
            main(() -> {
                EditText input = (EditText)find(dialog(),"Custom emoji");
                input.setText("🏃💧");
                return null;
            });
            pressDialog("Done");
            check(main(() -> ((EditText)find(dialog(),"Custom emoji")).getError() != null),
                    "two separate emoji must not silently save");
            main(() -> {
                View input = find(dialog(),"Custom emoji");
                check(input instanceof EditText,"custom emoji field is not editable");
                EditText field = (EditText)input;
                field.setText(expected);
                check(expected.contentEquals(field.getText()),"emoji input split the skin tone or joined symbol");
                return null;
            });
        } else pressDialog("Running emoji");
        pressDialog("Jade color");
        if (!custom) screen("emoji-picker");
        pressDialog("Done");
        pressDialog("Save habit");

        JSONObject saved = new Store(context).find("habits",ID);
        check(saved != null && expected.equals(saved.optString("icon")) && "jade".equals(saved.optString("itemTint")),
                "habit did not persist the full emoji and color: " + expected);
        ItemStyle style = ItemStyle.habit(saved);
        check(expected.equals(style.icon),"saved emoji fell back to a different icon");
        pressPage(HABIT);
        expect("Close details");
        expect(HABIT);
        check(main(() -> {
            String description = ItemStyle.tile(activity,style,41).getContentDescription().toString();
            View tile = find(dialog(),description);
            return tile instanceof ImageView image && image.isShown() && image.getWidth() > 0
                    && image.getHeight() > 0 && image.getDrawable() != null;
        }),"reopened habit has no visible emoji tile for " + expected);
        screen(custom ? "habit-custom-emoji" : "habit-emoji");
        pressDialog("Close details");
    }

    private void pick(String icon, String color, boolean capture) throws Exception {
        pressDialog("Change icon and color");
        pressDialog(icon + " icon");
        pressDialog(color + " color");
        check(main(() -> find(dialog(),icon + " icon").isSelected() && find(dialog(),color + " color").isSelected()),
                "picker did not indicate both selections");
        if (capture) screen("style");
        pressDialog("Done");
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError("Item panels: " + detail);
    }

    private <T> T main(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        test.runOnMainSync(task);
        return task.get();
    }

    private View dialog() {
        for (View window : WindowInspector.getGlobalWindowViews())
            if (window != root && window.hasWindowFocus()) return window;
        return null;
    }

    private static View find(View view, String label) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (label.equals(view.getContentDescription()) || label.equals(view.getTag())
                || view instanceof TextView text && label.contentEquals(text.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i),label);
            if (found != null) return found;
        }
        return null;
    }

    private void pressPage(String label) throws Exception { control(false,true,label); }
    private void pressDialog(String... labels) throws Exception { control(true,true,labels); }
    private void expect(String label) throws Exception { control(true,false,label); }

    private void control(boolean popup, boolean tap, String... labels) throws Exception {
        long until = SystemClock.uptimeMillis() + 4500;
        do {
            if (main(() -> {
                View window = popup ? dialog() : root;
                if (window == null || !window.hasWindowFocus()) return false;
                for (String label : labels) {
                    View v = find(window,label);
                    if (v == null) continue;
                    if (!tap) return true;
                    while (v != null && !v.isClickable()) v = v.getParent() instanceof View p ? p : null;
                    if (v != null && v.isEnabled()) return v.performClick();
                }
                return false;
            })) {
                if (tap) {
                    test.waitForIdleSync();
                    SystemClock.sleep(290);
                }
                return;
            }
            SystemClock.sleep(80);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Item panels: missing " + (popup ? "dialog " : "Today ") + String.join(" or ",labels));
    }

    private void screen(String name) throws Exception {
        main(() -> {
            View window = dialog();
            check(window != null,"dialog missing for " + name);
            context.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(window.getWindowToken(),0);
            return null;
        });
        SystemClock.sleep(550);
        Bitmap picture = test.getUiAutomation().takeScreenshot();
        check(picture != null,"screenshot " + name);
        try (FileOutputStream out = context.openFileOutput("qa-" + name + ".png",Context.MODE_PRIVATE)) {
            check(picture.compress(Bitmap.CompressFormat.PNG,100,out),"encoding " + name);
        } finally { picture.recycle(); }
    }
}
