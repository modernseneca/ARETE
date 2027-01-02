package org.arete.discipline;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Calendar data shares the original task records and keeps the rest of tracking data intact. */
final class CalendarStore {
    static final int MAX_REPEAT_MINUTES = RepeatReminder.MAX_MINUTES;
    private static final String TASKS = "tasks";
    private static final String EVENTS = "calendarEvents";
    private static final String START = "calendarStart";
    private static final String END = "calendarEnd";
    private static final String NOTES = "calendarNotes";
    private static final String WIDGET_UNDO = "widgetRepeatUndo";
    private static final Object LOCK = new Object();
    // Only the visible Undo action owns this snapshot. No task data is kept after it goes away.
    private static WeakReference<CompletionUndo> pendingUndo = new WeakReference<>(null);
    private WeakReference<CompletionUndo> lastCompletion;
    private static final Comparator<Entry> ORDER = Comparator
            .comparing((Entry entry) -> entry.date)
            .thenComparing(entry -> entry.start, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(entry -> entry.title, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(entry -> entry.id);

    private final Context context;

    CalendarStore(Context context) {
        this.context = context.getApplicationContext();
    }

    static final class Entry {
        final String id;
        final String title;
        final LocalDate date;
        final LocalTime start;
        final LocalTime end;
        final String notes;
        final boolean event;
        final boolean done;
        final boolean important;
        final LocalDate completedOn;
        // null for legacy entries and callers which only change the schedule.
        final ItemStyle style;

        Entry(String id, String title, LocalDate date, LocalTime start, LocalTime end,
                String notes, boolean event, boolean done) {
            this(id,title,date,start,end,notes,event,done,false,null,null);
        }

        Entry withStyle(ItemStyle chosen) {
            return new Entry(id,title,date,start,end,notes,event,done,important,completedOn,chosen);
        }

        private Entry(String id,String title,LocalDate date,LocalTime start,LocalTime end,
                String notes,boolean event,boolean done,boolean important,LocalDate completedOn,ItemStyle style) {
            this.id = id;
            this.title = title;
            this.date = date;
            this.start = start;
            this.end = end;
            this.notes = notes;
            this.event = event;
            this.done = done;
            this.important=important;
            this.completedOn=completedOn;
            this.style=style;
        }
    }

    List<Entry> all() {
        synchronized (LOCK) {
            Store store = new Store(context);
            List<Entry> entries = new ArrayList<>();
            addEntries(entries, store.get(EVENTS), true);
            addEntries(entries, store.get(TASKS), false);
            entries.sort(ORDER);
            return entries;
        }
    }

    /** The launcher checklist follows the order in which tasks were added. */
    List<Entry> widgetTasks(LocalDate date) {
        synchronized (LOCK) {
            List<Entry> items = new ArrayList<>();
            addEntries(items, new Store(context).get(TASKS), false);
            items.removeIf(item -> !item.date.equals(date));
            return items;
        }
    }

    List<Entry> on(LocalDate date) {
        return between(date, date);
    }

    List<Entry> between(LocalDate first, LocalDate lastInclusive) {
        Objects.requireNonNull(first);
        Objects.requireNonNull(lastInclusive);
        if (first.isAfter(lastInclusive)) return Collections.emptyList();
        List<Entry> result = all();
        result.removeIf(entry -> entry.date.isBefore(first) || entry.date.isAfter(lastInclusive));
        return result;
    }

    List<Entry> search(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Entry> result = all();
        if (!needle.isEmpty()) {
            result.removeIf(entry -> !entry.title.toLowerCase(Locale.ROOT).contains(needle)
                    && !entry.notes.toLowerCase(Locale.ROOT).contains(needle));
        }
        return result;
    }

    Entry find(String id) {
        synchronized (LOCK) {
            Row row = locate(new Store(context), id);
            return row == null ? null : read(row.value, row.event);
        }
    }

    Entry save(Entry entry) {
        return save(entry, false, 0, null, null, 0);
    }

    /** An editor may stay open while a notification completes the task or stops its reminders. */
    Entry saveEdited(Entry original, Entry edited, int originalRepeat, int repeatMinutes) {
        if (original == null || original.id == null || !original.id.equals(edited.id)) {
            throw new IllegalArgumentException("Open the item again before editing.");
        }
        return save(edited, originalRepeat != repeatMinutes, repeatMinutes, null, original, originalRepeat);
    }

    private static boolean matches(Entry original, Entry current) {
        return original.event == current.event && original.done == current.done
            && original.important == current.important && Objects.equals(original.completedOn, current.completedOn)
            && Objects.equals(original.date, current.date) && Objects.equals(original.start, current.start)
            && Objects.equals(original.end, current.end) && Objects.equals(original.title, current.title)
            && Objects.equals(original.notes, current.notes) && Objects.equals(original.style, current.style);
    }

    Entry save(Entry entry, int repeatMinutes) {
        return save(entry, repeatMinutes, null);
    }

    Entry save(Entry entry, int repeatMinutes, LocalDateTime singleReminder) {
        return save(entry, true, repeatMinutes, singleReminder, null, 0);
    }

    private Entry save(Entry entry, boolean setRepeat, int repeatMinutes, LocalDateTime singleReminder,
                       Entry original, int originalRepeat) {
        validateRepeat(repeatMinutes);
        if (entry.title == null || entry.title.trim().isEmpty()) {
            throw new IllegalArgumentException("Enter a title.");
        }
        if (entry.date == null) throw new IllegalArgumentException("Choose a date.");
        LocalTime start = atMinute(entry.start);
        LocalTime end = atMinute(entry.end);
        if (end != null && (start == null || !end.isAfter(start))) {
            throw new IllegalArgumentException("End time must be after start time.");
        }
        if (repeatMinutes > 0 && (entry.event || entry.done)) {
            throw new IllegalArgumentException("Only open tasks can have repeating reminders.");
        }
        if (repeatMinutes > 0 && singleReminder != null) {
            throw new IllegalArgumentException("Choose a one-time or repeating reminder.");
        }

        synchronized (LOCK) {
            Store store = new Store(context);
            Row row = locate(store, entry.id);
            if (entry.id != null && row == null) {
                throw new IllegalArgumentException("This item no longer exists.");
            }
            if (original != null && (row == null || !matches(original, read(row.value, row.event))
                    || originalRepeat != repeatMinutes(row))) {
                throw new IllegalArgumentException("This item changed. Reopen it in Plan to edit the latest version.");
            }
            Entry before = row == null ? null : read(row.value, row.event);
            JSONObject value = row == null ? Store.obj("id", Store.id()) : row.value;
            String date = entry.date.toString();
            if (row != null && (row.event != entry.event || !date.equals(value.optString("due")))) {
                retainReminderTime(value, entry.date);
            }
            Store.put(value, "name", Store.clip(entry.title.trim(), 180));
            Store.put(value, "due", date);
            if (entry.style != null) entry.style.write(value);
            updateTaskCompletion(value,!entry.event&&entry.done);
            if (entry.event) clearRepeat(value);
            else if (setRepeat) writeRepeat(value, entry, repeatMinutes);
            if (singleReminder != null) Store.put(value,"reminder",singleReminder.toString());
            Store.put(value, START, start == null ? "" : start.toString());
            Store.put(value, END, end == null ? "" : end.toString());
            Store.put(value, NOTES, Store.clip(entry.notes == null ? "" : entry.notes.trim(), 5000));
            if (row == null || row.event != entry.event) {
                if (row != null) row.source.remove(row.index);
                store.get(entry.event ? EVENTS : TASKS).put(value);
            }
            store.save();
            Entry saved = read(value, entry.event);
            AuraMemory.edited(context, before, saved);
            return saved;
        }
    }

    static final class CompletionUndo {
        private final String id;
        private String completed;
        private final int minutes;
        private final long anchor;

        private CompletionUndo(String id, String completed, int minutes, long anchor) {
            this.id = id;
            this.completed = completed;
            this.minutes = minutes;
            this.anchor = anchor;
        }
    }

    CompletionUndo completeForUndo(String id) {
        synchronized (LOCK) {
            Store store = new Store(context);
            Row row = locate(store, id);
            if (row == null || row.event || row.value.optBoolean("done")) return null;
            int minutes = repeatMinutes(row);
            long anchor = row.value.optLong(RepeatReminder.ANCHOR);
            updateTaskCompletion(row.value, true);
            store.save();
            AuraMemory.completion(context, id, true);
            CompletionUndo token = new CompletionUndo(id, row.value.toString(), minutes, anchor);
            pendingUndo = new WeakReference<>(token);
            lastCompletion = pendingUndo;
            return token;
        }
    }

    boolean undoCompletion(CompletionUndo token) {
        synchronized (LOCK) {
            if (token == null || token != pendingUndo.get()) return false;
            pendingUndo.clear();
            Store store = new Store(context);
            Row row = locate(store, token.id);
            if (row == null || row.event || !row.value.optBoolean("done")
                    || !token.completed.equals(row.value.toString())) return false;
            updateTaskCompletion(row.value, false);
            // Keep the original cadence. A fresh interval measured from Undo would drift.
            if (RepeatReminder.valid(token.anchor, token.minutes)) {
                Store.put(row.value, RepeatReminder.MINUTES, token.minutes);
                Store.put(row.value, RepeatReminder.ANCHOR, token.anchor);
            }
            store.save();
            AuraMemory.completion(context, token.id, false);
            return true;
        }
    }

    /** The launcher can outlive the process. Keep only the repeat cadence on a checked
     * task so another tap today can restore it, even after a cold start. */
    boolean toggleWidgetTask(String id, LocalDate day, boolean expectedDone) {
        return toggleWidgetTask(id, day, day, expectedDone);
    }

    boolean toggleWidgetTask(String id, LocalDate day, LocalDate due, boolean expectedDone) {
        synchronized (LOCK) {
            if (!LocalDate.now().equals(day)) return false;
            Store store = new Store(context);
            Row row = locate(store, id);
            if (row == null || row.event || !due.equals(read(row.value, false).date)
                    || row.value.optBoolean("done") != expectedDone) return false;
            JSONObject task = row.value;
            JSONObject undo = task.optJSONObject(WIDGET_UNDO);
            int minutes = repeatMinutes(row);
            long anchor = task.optLong(RepeatReminder.ANCHOR);
            boolean restore = expectedDone && undo != null && day.toString().equals(task.optString("completedOn"))
                    && task.optString("reminder").isEmpty()
                    && RepeatReminder.valid(undo.optLong("anchor"), undo.optInt("minutes"));
            updateTaskCompletion(task, !expectedDone);
            if (!expectedDone && RepeatReminder.valid(anchor, minutes)) {
                Store.put(task, WIDGET_UNDO, Store.obj("anchor", anchor, "minutes", minutes));
            } else if (restore) {
                Store.put(task, RepeatReminder.MINUTES, undo.optInt("minutes"));
                Store.put(task, RepeatReminder.ANCHOR, undo.optLong("anchor"));
            }
            store.save();
            AuraMemory.completion(context, id, !expectedDone);
            return true;
        }
    }

    Entry setDone(String id, boolean done) {
        synchronized (LOCK) {
            Store store = new Store(context);
            Row row = locate(store, id);
            if (row == null) return null;
            if (!row.event && row.value.optBoolean("done") != done) {
                updateTaskCompletion(row.value,done);
                store.save();
                AuraMemory.completion(context, id, done);
            }
            return read(row.value, row.event);
        }
    }

    static void updateTaskCompletion(JSONObject task,boolean done) {
        synchronized (LOCK) {
            CompletionUndo pending = pendingUndo.get();
            if (pending != null && pending.id.equals(task.optString("id"))) pendingUndo.clear();
        }
        task.remove(WIDGET_UNDO);
        if(!done)task.remove("completedOn");
        else if(!task.optBoolean("done"))Store.put(task,"completedOn",Store.today());
        if(done)clearRepeat(task);
        Store.put(task,"done",done);
    }

    /** Move the complete selection in one save, with tomorrow's timing left open. */
    boolean carryTasks(LocalDate source,java.util.Collection<String> ids) {
        if(ids.isEmpty()||!source.equals(LocalDate.now()))return false;
        synchronized(LOCK) {
            Store store=new Store(context);
            List<JSONObject> selected=new ArrayList<>();
            for(String id:new java.util.LinkedHashSet<>(ids)) {
                Row row=locate(store,id);
                if(row==null||row.event||row.value.optBoolean("done")||!read(row.value,false).date.equals(source))return false;
                selected.add(row.value);
            }
            String destination=source.plusDays(1).toString();
            for(JSONObject task:selected) {
                Store.put(task,"due",destination);
                task.remove(START);
                task.remove(END);
                task.remove("reminder");
                clearRepeat(task);
            }
            store.save();
            for (JSONObject task : selected) AuraMemory.moved(context, task.optString("id"), 1);
            return true;
        }
    }

    boolean completeFromReminder(String id,String reminderKey,long delivery) {
        synchronized (LOCK) {
            Entry task = find(id);
            if (task == null || task.event || task.done
                    || !ReminderScheduler.consumeTaskAction(context,reminderKey,delivery)) return false;
            setDone(id, true);
            return true;
        }
    }

    boolean stopRepeatFromReminder(String id, String reminderKey, long delivery) {
        synchronized (LOCK) {
            Store store = new Store(context);
            Row row = locate(store, id);
            if (repeatMinutes(row) == 0 || !ReminderScheduler.consumeRepeatAction(context, reminderKey, delivery)) return false;
            clearRepeat(row.value);
            store.save();
            return true;
        }
    }

    boolean remove(String id) {
        synchronized (LOCK) {
            Store store = new Store(context);
            Row row = locate(store, id);
            if (row == null) return false;
            row.source.remove(row.index);
            store.save();
            if (!row.event) AuraMemory.forget(context, id);
            return true;
        }
    }

    void setImportant(String id,boolean value) {
        synchronized(LOCK) {
            Store store=new Store(context);
            Row row=locate(store,id);
            if(row==null)return;
            // Only an in-place bookmark toggle in the same editor can accompany Undo.
            // A separate editor, or any intervening change, invalidates the snapshot as before.
            CompletionUndo undo = lastCompletion == pendingUndo ? pendingUndo.get() : null;
            boolean keep = undo != null && undo.id.equals(id) && undo.completed.equals(row.value.toString());
            Store.put(row.value,"calendarImportant",value);
            store.save();
            if (keep) undo.completed = row.value.toString();
        }
    }

    LocalTime reminder(String id) {
        synchronized(LOCK) {
            Row row=locate(new Store(context),id);
            if(row==null)return null;
            try {return LocalDateTime.parse(row.value.optString("reminder")).toLocalTime();}
            catch(DateTimeParseException ignored) {return null;}
        }
    }

    void setReminder(String id,LocalTime time) {
        synchronized(LOCK) {
            Store store=new Store(context);
            Row row=locate(store,id);
            if(row==null)return;
            String value=time==null?"":read(row.value,row.event).date.atTime(time).toString();
            clearRepeat(row.value);
            Store.put(row.value,"reminder",value);
            store.save();
        }
    }

    int repeatReminder(String id) {
        synchronized (LOCK) {
            return repeatMinutes(locate(new Store(context), id));
        }
    }

    long nextRepeatReminder(String id) {
        synchronized (LOCK) {
            Row row = locate(new Store(context), id);
            int minutes = repeatMinutes(row);
            if (minutes == 0) return 0;
            return ReminderScheduler.nextRepeatReminder(context, id, row.value.optLong(RepeatReminder.ANCHOR), minutes);
        }
    }

    void setRepeatReminder(String id, int minutes) {
        validateRepeat(minutes);
        synchronized (LOCK) {
            Store store = new Store(context);
            Row row = locate(store, id);
            if (row == null) throw new IllegalArgumentException("This task no longer exists.");
            if (minutes > 0 && (row.event || row.value.optBoolean("done"))) {
                throw new IllegalArgumentException("Only open tasks can have repeating reminders.");
            }
            writeRepeat(row.value, read(row.value, row.event), minutes);
            store.save();
        }
    }

    private static int repeatMinutes(Row row) {
        if (row == null || row.event || row.value.optBoolean("done")) return 0;
        int minutes = row.value.optInt(RepeatReminder.MINUTES);
        return RepeatReminder.valid(row.value.optLong(RepeatReminder.ANCHOR), minutes) ? minutes : 0;
    }

    private static void validateRepeat(int minutes) {
        if (minutes < 0 || minutes > MAX_REPEAT_MINUTES) {
            throw new IllegalArgumentException("Choose an interval between 1 and " + MAX_REPEAT_MINUTES + " minutes.");
        }
    }

    private static void clearRepeat(JSONObject task) {
        task.remove(WIDGET_UNDO);
        task.remove(RepeatReminder.MINUTES);
        task.remove(RepeatReminder.ANCHOR);
    }

    private static void writeRepeat(JSONObject task, Entry entry, int minutes) {
        if (minutes == 0) {
            clearRepeat(task);
            return;
        }
        if (task.optInt(RepeatReminder.MINUTES) != minutes
                || !RepeatReminder.valid(task.optLong(RepeatReminder.ANCHOR), minutes)) {
            ZoneId zone = ZoneId.systemDefault();
            long now = System.currentTimeMillis();
            long day = entry.date.atStartOfDay(zone).toInstant().toEpochMilli();
            long first = entry.start == null ? 0 : entry.date.atTime(entry.start).atZone(zone).toInstant().toEpochMilli();
            long anchor = first > now ? first : Math.max(now, day) + minutes * 60_000L;
            if (!RepeatReminder.valid(anchor, minutes)) throw new IllegalArgumentException("Choose a valid reminder date.");
            Store.put(task, RepeatReminder.MINUTES, minutes);
            Store.put(task, RepeatReminder.ANCHOR, anchor);
        }
        task.remove("reminder");
    }

    private static void addEntries(List<Entry> entries, JSONArray values, boolean event) {
        for (int i = 0; i < values.length(); i++) {
            JSONObject value = values.optJSONObject(i);
            if (value != null && !value.optString("id").isEmpty()) entries.add(read(value, event));
        }
    }

    private static Entry read(JSONObject value, boolean event) {
        LocalDate date;
        try {
            date = LocalDate.parse(value.optString("due"));
        } catch (DateTimeParseException ignored) {
            date = LocalDate.now();
        }
        boolean important=value.has("calendarImportant")?value.optBoolean("calendarImportant"):
            "High".equalsIgnoreCase(value.optString("priority"));
        boolean done=!event&&value.optBoolean("done");
        String completed=value.optString("completedOn");
        return new Entry(value.optString("id"), value.optString("name", event ? "Event" : "Task"),
                date, readTime(value.optString(START)), readTime(value.optString(END)),
                value.optString(NOTES), event, done,important,
                done&&DailyMath.validDate(completed)?LocalDate.parse(completed):null, ItemStyle.saved(value,event));
    }

    private static LocalTime readTime(String value) {
        if (value.isEmpty()) return null;
        try {
            return atMinute(LocalTime.parse(value));
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static LocalTime atMinute(LocalTime value) {
        return value == null ? null : value.withSecond(0).withNano(0);
    }

    private static void retainReminderTime(JSONObject task, LocalDate date) {
        String reminder = task.optString("reminder");
        if (reminder.isEmpty()) return;
        try {
            LocalDateTime oldReminder = LocalDateTime.parse(reminder);
            if (!date.equals(oldReminder.toLocalDate())) {
                Store.put(task, "reminder", date.atTime(oldReminder.toLocalTime()).toString());
            }
        } catch (DateTimeParseException ignored) {
            // Legacy malformed reminders are already ignored by Store.sync.
        }
    }

    private static Row locate(Store store, String id) {
        if (id == null || id.isEmpty()) return null;
        Row task = locate(store.get(TASKS), id, false);
        return task == null ? locate(store.get(EVENTS), id, true) : task;
    }

    private static Row locate(JSONArray source, String id, boolean event) {
        for (int i = 0; i < source.length(); i++) {
            JSONObject value = source.optJSONObject(i);
            if (value != null && id.equals(value.optString("id"))) {
                return new Row(source, i, value, event);
            }
        }
        return null;
    }

    private static final class Row {
        final JSONArray source;
        final int index;
        final JSONObject value;
        final boolean event;

        Row(JSONArray source, int index, JSONObject value, boolean event) {
            this.source = source;
            this.index = index;
            this.value = value;
            this.event = event;
        }
    }
}
