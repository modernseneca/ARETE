package org.arete.discipline;

import org.arete.discipline.AuraMemory.Habit;
import org.arete.discipline.AuraMemory.Input;
import org.arete.discipline.AuraMemory.Report;
import org.arete.discipline.AuraMemory.Task;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/** Deterministic local checks for the recommendation model. No Android device required. */
public final class AuraMemoryChecks {
    private static final ZonedDateTime NOW = ZonedDateTime.parse("2027-01-01T10:30:00+03:00[Africa/Dar_es_Salaam]");
    private static final long TODAY = NOW.toLocalDate().toEpochDay();

    private static void check(boolean pass, String label) {
        if (!pass) throw new AssertionError(label);
        System.out.println("PASS " + label);
    }

    private static void task(Input input, String id, int daysAgo, boolean important) {
        input.tasks.add(id);
        input.open.add(new Task(id, "Plan " + id, TODAY - daysAgo, important));
    }

    private static void finish(Input input, String id, int daysAgo, int hour, char kind) {
        input.finished.put(id, TODAY - daysAgo);
        if (!input.accept(AuraMemory.key(kind, TODAY - daysAgo, id), hour, true))
            throw new AssertionError("Missing work sample");
    }

    private static void checkIn(Input input, Habit habit, int daysAgo, int hour) {
        habit.days.add(TODAY - daysAgo);
        if (!input.accept(AuraMemory.key('H', TODAY - daysAgo, habit.id), hour, true))
            throw new AssertionError("Missing habit sample");
    }

    public static void main(String[] args) {
        Input fresh = new Input(NOW, true);
        check(fresh.analyze(false).patterns.isEmpty() && fresh.analyze(false).suggestion == null,
                "Fresh planner has no invented pattern");
        LocalDate day = NOW.toLocalDate();
        LocalTime t = LocalTime.NOON;
        check(AuraMemory.shift(day, null, day.plusDays(1), null) == 1, "Moving a due date later counts");
        check(AuraMemory.shift(day, null, day, t) == 0, "First choice of time is not a postponement");
        check(AuraMemory.shift(day, t, day, t.plusMinutes(29)) == 0, "Minor corrections are ignored");
        check(AuraMemory.shift(day, t, day, t.plusMinutes(30)) == 1, "Moving by half an hour counts");
        check(AuraMemory.shift(day, t, day, t.minusMinutes(35)) == -1
                && AuraMemory.shift(day, t, day.minusDays(1), t) == -1, "Moving back reverses a same-day observation");

        task(fresh, "b", 1, false);
        String last = AuraMemory.key('M', TODAY - 1, "b");
        check(fresh.accept(last, 1, true) && fresh.accept(last, 1, true)
                && fresh.analyze(false).suggestion == null, "Repeated edits on one date produce only one vote");
        check(!fresh.accept("M:broken:b", 1, true)
                && !fresh.accept(AuraMemory.key('M', TODAY + 1, "b"), 1, true)
                && !fresh.accept(AuraMemory.key('M', TODAY - 28, "b"), 1, true),
                "Malformed, future and expired observations do not count");
        check(fresh.accept(AuraMemory.key('M', TODAY - 27, "b"), 1, true)
                && fresh.analyze(false).suggestion.id.equals("b"), "Two actual dates can prompt help for overdue work");
        check(fresh.analyze(true).suggestion == null && fresh.analyze(true).patterns.size() == 1,
                "Skip today suppresses suggestions without forgetting progress");
        fresh.open.clear();
        check(fresh.analyze(false).suggestion == null, "Completed or already scheduled work is not suggested");
        fresh.tasks.clear();
        check(!fresh.accept(last, 1, true), "Removed task observation discarded");
        Input old = new Input(NOW, true);
        task(old, "b", 1, false);
        old.accept(AuraMemory.key('M', TODAY - 8, "b"), 1, true);
        old.accept(AuraMemory.key('M', TODAY - 9, "b"), 1, true);
        check(old.analyze(false).suggestion == null, "No stale postponement nudges");

        Input work = new Input(NOW, false);
        task(work, "a", 1, false);
        task(work, "b", 0, true);
        finish(work, "finished1", 1, 14, 'F');
        finish(work, "finished2", 1, 14, 'F');
        finish(work, "finished3", 2, 15, 'F');
        check(work.analyze(false).suggestion == null, "An unusually busy day cannot establish a routine");
        finish(work, "finished4", 3, 16, 'F');
        Report suggestion = work.analyze(false);
        check(suggestion.suggestion.preferred.equals(LocalTime.of(15, 0))
                && suggestion.suggestion.message.contains("3 PM"), "Cluster of local completion hours gives a preferred time");
        check(suggestion.suggestion.id.equals("b") && !suggestion.suggestion.habit, "Important task prioritized");
        finish(work, "finished5", 4, 6, 'F');
        finish(work, "finished6", 5, 8, 'F');
        check(work.analyze(false).suggestion != null, "Three of five matching days qualify");
        finish(work, "finished7", 6, 23, 'F');
        check(work.analyze(false).suggestion == null, "Scattered hours below 60% confidence give no prediction");
        check(!work.accept(AuraMemory.key('F', TODAY - 1, "removed"), 14, true)
                && !work.accept(AuraMemory.key('F', TODAY - 1, "finished1"), 79, true),
                "Undone task samples and invalid times are ignored");

        Input planned = new Input(NOW, true);
        task(planned, "x", 0, false);
        for (int i = 1; i <= 3; i++) finish(planned, "p" + i, i, 17, 'P');
        check(planned.analyze(false).suggestion.message.contains("scheduled")
                && planned.analyze(false).suggestion.message.contains("17:00"),
                "Scheduled history is explicitly distinguished from actual completion");
        Input lost = new Input(NOW, true);
        task(lost, "x", 0, false);
        for (int i = 8; i <= 10; i++) finish(lost, "p" + i, i, 17, 'P');
        check(lost.analyze(false).suggestion == null, "Old time preferences fade without recent evidence");

        Input habits = new Input(NOW, true);
        Habit walk = new Habit("walk", "Walk", false, null);
        habits.habits.put(walk.id, walk);
        for (int i = 1; i <= 3; i++) checkIn(habits, walk, i, -1);
        check(habits.analyze(false).suggestion == null, "Three date-only marks do not invent a check-in time");
        checkIn(habits, walk, 4, -1);
        check(habits.analyze(false).suggestion.habit && habits.analyze(false).suggestion.preferred == null
                && habits.analyze(false).suggestion.message.contains("4 of the last 7"), "Four check-ins in a week offer a gentle prompt");
        for (int i = 1; i <= 3; i++) checkIn(habits, walk, i, 9);
        check(habits.analyze(false).suggestion.key.equals("habit-time:walk")
                && habits.analyze(false).suggestion.preferred.getHour() == 9, "Known habit time outranks generic check-in");
        Input quiet = new Input(NOW.withHour(1), false);
        quiet.habits.put(walk.id, walk);
        for (int i = 1; i <= 4; i++) checkIn(quiet, walk, i, -1);
        check(quiet.analyze(false).suggestion == null, "Avoid untimed check-in prompts overnight");
        Input evening = new Input(NOW.withHour(21), false);
        evening.habits.put(walk.id, walk);
        for (int i = 1; i <= 4; i++) checkIn(evening, walk, i, 9);
        check(evening.analyze(false).suggestion == null, "Do not prompt a morning habit at night");
        Habit completed = new Habit("walk", "Walk", true, null);
        habits.habits.put(walk.id, completed);
        check(habits.analyze(false).suggestion == null, "No repeat after checking in");
        check(!habits.accept(AuraMemory.key('H', TODAY - 2, "walk"), 9, true),
                "Unmarked historical check-in is excluded");
        habits.habits.put(walk.id, new Habit("walk", "Walk", false, LocalTime.NOON));
        check(habits.analyze(false).suggestion == null, "Respect the user’s later reminder");
        Input paused = new Input(NOW, false);
        check(paused.accept(last, 1, false) && paused.samples.isEmpty(), "Pausing leaves earlier evidence unused");
    }
}
