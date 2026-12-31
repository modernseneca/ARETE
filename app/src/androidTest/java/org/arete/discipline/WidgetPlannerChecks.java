package org.arete.discipline;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Runs in NativeChecks on a disposable emulator. No real launcher widget IDs are used. */
final class WidgetPlannerChecks {
    private static final int WEEK = -7411, TASKS = -7412, HABIT = -7413, OTHER = -7414;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("Launcher widgets — " + label);
    }

    private static void clearSettings(Context c) {
        for (int id : new int[]{WEEK, TASKS, HABIT, OTHER}) MistWidgets.prefs(c, id).edit().clear().apply();
    }

    static void run(Context c) throws Exception {
        Store previous = new Store(c);
        clearSettings(c);
        try {
            Store fixture = new Store(c);
            fixture.data = Store.fresh();
            fixture.save();
            ZonedDateTime now = ZonedDateTime.now();
            LocalDate today = now.toLocalDate();
            CalendarStore calendar = new CalendarStore(c);
            check("Add a task".equals(label(c, TASKS, "tasks", now, R.id.mist_task_name_0)), "empty task action");

            LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            LocalDate chosen = today.equals(monday) ? monday.plusDays(1) : monday;
            CalendarStore.Entry event = calendar.save(new CalendarStore.Entry(null, "Widget appointment", chosen,
                null, null, "", true, false));
            MistPlanner.act(c, WEEK, "selectDay", chosen.toString());
            check("Widget appointment".equals(label(c, WEEK, "week", now, R.id.mist_week_title)),
                "selected weekday shows its own event");
            MistPlanner.act(c, WEEK, "selectDay", chosen.plusWeeks(1).toString());
            check(chosen.toString().equals(MistWidgets.prefs(c, WEEK).getString("selected", "")), "reject stale week");
            check("Nothing planned".equals(label(c, OTHER, "week", now, R.id.mist_week_title)), "independent copies");
            check("Nothing planned".equals(label(c, WEEK, "week", now.plusWeeks(1), R.id.mist_week_title)), "reset after rollover");
            check(calendar.remove(event.id), "remove fixture appointment");
            CalendarStore.Entry other = calendar.save(new CalendarStore.Entry(null, "Prepare brief", chosen,
                null, null, "", false, false));
            String weekly = today + "|" + chosen + "|";
            check("Prepare brief".equals(label(c, WEEK, "week", now, R.id.mist_week_title)), "selected day task");
            MistPlanner.act(c, WEEK, "weekTask", today.minusDays(1) + "|" + chosen + "|0|" + other.id);
            MistPlanner.act(c, OTHER, "weekTask", weekly + "0|" + other.id);
            check(!calendar.find(other.id).done, "ignore stale week or different selection");
            MistPlanner.act(c, WEEK, "weekTask", weekly + "0|" + other.id);
            MistPlanner.act(c, WEEK, "weekTask", weekly + "0|" + other.id);
            check(calendar.find(other.id).done, "complete selected task exactly once");
            check("Undo".equals(label(c, WEEK, "week", now, R.id.mist_week_reset)), "offer week undo");
            MistPlanner.act(c, WEEK, "weekTask", weekly + "1|" + other.id);
            check(!calendar.find(other.id).done && calendar.remove(other.id), "restore selected task");

            CalendarStore.Entry task = calendar.save(new CalendarStore.Entry(null, "Widget task", today,
                null, null, "", false, false), 20);
            long anchor = calendar.nextRepeatReminder(task.id);
            String open = today + "|0|" + task.id;
            String closed = today + "|1|" + task.id;
            MistPlanner.act(c, TASKS, "task", today.minusDays(1) + "|0|" + task.id);
            check(!calendar.find(task.id).done && anchor > 0, "reject old task button");
            MistPlanner.act(c, TASKS, "task", open);
            MistPlanner.act(c, TASKS, "task", open);
            CalendarStore reloaded = new CalendarStore(c);
            check(reloaded.find(task.id).done && reloaded.repeatReminder(task.id) == 0,
                "complete once and cancel repeat");
            check("1 of 1 done".equals(label(c, TASKS, "tasks", now, R.id.mist_task_count)), "task counter");
            MistPlanner.act(c, TASKS, "task", closed);
            check(!reloaded.find(task.id).done && reloaded.repeatReminder(task.id) == 20
                && reloaded.nextRepeatReminder(task.id) == anchor, "restore original interval and anchor");
            MistPlanner.act(c, TASKS, "task", open);
            reloaded.setDone(task.id, false);
            check(reloaded.repeatReminder(task.id) == 0, "ordinary reopen leaves repeats off");
            reloaded.setRepeatReminder(task.id, 10);
            MistPlanner.act(c, TASKS, "task", open);
            reloaded.setRepeatReminder(task.id, 0);
            MistPlanner.act(c, TASKS, "task", closed);
            check(reloaded.repeatReminder(task.id) == 0, "explicit cancellation invalidates saved repeat");
            check(reloaded.remove(task.id), "remove fixture task");
            MistPlanner.act(c, TASKS, "task", open);
            check(reloaded.find(task.id) == null, "ignore deleted task");

            Store tracker = new Store(c);
            tracker.get("habits").put(Store.obj("id", "walk", "name", "Walk", "start", today.toString()));
            tracker.get("habits").put(Store.obj("id", "read", "name", "Read", "start", today.toString()));
            tracker.save();
            MistPlanner.act(c, HABIT, "habitNext", today + "|walk");
            check(label(c, HABIT, "habit", now, R.id.mist_habit_name).startsWith("Read"), "cycle habit");
            check(label(c, OTHER, "habit", now, R.id.mist_habit_name).startsWith("Walk"), "independent habit copies");
            MistPlanner.act(c, HABIT, "checkin", today + "|0|walk");
            MistPlanner.act(c, HABIT, "checkin", today.minusDays(1) + "|0|read");
            check(new Store(c).stats(today)[0] == 0, "obsolete habit button");
            MistPlanner.act(c, HABIT, "checkin", today + "|0|read");
            MistPlanner.act(c, HABIT, "checkin", today + "|0|read");
            check(new Store(c).done("read", today.toString()), "check in once");
            MistPlanner.act(c, HABIT, "checkin", today + "|1|read");
            check(new Store(c).stats(today)[0] == 0, "undo habit check-in");
            MistPlanner.act(c, HABIT, "habitNext", today + "|read");
            check(label(c, HABIT, "habit", now, R.id.mist_habit_name).startsWith("Walk"), "wrap around");
        } finally {
            clearSettings(c);
            previous.save();
        }
    }

    private static String label(Context c, int id, String kind, ZonedDateTime now, int field) throws Exception {
        android.widget.RemoteViews views = MistPlanner.render(c, id, kind, now, false, 332, 160, false);
        FutureTask<String> inspect = new FutureTask<>(() -> {
            TextView text = views.apply(c, new FrameLayout(c)).findViewById(field);
            return text.getText().toString();
        });
        if (Looper.myLooper() == Looper.getMainLooper()) inspect.run();
        else new Handler(c.getMainLooper()).post(inspect);
        return inspect.get(10, TimeUnit.SECONDS);
    }
}
