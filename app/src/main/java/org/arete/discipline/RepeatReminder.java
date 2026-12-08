package org.arete.discipline;

/** Calculates a minute-based schedule from a durable, absolute first occurrence. */
final class RepeatReminder {
    static final String MINUTES = "repeatMinutes", ANCHOR = "repeatAnchor";
    static final int MAX_MINUTES = 7 * 24 * 60;
    private static final long LAST_SUPPORTED_MILLIS = 253_402_300_799_999L;

    private RepeatReminder() {}

    static boolean valid(long anchor, int minutes) {
        return anchor > 0 && anchor <= LAST_SUPPORTED_MILLIS && minutes > 0 && minutes <= MAX_MINUTES;
    }

    static long next(long anchor, int minutes, long after) {
        if (!valid(anchor, minutes)) return 0;
        if (anchor > after) return anchor;
        long interval = minutes * 60_000L;
        long elapsed = after - anchor;
        long remaining = interval - elapsed % interval;
        return after <= LAST_SUPPORTED_MILLIS - remaining ? after + remaining : 0;
    }
}
