package org.arete.discipline;

import android.content.Context;
import android.text.format.DateFormat;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** A local snapshot of today's plan and progress for a spoken briefing. */
final class DailyReviewData {
    enum Period {
        MORNING("Morning review", "Good morning"),
        AFTERNOON("Afternoon review", "Good afternoon"),
        EVENING("Evening review", "Good evening");

        final String title;
        final String greeting;

        Period(String title, String greeting) {
            this.title = title;
            this.greeting = greeting;
        }

        static Period at(ZonedDateTime time) {
            return switch (DayTheme.at(time)) {
                case MORNING -> MORNING;
                case DAY -> AFTERNOON;
                default -> EVENING;
            };
        }
    }

    final LocalDate date;
    final Period period;
    final List<CalendarStore.Entry> unfinished = new ArrayList<>();
    private final HealthTilesData.Snapshot health;
    private final int completed, checkedIn, habitsOpen, meetings, remainingMeetings;
    private final LocalTime next;
    private final String nextName, timePattern;

    DailyReviewData(Context context, CalendarStore store, ZonedDateTime now,
                    List<DeviceCalendar.Occurrence> linked, HealthTilesData.Snapshot health) {
        date = now.toLocalDate();
        period = Period.at(now);
        this.health = health;
        timePattern = DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a";
        int done = 0;
        int scheduled = linked.size();
        int remaining = 0;
        LocalTime nextTime = null;
        String nextTitle = "";
        LocalTime localNow = now.toLocalTime();
        long millis = now.toInstant().toEpochMilli();
        for (DeviceCalendar.Occurrence occurrence : linked) {
            if (occurrence.allDay || occurrence.endMillis > millis || occurrence.beginMillis >= millis) remaining++;
            if (!occurrence.allDay && occurrence.beginMillis >= millis && occurrence.startDate.equals(date)
                    && (nextTime == null || occurrence.start.isBefore(nextTime))) {
                nextTime = occurrence.start;
                nextTitle = occurrence.title;
            }
        }
        for (CalendarStore.Entry item : store.all()) {
            if (item.event) {
                if (!item.date.equals(date)) continue;
                scheduled++;
                if (item.start == null || !item.start.isBefore(localNow)
                        || item.end != null && item.end.isAfter(localNow)) remaining++;
                if (item.start != null && !item.start.isBefore(localNow)
                        && (nextTime == null || item.start.isBefore(nextTime))) {
                    nextTime = item.start;
                    nextTitle = item.title;
                }
            } else if (item.done && date.equals(item.completedOn == null ? item.date : item.completedOn)) {
                done++;
            } else if (!item.done && date.equals(item.date)) {
                unfinished.add(item);
            }
        }
        unfinished.sort(Comparator.comparing((CalendarStore.Entry entry) -> !entry.important));
        Store tracking = new Store(context);
        List<JSONObject> habits = tracking.active(date);
        int checked = 0;
        for (JSONObject habit : habits) {
            if (tracking.done(habit.optString("id"), date.toString())) checked++;
        }
        completed = done;
        checkedIn = checked;
        habitsOpen = habits.size() - checked;
        meetings = scheduled;
        remainingMeetings = remaining;
        next = nextTime;
        nextName = nextTitle;
    }

    JSONObject voicePayload() {
        JSONObject values = new JSONObject();
        Store.put(values, "phase", period.name().toLowerCase(Locale.ROOT));
        Store.put(values, "variation", variation());
        Store.put(values, "meetings", meetings);
        Store.put(values, "remainingMeetings", remainingMeetings);
        Store.put(values, "tasksDone", completed);
        Store.put(values, "tasksOpen", unfinished.size());
        Store.put(values, "habitsDone", checkedIn);
        Store.put(values, "habitsOpen", habitsOpen);
        if (health.steps != null) Store.put(values, "steps", health.steps);
        if (health.sleepMinutes != null) Store.put(values, "sleepMinutes", health.sleepMinutes);
        if (health.exerciseMinutes != null) Store.put(values, "workoutMinutes", health.exerciseMinutes);
        if (next != null) Store.put(values, "nextMeetingMinutes", next.getHour() * 60 + next.getMinute());
        return values;
    }

    String summary() {
        StringBuilder words = new StringBuilder(period.greeting).append("! ");
        String[] openings = switch (period) {
            case MORNING -> new String[]{"Ready for the day? Let's see what you've got. ", "Let's get your day started. ",
                "Glad you're here. Here's what's ahead today. ", "Let's get you set for the day. "};
            case AFTERNOON -> new String[]{"Hey, let's see how your day is going. ", "Let's take a quick look at your progress. ",
                "Here's where things stand for the rest of your day. ", "Good to check in. Here's your afternoon update. "};
            case EVENING -> new String[]{"You've reached the end of the day. Let's take a look back. ", "Time for a quick wrap-up. ",
                "Let's see what you got done today. ", "Let's close out the day together. "};
        };
        words.append(openings[variation()]);
        if (period == Period.MORNING) {
            if (health.sleepMinutes != null && health.sleepMinutes > 0) {
                words.append("You logged ").append(duration(health.sleepMinutes)).append(" of sleep last night. ");
            } else words.append("There's no sleep total available for last night. ");
            words.append("Today's calendar shows ").append(EveningReview.quantity(meetings, "event")).append(". ");
        } else {
            if (completed > 0 || checkedIn > 0) {
                words.append("You finished ").append(EveningReview.quantity(completed, "task"))
                    .append(" and checked in on ").append(EveningReview.quantity(checkedIn, "habit")).append(". Nice work! ");
            } else words.append("There aren't any task completions or habit check-ins recorded today. ");
            if (period == Period.AFTERNOON) words.append("On the calendar, ")
                .append(EveningReview.quantity(remainingMeetings, "event")).append(remainingMeetings == 1 ? " remains. " : " remain. ");
            if (health.steps != null) words.append("You've recorded ").append(health.steps).append(" steps today. ");
            if (health.exerciseMinutes != null && health.exerciseMinutes > 0) words.append("Workout time is ")
                .append(duration(health.exerciseMinutes)).append(". ");
        }
        if (next != null) words.append("Your next timed event is ").append(spokenTitle(nextName)).append(" at ")
            .append(next.format(DateTimeFormatter.ofPattern(timePattern))).append(". ");
        if (unfinished.isEmpty() && habitsOpen == 0) words.append("There are no open tasks or habits on today's plan. ");
        else words.append("There ").append(unfinished.size() == 1 ? "is " : "are ")
            .append(EveningReview.quantity(unfinished.size(), "open task")).append(" and ")
            .append(EveningReview.quantity(habitsOpen, "habit")).append(" left. ");
        if (period == Period.EVENING && !unfinished.isEmpty()) {
            words.append("You can carry forward any unfinished tasks you want to tackle tomorrow. ");
        }
        return words.append(period == Period.EVENING ? "That's it for today. Enjoy your evening!"
            : "You're all caught up with the review. Have a good day!").toString();
    }

    private int variation() { return Math.floorMod(date.getDayOfYear() + completed + checkedIn, 4); }

    private static String duration(long minutes) {
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours == 0) return EveningReview.quantity(rest, "minute");
        return EveningReview.quantity(hours, "hour") + (rest == 0 ? "" : " and " + EveningReview.quantity(rest, "minute"));
    }

    private static String spokenTitle(String name) {
        if (name == null) return "an untitled event";
        String words = name.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        if (words.isEmpty()) return "an untitled event";
        return Store.clip(words, 68);
    }
}
