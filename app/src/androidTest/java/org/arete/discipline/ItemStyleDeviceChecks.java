package org.arete.discipline;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import org.json.JSONObject;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Exercise real JSON and draft storage on an isolated emulator. All fixtures are untimed. */
final class ItemStyleDeviceChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void run(Context context) {
        class Isolated extends ContextWrapper {
            final String prefix = "qa_style_" + UUID.randomUUID() + "_";
            final Set<String> names = new HashSet<>();
            boolean closed;

            Isolated() { super(context.getApplicationContext()); }
            @Override public Context getApplicationContext() { return this; }
            @Override public synchronized SharedPreferences getSharedPreferences(String name, int mode) {
                if (closed) return super.getSharedPreferences(name,mode);
                names.add(prefix + name);
                return super.getSharedPreferences(prefix + name,mode);
            }

            synchronized void close() {
                closed = true;
                for (String name : names) {
                    super.getSharedPreferences(name,0).edit().clear().commit();
                    super.deleteSharedPreferences(name);
                }
                LauncherWidgets.refresh(context);
            }
        }
        Isolated c = new Isolated();
        try { exercise(c); emoji(c); }
        finally { c.close(); }
    }

    private static void emoji(Context c) {
        String runner = "\ud83c\udfc3";
        String programmer = "\ud83d\udc69\ud83c\udffd\u200d\ud83d\udcbb";
        String flag = "\ud83c\uddf9\ud83c\uddff";
        for (String glyph : new String[]{runner, programmer, flag, "1\ufe0f\u20e3", "#\u20e3",
                "\u2764\ufe0f", runner + "\ud83c\udffd"}) {
            check(ItemEmoji.valid(glyph), "Valid emoji " + glyph);
        }
        for (String glyph : new String[]{null, "", "A", "7", "*", "Read", "A\ufe0f", "1\u20e3x",
                "\ud83c", "\ud83c\udffd", "\ud83c\uddf9", "\u200d", "\ufe0f", runner + runner,
                " " + programmer, programmer + "x", flag + runner, runner + "\u200d", runner + "\u0301"}) {
            check(!ItemEmoji.valid(glyph), "Reject incomplete or multiple symbols");
        }
        int side = Visuals.dp(c,32);
        android.graphics.drawable.Drawable icon = ItemEmoji.drawable(c,programmer,32);
        check(icon.getIntrinsicWidth() == side && icon.getIntrinsicHeight() == side, "Emoji tile size");
        android.graphics.Bitmap image = android.graphics.Bitmap.createBitmap(side,side,
                android.graphics.Bitmap.Config.ARGB_8888);
        try {
            icon.draw(new android.graphics.Canvas(image));
            int colored = 0;
            for (int y=0; y<side; y++) for (int x=0; x<side; x++) {
                int pixel = image.getPixel(x,y);
                if (android.graphics.Color.alpha(pixel)>80 &&
                        Math.abs(android.graphics.Color.red(pixel)-android.graphics.Color.blue(pixel))>20) colored++;
            }
            check(colored>0,"Emoji draw uses the native color font");
        } finally { image.recycle(); }

        ItemStyle style = ItemStyle.habit(Store.obj("icon",programmer,"itemTint","jade"));
        check(programmer.equals(style.icon) && "jade".equals(style.tint), "Read a joined emoji and tint");
        LocalDate day = LocalDate.now();
        CalendarStore store = new CalendarStore(c);
        CalendarStore.Entry task = store.save(new CalendarStore.Entry(null,"Code",day,null,null,
                "",false,false).withStyle(style));
        CalendarStore.Entry event = store.save(new CalendarStore.Entry(null,"Review",day,null,null,
                "",true,false).withStyle(style));
        Store data = new Store(c);
        JSONObject habit = Store.obj("id","run","name","Jog","start",day.toString(),"icon",runner,"itemTint","blue");
        data.get("habits").put(habit);
        data.restore(data.data,Collections.emptySet());
        check(style.equals(store.find(task.id).style) && style.equals(store.find(event.id).style)
                && runner.equals(ItemStyle.habit(new Store(c).find("habits","run")).icon),
                "Emoji survive backup restore for tasks, events and habits");
        PlannerDraft draft = PlannerDraft.start(c);
        draft.keep(c,"Work","",day,null,null,false,false,0,true,style);
        for (PlannerDraft row : PlannerDraft.pending(c)) {
            if (row.key.equals(draft.key)) {
                check(style.equals(row.entry.style) && row.priority, "Emoji draft retains tint and priority");
                return;
            }
        }
        throw new AssertionError("Emoji draft was lost");
    }

    private static void exercise(Context c) {
        LocalDate date = LocalDate.now();
        ItemStyle phone = ItemStyle.habit(Store.obj("icon","phone","itemTint","rose"));
        ItemStyle music = ItemStyle.habit(Store.obj("icon","music","itemTint","blue"));
        check(phone.icon.equals("phone") && phone.tint.equals("rose"), "Read style identifiers");
        check(ItemStyle.habit(Store.obj("icon","activity")).icon.equals("activity"), "Keep legacy habit symbol");
        check(ItemStyle.habit(Store.obj("icon","?","itemTint","?")).equals(ItemStyle.habit(null)),
                "Unknown icon and tint use safe defaults");
        CalendarStore store = new CalendarStore(c);
        CalendarStore.Entry plain = new CalendarStore.Entry(null,"Call",date,null,null,"Note",false,false);
        CalendarStore.Entry task = store.save(plain.withStyle(phone));
        check(ItemStyle.of(plain).equals(ItemStyle.task()), "Pending selection cannot mutate source");
        check(ItemStyle.of(store.find(task.id)).equals(phone), "Save task style");
        CalendarStore.Entry edited = store.saveEdited(task,task.withStyle(music),0,0);
        boolean rejected = false;
        try { store.saveEdited(task,task,0,0); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected && music.equals(edited.style), "Reject stale style overwrite");
        store.setImportant(task.id,true);
        CalendarStore.Entry moved = store.save(new CalendarStore.Entry(task.id,"Call",date.plusDays(1),
                null,null,"Note",false,false));
        check(moved.important && music.equals(moved.style), "Rescheduling preserves style and priority");
        CalendarStore.CompletionUndo undo = store.completeForUndo(task.id);
        store.setImportant(task.id,false);
        check(store.undoCompletion(undo) && music.equals(store.find(task.id).style)
                && !store.find(task.id).important && !store.find(task.id).done,
                "Undo preserves the style and bookmark removal");
        undo = store.completeForUndo(task.id);
        store.setImportant(task.id,true);
        check(store.undoCompletion(undo) && store.find(task.id).important && !store.find(task.id).done,
                "Undo preserves a newly added bookmark");

        CalendarStore.Entry event = store.save(new CalendarStore.Entry(null,"Meet",date,null,null,
                "",true,false).withStyle(phone));
        Store data = new Store(c);
        JSONObject habit = Store.obj("id","read","name","Read","start",date.toString(),"target","5 pages");
        music.write(habit);
        data.get("habits").put(habit);
        data.restore(data.data, Collections.emptySet());
        Store restored = new Store(c);
        JSONObject actual = restored.get("habits").optJSONObject(0);
        check(music.equals(ItemStyle.habit(actual)) && "5 pages".equals(actual.optString("target")),
                "Restore habit with unrelated fields intact");
        check(phone.equals(store.find(event.id).style) && music.equals(store.find(task.id).style)
                && store.find(task.id).important && "Note".equals(store.find(task.id).notes),
                "Restore distinct styles, priority and notes");

        undo = store.completeForUndo(task.id);
        store.setImportant(task.id,false);
        Store newer = new Store(c);
        Store.put(newer.find("tasks",task.id),"calendarNotes","Changed elsewhere");
        newer.save();
        check(!store.undoCompletion(undo) && store.find(task.id).done && !store.find(task.id).important
                && "Changed elsewhere".equals(store.find(task.id).notes),
                "A bookmark change cannot hide an unrelated edit from Undo");

        PlannerDraft draft = PlannerDraft.start(c);
        draft.keep(c,"Call later","",date,null,null,false,false,20,true,phone);
        PlannerDraft saved = PlannerDraft.pending(c).get(0);
        check(saved.priority && saved.interval == 20 && phone.equals(saved.entry.style), "Styled task draft");
        draft.keep(c,"Meet","",date,null,null,true,true,0,false,music);
        saved = PlannerDraft.pending(c).get(0);
        check(saved.meeting && saved.entry.event && music.equals(saved.entry.style), "Styled event draft");
        draft.keep(c,"Legacy","",date,null,null,true,false,0);
        check(ItemStyle.of(PlannerDraft.pending(c).get(0).entry).equals(ItemStyle.event()),
                "Generation without custom style defaults to event icon");
    }
}
