package org.arete.discipline;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Real Android preferences, isolated from existing planner, memory and drafts. */
final class AuraMemoryDeviceChecks {
    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    static void run(Context context) {
        String prefix = "qa_aura_" + UUID.randomUUID() + "_";
        Set<String> files = new HashSet<>();
        Context isolated = new ContextWrapper(context) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                files.add(prefix + name);
                return super.getSharedPreferences(prefix + name, mode);
            }
        };
        try {
            memory(isolated);
            drafts(isolated);
        } finally {
            // Flush queued apply() writes before removing only this run's files.
            for (String file : files) {
                context.getSharedPreferences(file, 0).edit().clear().commit();
                context.deleteSharedPreferences(file);
            }
        }
    }

    private static void memory(Context c) {
        ZonedDateTime noon = ZonedDateTime.now().with(LocalTime.NOON);
        LocalDate day = noon.toLocalDate();
        String id = "walk";
        JSONObject data = Store.fresh();
        Store.array(data, "habits").put(Store.obj("id", id, "name", "Private walk",
                "start", day.minusDays(7).toString()));
        for (int i = 1; i <= 4; i++) {
            Store.array(Store.object(data, "logs"), day.minusDays(i).toString()).put(id);
        }
        // Load a saved planner directly without scheduling reminders or updating launcher widgets.
        check(c.getSharedPreferences("native_state", 0).edit().putString("data", data.toString()).commit(),
                "Save test planner");
        SharedPreferences prefs = c.getSharedPreferences("arete_aura_memory", 0);
        AuraMemory.Report first = AuraMemory.read(c, noon);
        check(first.enabled && first.suggestion != null && first.suggestion.habit
                && id.equals(first.suggestion.id), "Learn a routine from saved check-ins");
        check(prefs.contains(AuraMemory.key('H', day.minusDays(1).toEpochDay(), id))
                && !prefs.getAll().toString().contains("Private walk"), "Remember dates without copying names");
        AuraMemory.skip(c, first.suggestion);
        check(AuraMemory.read(c, noon).suggestion == null, "Skip persists today");
        check(AuraMemory.read(c, noon.plusDays(1)).suggestion != null, "Skip expires tomorrow");
        AuraMemory.setEnabled(c, false);
        AuraMemory.checkIn(c, id, day.toString(), true);
        String today = AuraMemory.key('H', day.toEpochDay(), id);
        check(!prefs.contains(today) && !AuraMemory.read(c, noon).enabled, "Pause blocks new learning");
        AuraMemory.setEnabled(c, true);
        check(!AuraMemory.read(c, noon).patterns.isEmpty(), "Resume retains existing memory");
        AuraMemory.checkIn(c, id, day.toString(), true);
        check(prefs.contains(today), "New observation persists");
        AuraMemory.checkIn(c, id, day.toString(), false);
        check(!prefs.contains(today), "Undo removes the observation");
        AuraMemory.setEnabled(c, false);
        AuraMemory.clear(c);
        check(!AuraMemory.enabled(c), "Reset preserves opt-out");
        AuraMemory.setEnabled(c, true);
        check(AuraMemory.read(c, noon).patterns.isEmpty() && AuraMemory.read(c, noon).suggestion == null
                && new Store(c).done(id, day.minusDays(1).toString()), "Reset does not relearn old planner data");
    }

    private static void drafts(Context c) {
        LocalDate day = LocalDate.now().plusDays(1);
        LocalTime at = LocalTime.of(9, 30);
        PlannerDraft draft = PlannerDraft.start(c);
        draft.keep(c, "Call", "Bring notes", day, at, at.plusHours(1), false, false, 20);
        List<PlannerDraft> saved = PlannerDraft.pending(c);
        check(saved.size() == 1, "One pending draft");
        PlannerDraft read = saved.get(0);
        CalendarStore.Entry row = read.entry;
        check(read.key.equals(draft.key) && row.title.equals("Call") && row.notes.equals("Bring notes")
                && day.equals(row.date) && at.equals(row.start) && at.plusHours(1).equals(row.end)
                && !row.event && read.interval == 20, "Task draft round trip");
        read.keep(c, "Meet", "", day, null, null, true, true, 20);
        PlannerDraft meeting = PlannerDraft.pending(c).get(0);
        check(meeting.entry.event && meeting.meeting && meeting.interval == 0
                && meeting.entry.start == null && meeting.entry.end == null, "Meeting draft replaces task");
        SharedPreferences prefs = c.getSharedPreferences("arete_planner_drafts", 0);
        prefs.edit().putString(draft.key, Store.obj("saved", 0L, "title", "Expired",
                "date", day.toString(), "notes", "", "event", false, "start", "", "end", "").toString()).apply();
        check(PlannerDraft.pending(c).isEmpty() && !prefs.contains(draft.key), "Expired draft removed");
        draft.keep(c, "New task", "", day, null, null, false, false, 0);
        PlannerDraft.clear(c);
        read.keep(c, "Stale form", "", day, null, null, false, false, 0);
        check(PlannerDraft.pending(c).isEmpty(), "A stale edit cannot revive a cleared draft");
        check(new CalendarStore(c).all().isEmpty(), "No planner entries created by drafts");
    }
}
