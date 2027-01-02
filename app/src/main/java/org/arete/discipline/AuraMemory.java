package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Optional, device-only routines. No task titles, notes, linked events, health records
 * or user profile fields enter this store. Human-readable copy comes from the current
 * planner snapshot. The model never changes a task, reminder, habit or calendar.
 */
final class AuraMemory {
    private static final String PREFS = "arete_aura_memory";
    private static final String ENABLED = "enabled", SEEDED = "seeded", SKIPPED = "skipped";
    private static final int DAYS = 28;
    private static final int UNKNOWN_HOUR = -1;
    private static long lastSweep = Long.MIN_VALUE;
    private static final char MOVE = 'M', FINISH = 'F', PLANNED = 'P', CHECK = 'H';

    private AuraMemory() {}

    static final class Report {
        final boolean enabled;
        final List<String> patterns;
        final Suggestion suggestion;

        Report(boolean enabled, List<String> patterns, Suggestion suggestion) {
            this.enabled = enabled;
            this.patterns = Collections.unmodifiableList(new ArrayList<>(patterns));
            this.suggestion = suggestion;
        }
    }

    static final class Suggestion {
        final String key, title, message, id;
        final boolean habit;
        final LocalTime preferred;

        private Suggestion(String type, String title, String message, String id, boolean habit, LocalTime preferred) {
            this.key = type + ":" + id;
            this.title = title;
            this.message = message;
            this.id = id;
            this.habit = habit;
            this.preferred = preferred;
        }
    }

    private static SharedPreferences memory(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return memory(context).getBoolean(ENABLED, true);
    }

    static synchronized void setEnabled(Context context, boolean enabled) {
        SharedPreferences.Editor edit = memory(context).edit().putBoolean(ENABLED, enabled);
        // A pause before the first read must not import the paused period on resume.
        if (!enabled) edit.putBoolean(SEEDED, true);
        edit.apply();
    }

    static synchronized void clear(Context context) {
        // Preserve opt-out. Only future interactions can teach Aura after a reset.
        memory(context).edit().clear().putBoolean(ENABLED, enabled(context))
                .putBoolean(SEEDED, true).apply();
    }

    static synchronized void skip(Context context, Suggestion suggestion) {
        if (suggestion != null) memory(context).edit().putLong(SKIPPED, LocalDate.now().toEpochDay()).apply();
    }

    // Each key represents ONE kind of interaction per item per local date.
    // Example: H:<day>:<id> -> check-in hour. A second toggle removes the sample.
    static String key(char kind, long date, String id) {
        return kind + ":" + date + ":" + id;
    }

    private static long sampleDate(String key) {
        if (key.length() < 5 || key.charAt(1) != ':') return Long.MIN_VALUE;
        int cut = key.indexOf(':', 2);
        if (cut < 3 || cut == key.length() - 1) return Long.MIN_VALUE;
        try { return Long.parseLong(key.substring(2, cut)); }
        catch (NumberFormatException ignored) { return Long.MIN_VALUE; }
    }

    // Widget-only use can go weeks without a Today read. Drop expired
    // observations even then, in the same write as the first new sample.
    private static SharedPreferences.Editor observe(SharedPreferences prefs, long today) {
        SharedPreferences.Editor edit = prefs.edit();
        if (lastSweep != today) {
            for (String key : prefs.getAll().keySet()) {
                if (key.length() > 1 && key.charAt(1) == ':' && sampleDate(key) <= today - DAYS) edit.remove(key);
            }
            lastSweep = today;
        }
        return edit;
    }

    private static void forget(SharedPreferences prefs, SharedPreferences.Editor edit, String id, boolean completionOnly) {
        for (String key : prefs.getAll().keySet()) {
            if (key.length() < 4 || key.charAt(1) != ':' || !key.endsWith(":" + id)) continue;
            if (!completionOnly || key.charAt(0) == FINISH || key.charAt(0) == PLANNED) edit.remove(key);
        }
    }

    static synchronized void forget(Context context, String id) {
        SharedPreferences prefs = memory(context);
        SharedPreferences.Editor edit = prefs.edit();
        forget(prefs, edit, id, false);
        edit.apply();
    }

    static synchronized void checkIn(Context context, String id, String forDate, boolean checked) {
        if (!DailyMath.validDate(forDate)) return;
        ZonedDateTime now = ZonedDateTime.now();
        LocalDate day = LocalDate.parse(forDate);
        String key = key(CHECK, day.toEpochDay(), id);
        if (!checked) memory(context).edit().remove(key).apply();
        else if (enabled(context) && day.equals(now.toLocalDate())) {
            observe(memory(context), day.toEpochDay()).putInt(key, now.getHour()).apply();
        }
    }

    static synchronized void completion(Context context, String id, boolean done) {
        SharedPreferences prefs = memory(context);
        ZonedDateTime now = ZonedDateTime.now();
        long today = now.toLocalDate().toEpochDay();
        SharedPreferences.Editor edit = observe(prefs, today);
        forget(prefs, edit, id, true);
        if (done && enabled(context)) edit.putInt(key(FINISH, today, id), now.getHour());
        edit.apply();
    }

    static int shift(LocalDate date, LocalTime start, LocalDate newDate, LocalTime newStart) {
        if (!date.equals(newDate)) return newDate.isAfter(date) ? 1 : -1;
        if (start == null || newStart == null) return 0;
        int minutes = (newStart.toSecondOfDay() - start.toSecondOfDay()) / 60;
        return minutes >= 30 ? 1 : minutes <= -30 ? -1 : 0;
    }

    static synchronized void moved(Context context, String id, int direction) {
        if (direction == 0) return;
        long today = LocalDate.now().toEpochDay();
        String key = key(MOVE, today, id);
        if (direction < 0) memory(context).edit().remove(key).apply();
        else if (enabled(context)) observe(memory(context), today).putInt(key, 1).apply();
    }

    static void edited(Context context, CalendarStore.Entry before, CalendarStore.Entry after) {
        if (after.event) {
            if (before != null && !before.event) forget(context, before.id);
            return;
        }
        if (before == null || before.event) {
            if (after.done) completion(context, after.id, true);
            return;
        }
        if (before.done != after.done) completion(context, after.id, after.done);
        else if (!after.done) moved(context, after.id, shift(before.date, before.start, after.date, after.start));
    }

    static synchronized Report read(Context context, ZonedDateTime now) {
        SharedPreferences prefs = memory(context);
        boolean enabled = enabled(context);
        long day = now.toLocalDate().toEpochDay();
        Map<String, ?> saved = prefs.getAll();
        SharedPreferences.Editor edit = prefs.edit();
        Input input = new Input(now, DateFormat.is24HourFormat(context));
        boolean seed = enabled && !prefs.getBoolean(SEEDED, false);
        if (enabled) input.load(new Store(context), seed);
        if (seed) {
            // Old logs know dates, not check-in hours. Scheduled start times are
            // distinct from actual completion times and never mixed with them.
            for (Map.Entry<String, Integer> entry : input.samples.entrySet()) {
                if (!saved.containsKey(entry.getKey())) edit.putInt(entry.getKey(), entry.getValue());
            }
            edit.putBoolean(SEEDED, true);
        }
        for (Map.Entry<String, ?> record : saved.entrySet()) {
            String key = record.getKey();
            if (key.length() < 4 || key.charAt(1) != ':') continue;
            if (!(record.getValue() instanceof Integer) || !input.accept(key, (Integer) record.getValue(), enabled)) {
                edit.remove(key);
            }
        }
        edit.apply();
        if (!enabled) return new Report(false, Collections.emptyList(), null);
        return input.analyze(prefs.getLong(SKIPPED, Long.MIN_VALUE) == day);
    }

    static final class Task {
        final String id, name;
        final long due;
        final boolean important;

        Task(String id, String name, long due, boolean important) {
            this.id = id;
            this.name = name;
            this.due = due;
            this.important = important;
        }
    }

    static final class Habit {
        final String id, name;
        final boolean done;
        final LocalTime reminder;
        final Set<Long> days = new HashSet<>();

        Habit(String id, String name, boolean done, LocalTime reminder) {
            this.id = id;
            this.name = name;
            this.done = done;
            this.reminder = reminder;
        }
    }

    /** In-memory snapshot. Keeping analysis independent of Android makes time and
     * history boundaries testable without a mock phone or changing its clock. */
    static final class Input {
        final long today;
        final LocalTime time;
        final DateTimeFormatter clock;
        final List<Task> open = new ArrayList<>();
        final Map<String, Long> finished = new HashMap<>();
        final Set<String> tasks = new HashSet<>();
        final Map<String, Habit> habits = new java.util.LinkedHashMap<>();
        final Map<String, Integer> samples = new HashMap<>();

        Input(ZonedDateTime now, boolean military) {
            today = now.toLocalDate().toEpochDay();
            time = now.toLocalTime();
            clock = DateTimeFormatter.ofPattern(military ? "HH:mm" : "h a", Locale.ENGLISH);
        }

        private void load(Store store, boolean seed) {
            for (JSONObject row : Store.items(store.get("tasks"))) {
                String id = row.optString("id");
                String due = row.optString("due");
                if (id.isEmpty() || !DailyMath.validDate(due)) continue;
                tasks.add(id);
                long date = LocalDate.parse(due).toEpochDay();
                String start = row.optString("calendarStart");
                if (row.optBoolean("done")) {
                    String completed = row.optString("completedOn");
                    if (!DailyMath.validDate(completed)) continue;
                    long when = LocalDate.parse(completed).toEpochDay();
                    finished.put(id, when);
                    if (seed && when == date && recent(when) && DailyMath.validTime(start)
                            && !memory(store.context).contains(key(FINISH, when, id))) {
                        samples.put(key(PLANNED, when, id), LocalTime.parse(start).getHour());
                    }
                } else if (date < today || date == today && !DailyMath.validTime(start)) {
                    boolean important = row.optBoolean("calendarImportant",
                            "High".equalsIgnoreCase(row.optString("priority")));
                    open.add(new Task(id, row.optString("name", "Task"), date, important));
                }
            }
            LocalDate date = LocalDate.ofEpochDay(today);
            for (JSONObject row : store.active(date)) {
                String id = row.optString("id");
                if (id.isEmpty()) continue;
                String reminder = row.optString("time");
                habits.put(id, new Habit(id, row.optString("name", "Habit"), store.done(id, date.toString()),
                        DailyMath.validTime(reminder) ? LocalTime.parse(reminder) : null));
            }
            JSONObject logs = store.data.optJSONObject("logs");
            for (int back = 0; logs != null && back < DAYS; back++) {
                long day = today - back;
                JSONArray checks = logs.optJSONArray(LocalDate.ofEpochDay(day).toString());
                for (int i = 0; checks != null && i < checks.length(); i++) {
                    Habit habit = habits.get(checks.optString(i));
                    if (habit == null) continue;
                    habit.days.add(day);
                    if (seed) samples.put(key(CHECK, day, habit.id), UNKNOWN_HOUR);
                }
            }
        }

        boolean recent(long when) {
            return when > today - DAYS && when <= today;
        }

        boolean accept(String key, int value, boolean learning) {
            long day = sampleDate(key);
            if (!recent(day)) return false;
            if (!learning) return true;
            String id = key.substring(key.indexOf(':', 2) + 1);
            char type = key.charAt(0);
            if (type == CHECK) {
                Habit habit = habits.get(id);
                if (habit == null || !habit.days.contains(day) || value < UNKNOWN_HOUR || value > 23) return false;
            } else if (type == MOVE) {
                if (!tasks.contains(id) || value != 1) return false;
            } else if (type == FINISH || type == PLANNED) {
                if (!Long.valueOf(day).equals(finished.get(id)) || value < 0 || value > 23) return false;
            } else return false;
            samples.put(key, value);
            return true;
        }

        Report analyze(boolean skipped) {
            List<String> patterns = new ArrayList<>();
            Map<String, List<Long>> moves = new HashMap<>();
            Map<String, Map<Long, Integer>> checks = new HashMap<>();
            Map<Long, Integer> completions = new HashMap<>(), plans = new HashMap<>();
            for (Map.Entry<String, Integer> row : samples.entrySet()) {
                String key = row.getKey();
                int cut = key.indexOf(':', 2);
                long day = Long.parseLong(key.substring(2, cut));
                String id = key.substring(cut + 1);
                int hour = row.getValue();
                switch (key.charAt(0)) {
                    case CHECK:
                        checks.computeIfAbsent(id, ignored -> new HashMap<>()).put(day, hour);
                        break;
                    case MOVE:
                        moves.computeIfAbsent(id, ignored -> new ArrayList<>()).add(day);
                        break;
                    case FINISH:
                        completions.merge(day, hour, Math::min);
                        break;
                    case PLANNED:
                        plans.merge(day, hour, Math::min);
                        break;
                }
            }

            // One vote per date, using the first completion. Timing is a suggestion,
            // never a claim about when the user actually started working.
            Routine work = routine(completions);
            boolean scheduled = work == null;
            if (scheduled) work = routine(plans);
            String workPattern = null;
            if (work != null) {
                workPattern = (scheduled ? "Your first scheduled task was" : "You checked off your first task")
                        + " around " + work.at.format(clock) + " on " + work.count + " of " + work.total
                        + (scheduled ? " recent days with timed, completed tasks." : " days with completed tasks.");
                patterns.add(workPattern);
            }
            LocalTime preferred = work != null && work.at.isAfter(time) ? work.at : null;
            open.sort(Comparator.comparing((Task t) -> !t.important).thenComparingLong(t -> t.due)
                    .thenComparing(t -> t.id));
            Suggestion deferred = null, timedHabit = null, consistentHabit = null;
            for (Task task : open) {
                List<Long> dates = moves.get(task.id);
                if (dates == null || dates.size() < 2 || Collections.max(dates) < today - 7) continue;
                String reason = "You’ve postponed “" + task.name + "” on " + dates.size() + " different days.";
                patterns.add(reason);
                if (deferred == null) deferred = new Suggestion("moved", task.name, reason
                        + " Would it help to set aside some time for it today?", task.id, false, preferred);
            }
            for (Habit habit : habits.values()) {
                Map<Long, Integer> history = checks.get(habit.id);
                if (history == null) continue;
                Routine routine = routine(history);
                int count = 0;
                for (long day : history.keySet()) if (day >= today - 7 && day < today) count++;
                boolean due = !habit.done && (habit.reminder == null || !time.isBefore(habit.reminder));
                if (routine != null) {
                    String reason = "You checked in on “" + habit.name + "” around " + routine.at.format(clock)
                            + " on " + routine.count + " of " + routine.total + " recorded days.";
                    patterns.add(reason);
                    int since = time.getHour() - routine.at.getHour();
                    if (due && since >= 0 && since < 3 && timedHabit == null)
                        timedHabit = new Suggestion("habit-time", habit.name, reason
                                + " Have you done it today?", habit.id, true, routine.at);
                } else if (count >= 4) {
                    String reason = "You checked in on “" + habit.name + "” on " + count + " of the last 7 days.";
                    patterns.add(reason);
                    if (due && consistentHabit == null && (habit.reminder != null || time.getHour() >= 6))
                        consistentHabit = new Suggestion("habit-week", habit.name, reason
                                + " How’s it going today?", habit.id, true, null);
                }
            }

            Suggestion next = deferred != null ? deferred : timedHabit;
            if (next == null && work != null && !open.isEmpty() && time.getHour() <= work.at.getHour() + 1) {
                Task task = open.get(0);
                next = new Suggestion("work", task.name, workPattern + " Want to make time for “" + task.name
                        + "” today?", task.id, false, preferred);
            }
            if (next == null) next = consistentHabit;
            return new Report(true, patterns, skipped ? null : next);
        }

        Routine routine(Map<Long, Integer> hours) {
            // Pick the strongest three-hour cluster. Unknown
            // hours (older habit logs) count towards consistency but not timing.
            int total = 0;
            int[] frequency = new int[24];
            long[] newest = new long[24];
            java.util.Arrays.fill(newest, Long.MIN_VALUE);
            for (Map.Entry<Long, Integer> sample : hours.entrySet()) {
                long day = sample.getKey();
                int hour = sample.getValue();
                if (day >= today || !recent(day) || hour < 0 || hour > 23) continue;
                total++;
                frequency[hour]++;
                newest[hour] = Math.max(newest[hour], day);
            }
            Routine best = null;
            int distance = Integer.MAX_VALUE;
            for (int center = 0; center < 24; center++) {
                int votes = 0;
                long last = Long.MIN_VALUE;
                for (int h = Math.max(0, center - 1); h <= Math.min(23, center + 1); h++) {
                    votes += frequency[h];
                    last = Math.max(last, newest[h]);
                }
                int adjacent = votes - frequency[center];
                if (votes < 3 || 5 * votes < 3 * total || last < today - 7) continue;
                if (best == null || votes > best.count || votes == best.count && adjacent < distance) {
                    best = new Routine(LocalTime.of(center, 0), votes, total);
                    distance = adjacent;
                }
            }
            return best;
        }
    }

    static final class Routine {
        final LocalTime at;
        final int count, total;

        Routine(LocalTime at, int count, int total) {
            this.at = at;
            this.count = count;
            this.total = total;
        }
    }
}
