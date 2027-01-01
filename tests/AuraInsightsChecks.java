package org.arete.discipline;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

import org.arete.discipline.AuraInsights.Brief;
import org.arete.discipline.AuraInsights.Day;
import org.arete.discipline.AuraInsights.Report;

/** Standalone host checks. Use compiled app classes and the Android platform jar as the classpath. */
public final class AuraInsightsChecks {
    private static final LocalDate MON = LocalDate.of(2027, 1, 4);

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        System.out.println("PASS " + label);
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.US);
        Report week = new Report(MON);
        Day monday = week.day(MON);
        Day sunday = week.day(MON.minusDays(1));
        Day previous = week.day(MON.minusDays(7));
        check(week.recent.size() == 7 && week.recent.get(6) == monday
                && week.recent.get(0).date.equals(MON.minusDays(6))
                && previous != null && week.day(MON.minusDays(13)) != null && week.day(MON.minusDays(14)) == null && week.day(MON.plusDays(1)) == null,
                "Chart and prior Monday boundaries across the year change");
        Brief empty = week.brief(MON);
        check(week.healthUnavailable && !week.healthFailed && empty.sleep.isEmpty()
                && empty.steps.isEmpty() && !empty.next.isEmpty(), "No permission or history stays useful");
        week.addTask("Undated completion", MON, true, null, false);
        week.addTask("Outside", MON, true, MON.minusDays(8), false);
        week.addTask("Old task", MON.minusDays(40), true, MON.minusDays(7), false);
        week.addTask("Later", MON.plusDays(1), false, null, false);
        week.addTask("Review budget", MON.minusDays(1), false, null, false);
        week.addTask("Today", MON.minusDays(2), true, MON, false);
        week.addTask("Sort photos", MON, false, null, false);
        week.addTask("Book train", MON, false, null, true);
        check(previous.tasksDone == 1 && sunday.tasksOpen == 1 && week.overdue == 1
                && monday.tasksDone == 1 && monday.tasksOpen == 2 && monday.planned() == 3,
                "Actual completion dates, legacy gaps and overdue work counted once");
        check(week.brief(MON).next.contains("Book train") && week.brief(sunday.date).next.contains("Review budget"),
                "Suggestions use the selected date and honor a marked priority");
        week.stepsConnected = true;
        week.sleepConnected = true;
        week.healthUnavailable = false;
        previous.steps = 0L;
        previous.sleepMinutes = 420L;
        sunday.steps = 6400L;
        sunday.sleepMinutes = 480L;
        monday.steps = 1800L;
        monday.sleepMinutes = 410L;
        week.yesterdaySteps = 1200L;
        previous.addHabit("a", "Walk", true);
        sunday.addHabit("a", "Walk", true);
        sunday.addHabit("b", "Stretch", false);
        monday.addHabit("a", "Walk", true);
        monday.addHabit("b", "Stretch", false);
        Brief latest = week.brief(MON);
        check(latest.message.split("\n\n").length == 2 && latest.message.contains("1,800 steps")
                && latest.message.contains("6h 50m") && latest.message.contains("3 tasks")
                && latest.message.contains("1 habit") && latest.message.contains("Walk"),
                "Two paragraphs place actual health, progress and remaining work before the data");
        check(latest.takeaway.contains("2 days in a row") && latest.takeaway.contains("Walk")
                && monday.done() == 2 && monday.planned() == 5,
                "Consecutive check-ins for the same habit stop at a gap");
        check(latest.week.contains("1 task") && latest.week.contains("2 habit check-ins")
                && latest.message.contains(latest.week) && latest.range.equals("28 Dec 2026 – 3 Jan 2027"),
                "Monday covers the prior Monday to Sunday and excludes today's work");
        check(latest.steps.equals("3,200 · 2 of 7 days") && latest.sleep.equals("7h 30m · 2 of 7 nights")
                && latest.habits.equals("2 of 3 checked off · 67%")
                && latest.tasks.equals("1 finished · 1 still open"),
                "Previous seven days only, measured zero kept, gaps never divide down averages");
        check(latest.message.contains("600 more") && !latest.message.contains("6,400")
                && !latest.message.contains("recent average"), "Same-time step comparison and limited sleep evidence");
        Brief past = week.brief(sunday.date);
        check(past.week.isEmpty() && past.message.contains("6,400") && !past.message.contains("1,800")
                && !past.message.contains("Book train") && !past.message.contains("time yesterday"),
                "Historical brief never uses a later day's values");
        check(new Report(MON.plusDays(1)).brief(MON.plusDays(1)).week.isEmpty(),
                "No Monday recap on Tuesday");
        Day gap = week.day(MON.minusDays(2));
        check(!week.brief(gap.date).message.contains("sleep") && !week.brief(gap.date).message.contains("steps"),
                "A missing day has no fabricated health observations");
        week.yesterdaySteps = null;
        check(!week.brief(MON).message.contains("3,200") && !week.brief(MON).message.contains("time yesterday"),
                "No negative comparison of a partial day to full days");
        gap.addHabit("a", "Walk", true);
        check(week.brief(MON).week.contains("Walk") && week.brief(MON).week.contains("3 days"),
                "Monday can highlight a real habit repeated on non-consecutive days");
        check(week.brief(MON).message.contains("3 tasks") && week.brief(MON).message.contains("1 task from earlier"),
                "Today's task total includes overdue work without double-counting past dates");
        week.healthFailed = true;
        check(week.brief(MON).message.contains("1,800") && week.brief(MON).steps.contains("3,200"),
                "A failed metric leaves successful totals intact");

        Report samples = new Report(MON.plusDays(6));
        samples.stepsConnected = samples.sleepConnected = true;
        for (int i = 0; i < 14; i++) {
            LocalDate date = samples.today.minusDays(i);
            Day sample = samples.day(date);
            sample.steps = 1000L * i;
            sample.sleepMinutes = 300L + i * 10;
            sample.addHabit("a", "Tea", i % 2 == 0);
            samples.addTask("Item " + i, date, true, date, false);
        }
        for (int i = 0; i < 7; i++) {
            LocalDate date = samples.today.minusDays(i);
            Brief b = samples.brief(date);
            check(b.steps.equals((i + 4) + ",000 · 7 of 7 days")
                    && b.tasks.equals("7 finished · 0 still open")
                    && b.habits.startsWith((i % 2 == 0 ? "3" : "4") + " of 7")
                    && b.sleep.contains("7 of 7 nights")
                    && b.week.isEmpty() == (i != 6), "Seven complete prior dates for " + date);
        }
        check(samples.brief(MON).sleep.equals("6h 40m · 7 of 7 nights")
                && samples.brief(MON).range.equals("28 Dec 2026 – 3 Jan 2027"),
                "Earliest selectable day still includes all seven prior nights across the year");
        Report none = new Report(MON.plusDays(3));
        none.stepsConnected = true;
        none.sleepConnected = true;
        check(none.brief(none.today).steps.equals("No readings · 0 of 7 days")
                && none.brief(none.today).sleep.equals("No readings · 0 of 7 nights")
                && none.brief(none.today).habits.equals("None scheduled")
                && !none.brief(none.today).message.contains("0 steps"), "Empty history does not imply zero health activity");
        none.sleepConnected = false;
        none.day(none.today.minusDays(4)).steps = 6721L;
        check(none.brief(none.today).steps.equals("6,721 · 1 of 7 days") && none.brief(none.today).sleep.isEmpty(),
                "One available reading and partial health consent");

        Report personal = new Report(MON.plusDays(1));
        Day now = personal.day(personal.today);
        personal.addTask("Draft notes", personal.today, false, null, false);
        for (int i=1; i<=4; i++) {
            personal.day(personal.today.minusDays(i)).sleepMinutes = 470L;
            personal.day(personal.today.minusDays(i)).steps = 5000L;
        }
        personal.sleepConnected = personal.stepsConnected = true;
        now.sleepMinutes = 380L;
        now.steps = 6000L;
        now.addHabit("water","Drink water",true);
        Brief shortSleep = personal.brief(personal.today);
        check(shortSleep.coaching(personal,personal.today,"C",3,false).contains("Draft notes")
                && shortSleep.message.contains("1h 30m less") && shortSleep.takeaway.contains("shorter night"),
                "A shorter night and a real open task inform the recommendation");
        personal.nightInProgress = true;
        check(!personal.brief(personal.today).message.contains("1h 30m less")
                && !personal.brief(personal.today).takeaway.contains("shorter night"),
                "An unfinished night is not judged against completed nights");
        personal.nightInProgress = false;
        now.sleepMinutes = null;
        check(personal.brief(personal.today).coaching(personal,personal.today,"C",3,false)
                .contains("3 events"), "No sleep conclusion for a missing night");
        check(personal.brief(personal.today).coaching(personal,personal.today,"",0,true).contains("tomorrow")
                && personal.brief(personal.today).takeaway.contains("step average"),
                "Evening recognizes actual progress and suggests a choice for unfinished work");
        check(personal.brief(personal.today.minusDays(1)).coaching(personal,personal.today.minusDays(1),"C",3,true)
                .equals(personal.brief(personal.today.minusDays(1)).next), "Historic brief ignores today's plan");

        if (args.length > 0 && "--examples".equals(args[0])) {
            for (Brief brief : new Brief[]{latest, past, shortSleep, samples.brief(MON), empty}) {
                System.out.println("\n" + brief.message + "\n" + brief.takeaway + "\n" + brief.next);
                System.out.println(brief.range + "    " + brief.sleep + "    " + brief.steps + "    "
                        + brief.habits + "    " + brief.tasks);
            }
        }

        ZonedDateTime morning = ZonedDateTime.of(2026, 3, 9, 7, 30, 0, 0, ZoneId.of("America/New_York"));
        LocalDate today = morning.toLocalDate();
        LocalDate change = today.minusDays(1);
        check(!AuraInsights.regularDays(today, morning.getZone())
                && !AuraInsights.regularDays(LocalDate.of(2026, 11, 2), morning.getZone())
                && AuraInsights.regularDays(today.plusWeeks(1), morning.getZone()),
                "Day grouping avoids both clock-change directions");
        check(AuraInsights.end(today, morning, false).equals(morning.toInstant())
                && AuraInsights.end(today, morning, true).equals(morning.toInstant()),
                "No current-day bucket reaches into the future");
        check(Duration.between(AuraInsights.start(change, morning, false),
                AuraInsights.end(change, morning, false)).toHours() == 23, "Short daylight-saving day");
        check(Duration.between(AuraInsights.start(change, morning, true),
                AuraInsights.end(change, morning, true)).toHours() == 17
                && AuraInsights.start(change, morning, true).atZone(morning.getZone()).getHour() == 18
                && AuraInsights.end(change, morning, true).atZone(morning.getZone()).getHour() == 12,
                "Overnight window follows the local clock and excludes afternoon naps");
    }
}
