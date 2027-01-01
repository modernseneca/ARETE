package org.arete.discipline;

import android.annotation.TargetApi;
import android.content.Context;
import android.health.connect.AggregateRecordsGroupedByDurationResponse;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.StepsRecord;
import android.os.Handler;
import android.os.Looper;
import android.os.OutcomeReceiver;

import org.json.JSONObject;

import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** On-device only. Each brief uses a new snapshot. Nothing is cached or sent to a voice service. */
final class AuraInsights {
    private static final int WEEK = 7;
    private static final int DAYS = WEEK * 2;
    private AuraInsights() {}

    static final class Day {
        final LocalDate date;
        int tasksDone, tasksOpen, habitsDone, habitsOpen;
        Long steps, sleepMinutes;
        private final Map<String, String> checks = new LinkedHashMap<>();
        private String nextTask, nextHabit, finishedTask;
        private boolean priority;

        Day(LocalDate date) { this.date = date; }

        int done() { return tasksDone + habitsDone; }
        int planned() { return done() + tasksOpen + habitsOpen; }

        void addHabit(String id, String name, boolean checked) {
            if (checked) {
                checks.put(id, name);
                habitsDone++;
            } else {
                if (nextHabit == null) nextHabit = name;
                habitsOpen++;
            }
        }
    }

    static final class Report {
        final LocalDate today;
        final boolean monday;
        final List<Day> recent;
        private final List<Day> days = new ArrayList<>();
        boolean stepsConnected, sleepConnected, healthFailed, healthUnavailable = true;
        int overdue;
        boolean plannerFailed, nightInProgress;
        private String earlierTask;
        Long yesterdaySteps;

        Report(LocalDate today) {
            this.today = today;
            monday = today.getDayOfWeek() == DayOfWeek.MONDAY;
            // The oldest selectable date also needs its own seven preceding dates.
            for (int i = DAYS - 1; i >= 0; i--) days.add(new Day(today.minusDays(i)));
            recent = Collections.unmodifiableList(days.subList(DAYS - WEEK, DAYS));
        }

        Day day(LocalDate date) {
            if (date == null) return null;
            long back = ChronoUnit.DAYS.between(date, today);
            return back < 0 || back >= DAYS ? null : days.get(DAYS - 1 - (int) back);
        }

        void addTask(String name, LocalDate due, boolean done, LocalDate completed, boolean important) {
            // A due date cannot tell us when a task from an older backup was completed.
            Day day = day(done ? completed : due);
            if (!done && due.isBefore(today)) {
                overdue++;
                earlierTask = name;
            }
            if (day == null) return;
            if (done) {
                day.tasksDone++;
                day.finishedTask = name;
            } else {
                day.tasksOpen++;
                if (day.nextTask == null || important && !day.priority) {
                    day.nextTask = name;
                    day.priority = important;
                }
            }
        }

        Brief brief(LocalDate selected) {
            Day date = day(selected);
            if (!recent.contains(date)) throw new IllegalArgumentException("Choose one of the seven recent days");
            return new Brief(this, date);
        }
    }

    static Report local(Context context, LocalDate today) {
        return local(new Store(context), new CalendarStore(context).all(), today);
    }

    static Report local(Store tracking, List<CalendarStore.Entry> entries, LocalDate today) {
        Report report = new Report(today);
        for (CalendarStore.Entry entry : entries) {
            if (!entry.event) report.addTask(entry.title, entry.date, entry.done, entry.completedOn, entry.important);
        }
        for (JSONObject habit : Store.items(tracking.get("habits"))) {
            String id = habit.optString("id");
            String from = habit.optString("start", today.toString());
            String to = habit.optString("end");
            for (Day day : report.days) {
                if (DailyMath.active(from, to, day.date))
                    day.addHabit(id, habit.optString("name"), tracking.done(id, day.date.toString()));
            }
        }
        return report;
    }

    /** One main-thread callback, including partial access, permission loss and stalled providers. */
    static void read(Context context, LocalDate today, Consumer<Report> callback) {
        read(context, today, today, callback);
    }

    static void read(Context context, LocalDate today, LocalDate selected, Consumer<Report> callback) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        CompletableFuture.supplyAsync(() -> local(app, today)).exceptionally(error -> {
            Report unavailable = new Report(today);
            unavailable.plannerFailed = true;
            return unavailable;
        }).thenAcceptAsync(report -> {
            ZonedDateTime now = ZonedDateTime.now();
            List<CompletableFuture<?>> pending = new ArrayList<>();
            boolean live = selected.equals(today) && today.equals(now.toLocalDate());
            report.nightInProgress = live && now.getHour() < 5;
            try {
                if (HealthTilesData.isAvailable(app)) {
                    report.stepsConnected = HealthTilesData.granted(app, HealthTilesData.READ_STEPS);
                    report.sleepConnected = HealthTilesData.granted(app, HealthTilesData.READ_SLEEP);
                }
                if (report.stepsConnected && live) {
                    request(app, pending, report, selected.minusDays(1), now.minusDays(1), false,
                            value -> report.yesterdaySteps = value);
                }
                // No need to request health records from any date after the selected day.
                boolean grouped = report.stepsConnected && regularDays(selected, now.getZone());
                for (int i = 0; i <= WEEK; i++) {
                    Day day = report.day(selected.minusDays(i));
                    if (report.stepsConnected && (!grouped || i == 0))
                        request(app, pending, report, day.date, now, false, value -> day.steps = value);
                    if (report.sleepConnected)
                        request(app, pending, report, day.date, now, true, value -> day.sleepMinutes = value);
                }
                if (grouped) StepHistory.read(app, pending, report, selected, now.getZone());
            } catch (RuntimeException unavailable) {
                report.healthFailed = true;
            }
            Runnable timeout = () -> {
                for (CompletableFuture<?> read : pending) {
                    if (read.complete(null)) report.healthFailed = true;
                }
            };
            main.postDelayed(timeout, 4500);
            CompletableFuture.allOf(pending.toArray(new CompletableFuture<?>[0])).whenCompleteAsync((ignored, error) -> {
                main.removeCallbacks(timeout);
                if (report.stepsConnected && !HealthTilesData.granted(app, HealthTilesData.READ_STEPS)) {
                    report.stepsConnected = false;
                    report.yesterdaySteps = null;
                    for (Day day : report.days) day.steps = null;
                }
                if (report.sleepConnected && !HealthTilesData.granted(app, HealthTilesData.READ_SLEEP)) {
                    report.sleepConnected = false;
                    for (Day day : report.days) day.sleepMinutes = null;
                }
                report.healthUnavailable = !report.stepsConnected && !report.sleepConnected;
                callback.accept(report);
            }, main::post);
        }, main::post);
    }

    static Instant start(LocalDate date, ZonedDateTime now, boolean sleep) {
        return (sleep ? date.minusDays(1).atTime(18, 0).atZone(now.getZone())
                : date.atStartOfDay(now.getZone())).toInstant();
    }

    static Instant end(LocalDate date, ZonedDateTime now, boolean sleep) {
        ZonedDateTime limit = sleep ? date.atTime(12, 0).atZone(now.getZone())
                : date.plusDays(1).atStartOfDay(now.getZone());
        return (now.isBefore(limit) ? now : limit).toInstant();
    }

    private static void request(Context app, List<CompletableFuture<?>> pending, Report report, LocalDate date,
                                ZonedDateTime now, boolean sleep, Consumer<Long> save) {
        CompletableFuture<Long> read = HealthTilesData.historyTotal(app, sleep, start(date, now, sleep), end(date, now, sleep));
        pending.add(read);
        read.whenComplete((value, error) -> {
            if (error != null) report.healthFailed = true;
            else if (value != null && value >= 0 && (!sleep || value > 0)) save.accept(value);
        });
    }

    // Group only exact 24-hour days. A clock change needs individual local-midnight windows.
    static boolean regularDays(LocalDate until, ZoneId zone) {
        Instant end = until.atStartOfDay(zone).toInstant();
        for (int i = 1; i <= WEEK; i++) {
            if (!end.minus(Duration.ofDays(i)).equals(until.minusDays(i).atStartOfDay(zone).toInstant()))
                return false;
        }
        return true;
    }

    @TargetApi(34)
    private static final class StepHistory {
        static void read(Context context, List<CompletableFuture<?>> pending, Report report,
                         LocalDate until, ZoneId zone) {
            TimeInstantRangeFilter interval = new TimeInstantRangeFilter.Builder()
                    .setStartTime(until.minusDays(WEEK).atStartOfDay(zone).toInstant())
                    .setEndTime(until.atStartOfDay(zone).toInstant()).build();
            AggregateRecordsRequest<Long> query = new AggregateRecordsRequest.Builder<Long>(interval)
                    .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL).build();
            CompletableFuture<List<AggregateRecordsGroupedByDurationResponse<Long>>> result = new CompletableFuture<>();
            pending.add(result);
            result.whenComplete((rows, error) -> {
                if (error != null) report.healthFailed = true;
                if (rows == null) return;
                for (AggregateRecordsGroupedByDurationResponse<Long> row : rows) {
                    // Empty days may be omitted. Use the bucket timestamp, never its position.
                    LocalDate date = row.getStartTime().atZone(zone).toLocalDate();
                    if (date.isBefore(until.minusDays(WEEK)) || !date.isBefore(until)) continue;
                    Long count = row.get(StepsRecord.STEPS_COUNT_TOTAL);
                    if (count != null && count >= 0) report.day(date).steps = count;
                }
            });
            try {
                context.getSystemService(HealthConnectManager.class).aggregateGroupByDuration(query, Duration.ofDays(1),
                        context.getMainExecutor(), new OutcomeReceiver<>() {
                            @Override public void onResult(List<AggregateRecordsGroupedByDurationResponse<Long>> rows) {
                                result.complete(rows);
                            }
                            @Override public void onError(HealthConnectException error) {
                                result.completeExceptionally(error);
                            }
                        });
            } catch (RuntimeException error) {
                result.completeExceptionally(error);
            }
        }
    }

    private static final class History {
        int tasks, open, habits, possible, active, stepDays, nights, repeatDays;
        long steps, sleep;
        String repeated;

        History(Report report, LocalDate selected) {
            Map<String, Integer> repetitions = new LinkedHashMap<>();
            for (int i = WEEK; i > 0; i--) {
                Day day = report.day(selected.minusDays(i));
                tasks += day.tasksDone;
                open += day.tasksOpen;
                habits += day.habitsDone;
                possible += day.habitsDone + day.habitsOpen;
                if (day.done() > 0) active++;
                for (Map.Entry<String, String> check : day.checks.entrySet()) {
                    int days = repetitions.merge(check.getKey(), 1, Integer::sum);
                    if (days > repeatDays && !check.getValue().trim().isEmpty()) {
                        repeatDays = days;
                        repeated = check.getValue();
                    }
                }
                if (day.steps != null) { steps += day.steps; stepDays++; }
                if (day.sleepMinutes != null) { sleep += day.sleepMinutes; nights++; }
            }
        }

        long meanSteps() { return stepDays == 0 ? 0 : Math.round((double) steps / stepDays); }
        long meanSleep() { return nights == 0 ? 0 : Math.round((double) sleep / nights); }

        String pattern(boolean monday) {
            String when = monday ? "From Monday to Sunday, " : "Over the previous seven days, ";
            if (active == 0) {
                if (monday && open > 0) return count(open, "task") + " from last week "
                        + (open == 1 ? "is" : "are") + " still on your list.";
                return monday ? "I don’t have any check-ins or completed tasks to compare from last week." : "";
            }
            if (repeatDays >= 3) return when + "you kept up with " + quote(repeated)
                    + " on " + repeatDays + " days" + (monday && tasks > 0 ? " and finished " + count(tasks, "task") : "") + ".";
            String work = tasks == 0 ? "" : "finished " + count(tasks, "task");
            if (habits > 0) work += (tasks == 0 ? "" : " and ") + "logged " + count(habits, "habit check-in");
            return when + "you " + work + ".";
        }
    }

    static final class Brief {
        final String headline, message, takeaway, next, week;
        // The four figures below cover only the seven complete dates before the selected day.
        final String range, tasks, habits, steps, sleep;
        private final boolean shorterNight, aboveAverage;

        private Brief(Report report, Day day) {
            boolean today = day.date.equals(report.today);
            History prior = new History(report, day.date);
            LocalDate start = day.date.minusDays(WEEK);
            LocalDate end = day.date.minusDays(1);
            DateTimeFormatter date = DateTimeFormatter.ofPattern(
                    start.getYear() == end.getYear() ? "d MMM" : "d MMM yyyy", Locale.ENGLISH);
            range = start.format(date) + " – " + end.format(date);
            sleep = !report.sleepConnected ? "" : prior.nights == 0 ? "No readings · 0 of 7 nights"
                    : duration(prior.meanSleep()) + " · " + prior.nights + " of 7 nights";
            steps = !report.stepsConnected ? "" : prior.stepDays == 0 ? "No readings · 0 of 7 days"
                    : number(prior.meanSteps()) + " · " + prior.stepDays + " of 7 days";
            habits = prior.possible == 0 ? "None scheduled" : prior.habits + " of " + prior.possible
                    + " checked off · " + DailyMath.percent(prior.habits, prior.possible) + "%";
            tasks = prior.tasks + prior.open == 0 ? "None scheduled" : prior.tasks + " finished · " + prior.open + " still open";
            boolean monday = day.date.getDayOfWeek() == DayOfWeek.MONDAY;
            week = monday ? prior.pattern(true) : "";
            shorterNight = day.sleepMinutes != null && !report.nightInProgress && prior.nights >= 3
                    && day.sleepMinutes + 45 <= prior.meanSleep();
            aboveAverage = day.steps != null && prior.stepDays >= 3 && day.steps > prior.meanSteps();
            int overdue = today ? report.overdue : 0;
            int left = day.tasksOpen + day.habitsOpen + overdue;
            String health = health(day, today, report, prior);
            String plan = plan(day, today, overdue);
            String pattern = monday ? week : prior.pattern(false);
            if (health.isEmpty()) {
                if (pattern.isEmpty()) pattern = noHistory(day, today, left);
                message = plan + "\n\n" + pattern;
            } else {
                boolean includePattern = monday || prior.active > 0 && day.done() == 0
                        || prior.repeatDays >= 3 && !day.checks.containsValue(prior.repeated);
                message = health + "\n\n" + plan + (includePattern ? " " + pattern : "");
            }
            headline = today ? "How your day is going" : "Looking back";
            takeaway = reflect(report, day, prior, today, left);
            next = suggest(day, today, report, monday);
        }

        private static String health(Day day, boolean today, Report report, History prior) {
            String sleep = "";
            if (day.sleepMinutes != null) {
                String amount = duration(day.sleepMinutes);
                boolean partial = today && report.nightInProgress;
                if (partial) sleep = "You’ve logged " + amount + " of sleep so far tonight";
                else if (!today) sleep = "You logged " + amount + " of sleep the night before";
                else if (day.date.getDayOfMonth() % 2 == 0) sleep = "Your sleep came to " + amount + " last night";
                else sleep = "Last night you logged " + amount + " of sleep";
                long delta = day.sleepMinutes - prior.meanSleep();
                if (!partial && prior.nights >= 3) {
                    if (Math.abs(delta) < 15) sleep += ", close to your recent average";
                    else sleep += ", about " + duration(Math.abs(delta))
                            + (delta < 0 ? " less" : " more") + " than your recent average";
                }
                sleep += ".";
            }
            String steps = "";
            if (day.steps != null) {
                steps = (today ? "You’re at " : "You took ") + count(day.steps, "step") + (today ? " so far" : "");
                if (today && report.yesterdaySteps != null && day.steps > report.yesterdaySteps) {
                    steps += ", " + number(day.steps - report.yesterdaySteps) + " more than at this point yesterday";
                } else if (!today && prior.stepDays >= 3 && day.steps > prior.meanSteps()) {
                    steps += ", " + number(day.steps - prior.meanSteps()) + " above your average for the previous seven days";
                }
                steps += ".";
            }
            return (sleep + " " + steps).trim();
        }

        private static String plan(Day day, boolean today, int overdue) {
            String work = "";
            if (day.tasksDone > 0) {
                String task = day.tasksDone == 1 && day.finishedTask != null && !day.finishedTask.trim().isEmpty()
                        ? quote(day.finishedTask) : count(day.tasksDone, "task");
                work = (today && day.tasksDone == 1 && day.date.getDayOfMonth() % 2 == 0
                        ? "taken care of " : "finished ") + task;
            }
            if (day.habitsDone > 0) {
                if (!work.isEmpty()) work += " and ";
                String first = day.checks.isEmpty() ? "" : day.checks.values().iterator().next();
                work += "checked in on " + (day.habitsDone == 1 && !first.trim().isEmpty()
                        ? quote(first) : count(day.habitsDone, "habit"));
            }
            String progress = work.isEmpty() ? "" : (today ? "You’ve " : "You ") + work + ".";
            int tasks = day.tasksOpen + overdue;
            String open = tasks == 0 ? "" : count(tasks, "task");
            if (today && day.habitsOpen > 0) open += (tasks > 0 ? " and " : "") + count(day.habitsOpen, "habit");
            String rest = "";
            if (!open.isEmpty()) {
                if (today) {
                    rest = progress.isEmpty() ? "You have " + open + " on your list" : "That leaves " + open;
                    if (overdue == tasks && tasks > 0 && day.habitsOpen == 0)
                        rest += tasks == 1 ? " from an earlier day" : " from earlier days";
                    else if (overdue > 0) rest += ", including " + count(overdue, "task") + " from earlier days";
                    rest += ".";
                } else rest = open + " from that day " + (tasks == 1 ? "is" : "are") + " still open.";
            }
            if (!today && day.habitsOpen > 0) rest += (rest.isEmpty() ? "" : " ") + count(day.habitsOpen, "habit")
                    + (day.habitsOpen == 1 ? " has" : " have") + " no check-in for that day.";
            if (progress.isEmpty() && rest.isEmpty()) return today
                    ? "I don’t see any tasks or habits on your list for today."
                    : "I don’t see any tasks or habits for that day.";
            return (progress + " " + rest).trim();
        }

        private static String noHistory(Day day, boolean today, int left) {
            if (day.done() > 0) return "That’s the first progress I can see in the past week.";
            if (!today) return "There isn’t enough history here to compare it with the previous week.";
            if (left > 1) return "You can decide what matters most before trying to fit everything in.";
            return "As you check things off, I’ll be able to point out what’s becoming a routine.";
        }

        private String reflect(Report report, Day day, History prior, boolean today, int left) {
            int longest = 1;
            String name = "";
            for (Map.Entry<String, String> habit : day.checks.entrySet()) {
                int streak = 1;
                while (streak <= WEEK && report.day(day.date.minusDays(streak)).checks.containsKey(habit.getKey()))
                    streak++;
                if (streak > longest && !habit.getValue().trim().isEmpty()) {
                    longest = streak;
                    name = habit.getValue();
                }
            }
            if (longest > 1) {
                String run = longest + " days in a row for " + quote(name);
                if (aboveAverage && today) return "You’ve already passed your usual daily step count and kept up "
                        + quote(name) + " for " + longest + " days in a row.";
                if (shorterNight) return "Even with a shorter night, you made it " + run + ".";
                return "That’s " + run + ". That kind of consistency adds up.";
            }
            if (shorterNight && day.done() > 0) return "Even after a shorter night, you made time for your plan.";
            if (shorterNight && today) return "It’s okay to keep your plans light after a shorter night.";
            if (left == 0 && day.done() > 0) return today ? "You’ve finished everything on today’s list."
                    : "You followed through on everything I can see for that day.";
            if (aboveAverage && day.done() > 0) return "You passed your recent daily step average and made time for your list, too.";
            if (day.done() > 0 && prior.active >= 3)
                return "You checked something off on " + prior.active + " of the previous seven days"
                        + (today ? ", and again today." : ", and again that day.");
            if (day.tasksDone > 0 && day.habitsDone > 0)
                return "You made room for a routine alongside your other work.";
            if (day.done() > 0) return "The things you’ve already done count, even with more on your list.";
            if (prior.repeatDays >= 3) return "You’ve found a routine you can come back to.";
            if (aboveAverage && today) return "You’ve already passed your recent average for a full day of steps.";
            if (day.steps != null && day.steps > 0) return "Your steps are part of the effort you put in, too.";
            if (!today) return "A quiet day in your records doesn’t tell the whole story.";
            if (left > 1) return "One priority is enough to start with.";
            if (left == 1) return "You can give that one thing your attention when you’re ready.";
            return "There’s room to choose what matters to you today.";
        }

        String coaching(Report report, LocalDate selected, String choice, int meetings, boolean late) {
            if (!selected.equals(report.today)) return next;
            Day day = report.day(selected);
            int unfinished = day.tasksOpen + day.habitsOpen + report.overdue;
            if (shorterNight && unfinished > 0) {
                String task = day.nextTask == null ? report.earlierTask : day.nextTask;
                if (late) return "If you feel tired, what could you comfortably leave until tomorrow?";
                if (task == null && day.nextHabit == null) return next;
                return task == null ? "If you’re tired, try the easiest version of " + quote(day.nextHabit) + " today."
                        : "If you’re tired, give " + quote(task) + " five minutes and see how you feel.";
            }
            if (late && day.nextTask != null)
                return "Does " + quote(day.nextTask) + " need your attention tonight, or could it wait until tomorrow?";
            if ("C".equals(choice) && meetings > 1 && !late)
                return "With " + meetings + " events today, I’d leave a few minutes between them for yourself.";
            if ("B".equals(choice) && day.nextHabit != null)
                return "Could you fit " + quote(day.nextHabit) + " in after something you already do each day?";
            if ("D".equals(choice) && day.done() > 0 && unfinished == 0)
                return "If it would help you switch off, pick tomorrow’s first task and leave the rest for later.";
            return next;
        }

        private static String suggest(Day day, boolean today, Report report, boolean monday) {
            if (!today) {
                if (day.nextTask != null) return "If " + quote(day.nextTask) + " still matters, give it a new date.";
                if (day.habitsDone > 0) return "What made it easier to keep up with your habits that day?";
                if (day.done() > 0) return "Think of one thing that helped you get started that day.";
                return "If you revisit this day, make a note of something worth remembering.";
            }
            if (day.nextTask != null) {
                String task = quote(day.nextTask);
                if (day.priority) return "Since you marked " + task + " as important, I’d start there.";
                if (monday) return "I’d start the week by setting aside a little time for " + task + ".";
                return "Give " + task + " five minutes. Then decide if you’d like to keep going.";
            }
            if (day.nextHabit != null) return "When would " + quote(day.nextHabit) + " fit comfortably into your day?";
            if (report.earlierTask != null) return "Would it help to choose a new time for " + quote(report.earlierTask) + "?";
            if (day.done() > 0) return "Take a moment to enjoy what you’ve finished before adding anything else.";
            if (monday) return "What’s one thing you’d be glad to have done by Friday?";
            return "If there’s something you want to remember, put it on your list now.";
        }
    }

    private static String quote(String name) {
        String single = name.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        if (single.codePointCount(0, single.length()) > 52) single = single.substring(0, single.offsetByCodePoints(0, 51)) + "…";
        return "“" + single + "”";
    }

    private static String count(long n, String unit) {
        return number(n) + " " + unit + (n == 1 ? "" : "s");
    }

    private static String number(long value) {
        return NumberFormat.getIntegerInstance().format(value);
    }

    private static String duration(long minutes) {
        return (minutes < 60 ? "" : minutes / 60 + "h")
                + (minutes % 60 == 0 ? "" : (minutes < 60 ? "" : " ") + minutes % 60 + "m");
    }
}
