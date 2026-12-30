package org.arete.discipline;

import java.time.LocalTime;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Interpret short control and rescheduling turns on the device. No calendar data leaves the app. */
record AuraCommand(Action action, String words, String target, int days, LocalTime time) {
    enum Action { WAIT, CANCEL, RESUME, REVIEW, NEXT, MOVE, CLARIFY_TIME, CONFIRM, CHECK, DRAFT, HELP }

    private static final Pattern BREAK = Pattern.compile(
        "\\b(?:aura|wait|hold on|hang on|stop|pause|cancel|reschedule|move|no wait|never mind|don'?t|do not)\\b");
    private static final Pattern START_MOVE = Pattern.compile(
        "^(?:move|reschedule|re-schedule|push back|postpone|shift|change|make it)(?:\\s+|$)");
    private static final Pattern WHEN = Pattern.compile(
        "(?:^|\\s+)(?:(?:to|for|at)\\s+)?(?:(today|tomorrow)(?:\\s+at)?\\s+)?"
        + "(?:(\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)"
        + "(?::([0-5]\\d))?\\s*([ap]m)?|(noon|midday|midnight|(?:the )?next free (?:slot|time)))"
        + "(?:\\s+(today|tomorrow))?$");

    private static String clean(String input) {
        return input.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[.!?,]", " ")
            .replaceAll("\\s+", " ").replaceAll("\\b([ap]) m\\b", "$1m").trim();
    }

    /** Ignore ordinary echoes from the speaker and wait for an explicit interruption. */
    static String interruption(String transcript, String speaking) {
        String normalized = clean(transcript);
        String emitted = " " + clean(speaking) + " ";
        Matcher cue = BREAK.matcher(normalized);
        while (cue.find()) {
            String command = normalized.substring(cue.start());
            if (emitted.contains(" " + command + " ")) continue;
            // The recognizer may transcribe the time in our own proposal differently.
            if (command.startsWith("move ") && emitted.startsWith(" move ")) {
                int end = command.indexOf(' ', 5);
                if (end > 0 && emitted.startsWith(" " + command.substring(0, end) + " ")) continue;
            }
            return command;
        }
        return "";
    }

    static AuraCommand parse(String input, boolean awaitingTime) {
        String words = clean(input).replaceFirst("(?: instead| please| thank you)$", "").replaceFirst(
            "^(?:(?:hey aura|aura|no|wait|hang on|hold on|actually|instead|please|don'?t do that|can you|could you)\\s+)+", "");
        if (words.matches("cancel(?: (?:that|it|the move))?|(?:don'?t|do not)(?: do that| (?:move|reschedule).*?)?|never ?mind|no(?: thanks)?"))
            return simple(Action.CANCEL, words);
        if (words.matches("stop|pause|hold on|wait|hang on|aura|stop talking|quiet|one moment"))
            return simple(Action.WAIT, words);
        if (words.matches("(?:resume|go on|continue)(?: (?:the |my )?(?:briefing|review))?"))
            return simple(Action.RESUME, words);
        if (words.matches("repeat|replay|play|start over|(?:re)?play (?:the |my )?(?:briefing|review)|"
                + "(?:read|tell me|give me) (?:my |the )?(?:morning |afternoon |evening |daily )?(?:brief|briefing|review|agenda)"))
            return simple(Action.REVIEW, words);
        if (words.matches("what(?:'s| is) (?:my )?(?:next|coming up|up next|due next).*|what do i have next.*|"
                + "what should i do.*|next(?: task| event| meeting)?"))
            return simple(Action.NEXT, words);
        // A short unrelated "yes" must never commit a previously proposed change.
        if (clean(input).matches("(?:(?:hey )?aura )?(?:please )?confirm (?:the )?move(?: please)?"))
            return simple(Action.CONFIRM, words);
        if (awaitingTime && words.matches("yes|ok|okay|confirm|do it|go ahead"))
            return simple(Action.CHECK, words);
        if (words.matches("(?:remind me|add|schedule|create|set a reminder|delete|remove|archive|start a habit)\\b.*"))
            return simple(Action.DRAFT, input.trim().replaceFirst("(?i)^(?:hey )?aura\\b[,!. ]*", ""));
        Matcher verb = START_MOVE.matcher(words);
        boolean moving = verb.find();
        if (moving || awaitingTime) {
            String body = moving ? words.substring(verb.end()) : words.replaceFirst("^(?:what|how) about ", "");
            Matcher when = WHEN.matcher(body);
            if (when.find()) {
                String target = target(body.substring(0, when.start()));
                int days = "tomorrow".equals(when.group(1)) || "tomorrow".equals(when.group(6)) ? 1
                    : when.group(1) == null && when.group(6) == null ? -1 : 0;
                if (when.group(5) != null) {
                    LocalTime at = when.group(5).contains("free") ? null :
                        when.group(5).equals("midnight") ? LocalTime.MIDNIGHT : LocalTime.NOON;
                    return new AuraCommand(Action.MOVE, words, target, days, at);
                }
                String rawHour = when.group(2);
                int hour = rawHour.matches("\\d+") ? Integer.parseInt(rawHour)
                    : java.util.Arrays.asList("zero","one","two","three","four","five","six","seven",
                        "eight","nine","ten","eleven","twelve").indexOf(rawHour);
                String period = when.group(4);
                String minute = when.group(3);
                if (hour >= 24 || period != null && (hour < 1 || hour > 12)
                        || period == null && minute == null && hour <= 12) {
                    return new AuraCommand(Action.CLARIFY_TIME, words, target, days, null);
                }
                if (period != null) hour = hour % 12 + (period.equals("pm") ? 12 : 0);
                return new AuraCommand(Action.MOVE, words, target, days,
                    LocalTime.of(hour, minute == null ? 0 : Integer.parseInt(minute)));
            }
            Matcher day = Pattern.compile("(?:^|\\s+)(?:(?:to|for) )?(tomorrow|today)$").matcher(body);
            if (day.find()) return new AuraCommand(Action.MOVE, words, target(body.substring(0,day.start())),
                day.group(1).equals("tomorrow") ? 1 : 0, null);
            if (moving) return new AuraCommand(Action.CLARIFY_TIME, words, target(body), -1, null);
        }
        return simple(Action.HELP, input.trim());
    }

    private static String target(String text) {
        String item = text.trim().replaceFirst("^(?:my |the )", "");
        return item.matches("(?:it|that|this)(?: one| task| event| meeting| call)?") ? "" : item;
    }

    private static AuraCommand simple(Action action, String words) {
        return new AuraCommand(action, words, "", -1, null);
    }
}
