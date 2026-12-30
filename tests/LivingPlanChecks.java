package org.arete.discipline;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.arete.discipline.CalendarStore.Entry;
import org.arete.discipline.DeviceCalendar.Occurrence;

/** Pure snapshot checks. Run with the Android platform jar and compiled app classes on the classpath. */
public final class LivingPlanChecks {
    private static final ZoneId ZONE = ZoneId.of("Africa/Dar_es_Salaam");
    private static final LocalDate DAY = LocalDate.of(2027, 1, 1);
    private static final ZonedDateTime NOW = DAY.atTime(9, 5).atZone(ZONE);

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
        System.out.println("PASS " + description);
    }

    private static LivingPlan plan(List<Entry> entries, List<Occurrence> events, String first) {
        return new LivingPlan(entries, events, NOW, first, DateTimeFormatter.ofPattern("HH:mm"));
    }

    public static void main(String[] args) {
        Entry untimed = new Entry("a", "Call Leo", DAY, null, null, "", false, false);
        Entry finished = new Entry("b", "Sent", DAY, null, null, "", false, true);
        Entry late = new Entry("c", "Late", DAY, LocalTime.of(8, 0), null, "", false, false);
        Entry soon = new Entry("s", "Soon", DAY, LocalTime.of(9, 25), null, "", false, false);
        Entry distant = new Entry("g", "Walk outside", DAY, LocalTime.of(16, 35), null, "", false, false);
        check(plan(List.of(distant, untimed), List.of(), "").focus == untimed, "actionable now before later work");
        check(plan(List.of(soon, untimed), List.of(), "").focus == soon, "imminent task stays visible");
        check(plan(List.of(distant, untimed), List.of(), DAY + "/g").focus == distant, "user choice overrides time");
        Entry later = new Entry("d", "Lunch", DAY, LocalTime.NOON, null, "", true, false);
        Entry older = new Entry("e", "Earlier", DAY.minusDays(1), null, null, "", false, false);
        Entry next = new Entry("f", "First", DAY.plusDays(1), LocalTime.of(9, 0), null, "", false, false);
        long start = NOW.plusMinutes(25).toInstant().toEpochMilli();
        Occurrence team = new Occurrence(1, 1, "Team meeting", "", false, start, start + 1_800_000, ZONE);
        LivingPlan empty = plan(List.of(finished, next), List.of(), "");
        check(empty.focus == null && empty.open.isEmpty() && empty.upcoming.isEmpty(), "fresh or finished day");
        LivingPlan mixed = plan(List.of(later, older, finished, untimed, next), List.of(team), "");
        check(mixed.focus == untimed && mixed.open.size() == 2, "today precedes older, finished and future tasks");
        check(mixed.upcoming.size() == 2 && mixed.upcoming.get(0).linked == team
            && mixed.upcoming.get(1).local == later, "local and linked events in chronological order");
        check(mixed.contextLine.contains("25 minutes"), "time to next event in the phone zone");
        LivingPlan catchUp = plan(List.of(older), List.of(), "");
        check(catchUp.missed && catchUp.contextLine.contains("yesterday"), "recover after missing an evening");
        LivingPlan change = plan(List.of(untimed, late), List.of(), "");
        check(change.focus == late && change.missed, "past time is offered for replanning");
        LivingPlan priority = plan(List.of(untimed, late), List.of(), DAY + "/a");
        check(priority.chosen && priority.focus == untimed, "explicit choice comes first");
        LivingPlan tomorrow = plan(List.of(next), List.of(), DAY.plusDays(1) + "/f");
        check(tomorrow.tomorrowFirst == next && tomorrow.focus == null, "evening selection stays on its own day");
        check(!plan(List.of(late, untimed), List.of(), DAY.minusDays(1) + "/a").chosen, "expired choice ignored");
        check(plan(List.of(untimed, later), null, "").contextLine.equals("Lunch at 12:00."),
            "incomplete linked calendar never claims availability");

        WeeklyReview.Summary week = new WeeklyReview.Summary(DAY);
        week.addTask(null);
        week.addTask(DAY.plusDays(1));
        week.addTask(DAY.minusDays(14));
        check(week.activeDays() == 0 && week.previousTasks == 0 && week.highPoint().isEmpty(),
            "empty week and unknown dates");
        week.addTask(DAY.minusDays(7));
        week.addTask(DAY.minusDays(6));
        week.addTask(DAY);
        week.addHabit(6, "h1", "Read", true);
        week.addHabit(6, "h2", "Walk", false);
        check(week.activeDays() == 2 && week.peak() == 6 && week.previousTasks == 1,
            "seven-day boundary, prior period and year rollover");
        check(week.possible == 2 && week.highPoint().contains("1 task and 1 habit check-in"),
            "habit denominator and completion breakdown");
        check(week.habitHighlight().isEmpty(), "one check-in is not called a pattern");
        week.addHabit(0, "h1", "Read", true);
        check(week.highPoint().contains("2 days"), "equal peaks do not falsely single out a day");
        check(week.habitHighlight().contains("Read") && week.habitHighlight().contains("2 days"),
            "personal habit insight reflects actual recorded days");
    }
}
