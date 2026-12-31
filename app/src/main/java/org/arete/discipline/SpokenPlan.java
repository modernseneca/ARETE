package org.arete.discipline;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The immediate, offline draft and any explicit schedule details from dictation. */
final class SpokenPlan {
    private static final Pattern REMIND = Pattern.compile(
        "(?i)^(?:(?:can|could|would) you\\s+)?(?:please\\s+)?(?:remind me|set (?:a )?reminder)\\b"
    );
    private static final Pattern CREATE = Pattern.compile(
        "(?i)^(?:please\\s+)?(?:add|create|schedule)\\s+(?:an?\\s+)?(?:(task|event|appointment|meeting)\\b)?"
    );
    private static final Pattern INTERVAL = Pattern.compile(
        "(?i)\\b(?:once\\s+)?every\\s+(?:(\\d+|[a-z]+(?:[ -][a-z]+){0,2})\\s+)?(minutes?|mins?|hours?|hrs?)\\b"
    );
    private static final Pattern REPEAT_INTENT = Pattern.compile(
        "(?i)\\bevery\\s+(?:\\S+\\s+){0,3}(?:minutes?|mins?|hours?|hrs?|seconds?|days?)\\b"
    );
    private static final Pattern DELAY = Pattern.compile(
        "(?i)\\bin\\s+(\\d+|[a-z]+(?:[ -][a-z]+){0,2})\\s+(minutes?|mins?|hours?|hrs?)\\b"
    );
    private static final Pattern DAY = Pattern.compile("(?i)\\b(today|tomorrow|\\d{4}-\\d{2}-\\d{2})\\b(?!['’]s)");
    private static final Pattern TIME = Pattern.compile(
        "(?i)\\bat\\s+(?:(\\d{1,2}):([0-5]\\d)\\s*([ap]\\.?m\\.?)?|(\\d{1,2})\\s*([ap]\\.?m\\.?))(?![a-z0-9])"
    );
    private static final Pattern EVENT_NAME = Pattern.compile("(?i)^(?:an?\\s+)?(?:event|appointment|meeting)\\b");
    private static final String[] SMALL = {"zero","one","two","three","four","five","six","seven","eight","nine",
        "ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen"};
    private static final String[] TENS = {"twenty","thirty","forty","fifty","sixty","seventy","eighty","ninety"};

    final String title;
    final LocalDate date;
    final LocalTime start;
    private final LocalDateTime delayedReminder;
    final boolean event, explicitDate, explicitStart, explicitKind, reminder;
    /** 0 means none. -1 means the user requested a repeat but should pick a supported interval. */
    final int repeat;

    private SpokenPlan(String title, LocalDate date, LocalTime start, boolean event,
                       boolean explicitDate, boolean explicitStart, boolean explicitKind, boolean reminder, int repeat,
                       LocalDateTime delayedReminder) {
        this.title = title;
        this.date = date;
        this.start = start;
        this.event = event;
        this.explicitDate = explicitDate;
        this.explicitStart = explicitStart;
        this.explicitKind = explicitKind;
        this.reminder = reminder;
        this.repeat = repeat;
        this.delayedReminder = delayedReminder;
    }

    // The editor displays minutes. Preserve the precise relative interval unless
    // the user replaces the suggested date or time.
    LocalDateTime reminderAt(LocalDate selectedDate, LocalTime selectedTime) {
        if (selectedTime == null) return null;
        if (delayedReminder != null && date.equals(selectedDate) && start.equals(selectedTime)) {
            return delayedReminder;
        }
        return selectedDate.atTime(selectedTime);
    }

    static SpokenPlan parse(String transcript, LocalDate selected, LocalDateTime now, int maximum) {
        LocalDate today = now.toLocalDate();
        String words = transcript.trim().replaceAll("\\s+", " ");
        Matcher reminder = REMIND.matcher(words);
        boolean askedReminder = reminder.find();
        if (askedReminder) words = words.substring(reminder.end()).trim();
        Matcher interval = INTERVAL.matcher(words), unsupported = REPEAT_INTENT.matcher(words);
        int repeat = 0;
        if (interval.find()) {
            long minutes = minutes(interval, 1);
            repeat = minutes >= 1 && minutes <= maximum ? (int) minutes : -1;
            words = remove(words, interval);
        } else if (askedReminder && unsupported.find()) {
            words = remove(words, unsupported);
            repeat = -1;
        }
        Matcher create = CREATE.matcher(words);
        boolean creation = create.find();
        String kind = creation ? create.group(1) : null;
        boolean namedEvent = kind != null && !kind.equalsIgnoreCase("task");
        boolean event = repeat == 0 && !askedReminder && (kind == null ? EVENT_NAME.matcher(words).find() : namedEvent);
        if (creation) {
            words = words.substring(create.end()).trim();
            if (kind != null && (kind.equalsIgnoreCase("meeting") || kind.equalsIgnoreCase("appointment"))
                && (words.isEmpty() || words.matches("(?i)^(?:with|at|for|today|tomorrow)\\b.*"))) {
                words = (kind + " " + words).trim();
            }
        }
        words = words.replaceFirst("(?i)^(?:called|named|titled|to|for|about)\\s+", "");
        LocalDate day = repeat == 0 && !askedReminder ? selected : today;
        boolean explicitDate = false;
        Matcher date = DAY.matcher(words);
        if (date.find()) {
            try {
                String token = date.group().toLowerCase(Locale.ROOT);
                day = switch (token) {
                    case "today" -> today;
                    case "tomorrow" -> today.plusDays(1);
                    default -> LocalDate.parse(token);
                };
                explicitDate = true;
                words = remove(words, date);
            } catch (DateTimeParseException ignored) {
                // Leave unrecognised wording available in the editable title.
            }
        }
        LocalTime start = null;
        LocalDateTime delayedReminder = null;
        Matcher delay = DELAY.matcher(words);
        if (askedReminder && repeat == 0 && delay.find()) {
            long minutes = minutes(delay, -1);
            if (minutes >= 1 && minutes <= maximum) {
                delayedReminder = now.plusMinutes(minutes).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
                day = delayedReminder.toLocalDate();
                start = delayedReminder.toLocalTime().withSecond(0).withNano(0);
                explicitDate = true;
                words = remove(words, delay);
            }
        }
        Matcher time = TIME.matcher(words);
        if (start == null && time.find()) {
            int hour = Integer.parseInt(time.group(1) == null ? time.group(4) : time.group(1));
            int minute = time.group(2) == null ? 0 : Integer.parseInt(time.group(2));
            String meridiem = time.group(3) == null ? time.group(5) : time.group(3);
            if (meridiem == null && hour < 24 || meridiem != null && hour >= 1 && hour <= 12) {
                if (meridiem != null) hour = (hour % 12) + (Character.toLowerCase(meridiem.charAt(0)) == 'p' ? 12 : 0);
                start = LocalTime.of(hour, minute);
                words = remove(words, time);
            }
        }
        String title = words.replaceFirst("^[,;:\\s]+","")
            .replaceFirst("(?i)^(?:to|for)\\s+", "").replaceFirst("[.!?,;:\\s]+$","").trim();
        if (!title.isEmpty()) {
            int first = title.codePointAt(0);
            title = new String(Character.toChars(Character.toUpperCase(first))) + title.substring(Character.charCount(first));
        }
        return new SpokenPlan(title, day, start, event, explicitDate, start != null, kind != null || event || askedReminder || repeat != 0,
            askedReminder, repeat, delayedReminder);
    }

    private static String remove(String value, Matcher segment) {
        return (value.substring(0, segment.start()) + " " + value.substring(segment.end()))
            .replaceAll("\\s{2,}", " ").trim();
    }

    private static long minutes(Matcher interval, int defaultValue) {
        int span = interval.group(1) == null ? defaultValue : number(interval.group(1));
        return interval.group(2).toLowerCase(Locale.ROOT).startsWith("h") ? span * 60L : span;
    }

    private static int number(String words) {
        try { return Integer.parseInt(words); }
        catch (NumberFormatException ignored) {
            String compact = words.toLowerCase(Locale.ROOT).replace('-', ' ');
            if (compact.equals("a") || compact.equals("an")) return 1;
            for (int i = 0; i < SMALL.length; i++) {
                if (compact.equals(SMALL[i])) return i;
            }
            for (int i = 0; i < TENS.length; i++) {
                int base = (i + 2) * 10;
                if (compact.equals(TENS[i])) return base;
                for (int unit = 1; unit < 10; unit++) {
                    if (compact.equals(TENS[i] + " " + SMALL[unit])) return base + unit;
                }
            }
            return -1;
        }
    }
}
