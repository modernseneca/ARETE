package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.arete.discipline.CalendarStore.Entry;

/** Proposals are revocable. Recheck the item and both calendars immediately before saving. */
final class AuraReschedule {
    interface Listener {
        void suggest(String message);
        void reply(String message);
    }

    private record Proposal(Entry original, TimePlanning.Slot slot, ZoneId zone, LocalTime reminder,
                            LocalDateTime movedReminder) {}

    private final CalendarStore store;
    private final LifeConnections connections;
    private final Listener listener;
    private final SharedPreferences hours;
    private final DateTimeFormatter clock;
    private int revision;
    private Proposal pending;
    private String focus;
    private boolean linkedFocus;
    private LocalDate selectedDay;

    AuraReschedule(Context context, CalendarStore store, LifeConnections connections, Listener listener) {
        this.store = store;
        this.connections = connections;
        this.listener = listener;
        hours = context.getSharedPreferences("arete_planning", Context.MODE_PRIVATE);
        clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a", Locale.getDefault());
    }

    void focus(Entry entry, boolean linked) {
        discard();
        focus = entry == null ? null : entry.id;
        linkedFocus = linked;
    }

    void interrupt() { ++revision; }

    void discard() {
        interrupt();
        pending = null;
        selectedDay = null;
    }

    boolean proposed() { return pending != null; }
    boolean awaitingTime() { return selectedDay != null; }

    private LocalTime hour(String key, int fallback) {
        try { return LocalTime.parse(hours.getString(key, "")); }
        catch (DateTimeParseException ignored) { return LocalTime.of(fallback, 0); }
    }

    private String format(TimePlanning.Slot slot) {
        LocalDate today = LocalDate.now();
        String day = slot.day.equals(today) ? "today" : slot.day.equals(today.plusDays(1))
            ? "tomorrow" : slot.day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()));
        return day + " at " + clock.format(slot.start);
    }

    private Entry select(String title) {
        if (title.isEmpty()) {
            Entry entry = store.find(focus);
            if (entry != null && !entry.done) return entry;
            listener.reply(linkedFocus ? "That event belongs to a linked calendar. Edit it in its calendar app."
                : "Which item? Try saying “Move Call Leo to 3 PM”.");
            return null;
        }
        String name = title.replaceFirst("^(?:task|event) ", "");
        Entry selected = null;
        for (Entry entry : store.all()) {
            if (entry.done || !(entry.title.equalsIgnoreCase(title) || entry.title.equalsIgnoreCase(name))) continue;
            if (selected != null) {
                listener.reply("There’s more than one match. Choose the one you want in Plan.");
                return null;
            }
            selected = entry;
        }
        if (selected == null) listener.reply("I couldn’t find that item in Aretē. Try its full title.");
        return selected;
    }

    void propose(AuraCommand request) {
        int attempt = ++revision;
        pending = null;
        if (!request.target().isEmpty()) {
            focus = null;
            linkedFocus = false;
            selectedDay = null;
        }
        Entry entry = select(request.target());
        if (entry == null) return;
        focus = entry.id;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        if (request.days() >= 0) selectedDay = today.plusDays(request.days());
        else if (selectedDay == null) selectedDay = entry.date.isBefore(today) ? today : entry.date;
        if (request.action() == AuraCommand.Action.CLARIFY_TIME) {
            listener.reply("What time for " + entry.title + "? Try “3 PM” or “tomorrow at noon”.");
            return;
        }
        if (store.repeatReminder(entry.id) != 0) {
            discard();
            listener.reply("This task repeats. Open it in Plan to adjust the repeat reminder.");
            return;
        }
        LocalDate day = selectedDay;
        LocalTime requested = request.time();
        int duration = entry.event && entry.end == null ? 30 : CalendarActivity.taskMinutes(entry);
        connections.planningEvents(day, day, zone, linked -> {
            if (attempt != revision) return;
            if (linked == null || !zone.equals(ZoneId.systemDefault())) {
                listener.reply("I couldn’t check your calendar. Please try again.");
                return;
            }
            Instant now = Instant.now();
            List<TimePlanning.Block> busy = busy(day, linked, entry.id, zone);
            // "Move it to tomorrow" should keep the existing hour when it still fits.
            boolean keepHour = requested == null && entry.start != null && !day.equals(entry.date)
                && !request.words().contains("next free");
            LocalTime preferred = keepHour ? entry.start : requested;
            TimePlanning.Slot slot = preferred == null ? null : TimePlanning.at(day, preferred, duration, zone, now, busy);
            if (slot == null && requested == null) slot = TimePlanning.find(day, hour("start", 9), hour("end", 18),
                zone, now.plusSeconds(60), duration, duration, busy);
            if (slot == null) {
                listener.reply("That time isn’t available. Try another time or say “tomorrow at 9 AM”.");
                return;
            }
            if (slot.day.equals(entry.date) && slot.start.equals(entry.start)) {
                listener.reply("That’s already on your schedule. What other time works?");
                return;
            }
            LocalTime reminder = store.reminder(entry.id);
            LocalDateTime movedReminder = null;
            String alert = "";
            if (reminder != null) {
                Duration offset = entry.start == null ? Duration.ZERO : Duration.between(entry.start, reminder);
                movedReminder = day.atTime(slot.start).plus(offset);
                if (!movedReminder.toLocalDate().equals(day) || zone.getRules().getValidOffsets(movedReminder).size() != 1
                        || !movedReminder.atZone(zone).toInstant().isAfter(now)) {
                    listener.reply("Your reminder wouldn’t fit at that time. Try another time or edit it in Plan.");
                    return;
                }
                alert = ", with a reminder at " + clock.format(movedReminder);
            }
            pending = new Proposal(entry, slot, zone, reminder, movedReminder);
            listener.suggest("Move " + entry.title + " to " + format(slot) + alert + "?");
        });
    }

    private List<TimePlanning.Block> busy(LocalDate day, List<DeviceCalendar.Occurrence> linked, String except, ZoneId zone) {
        return CalendarActivity.busyTimes(store.between(day.minusDays(1), day), linked, except, zone);
    }

    void confirm() {
        Proposal plan = pending;
        if (plan == null) {
            listener.reply("There’s no pending change.");
            return;
        }
        int attempt = ++revision;
        TimePlanning.Slot slot = plan.slot();
        Entry before = plan.original();
        ZoneId zone = plan.zone();
        connections.planningEvents(slot.day, slot.day, zone, linked -> {
            if (attempt != revision) return;
            discard();
            Entry current = store.find(before.id);
            if (current == null || current.done || current.event != before.event || !current.date.equals(before.date)
                    || !current.title.equals(before.title) || !Objects.equals(current.start, before.start)
                    || !Objects.equals(current.end, before.end) || store.repeatReminder(before.id) != 0
                    || !Objects.equals(store.reminder(before.id), plan.reminder()) || linked == null
                    || plan.movedReminder() != null && !plan.movedReminder().atZone(zone).toInstant().isAfter(Instant.now())
                    || !zone.equals(ZoneId.systemDefault()) || !TimePlanning.available(slot, zone, Instant.now(),
                        busy(slot.day, linked, before.id, zone))) {
                listener.reply("Your schedule changed. Let’s choose a fresh time.");
                return;
            }
            Entry moved = new Entry(current.id, current.title, slot.day, slot.start, slot.end,
                current.notes, current.event, false);
            try {
                if (plan.reminder() == null) store.save(moved);
                else store.save(moved, 0, plan.movedReminder());
                listener.reply("Moved " + moved.title + " to " + format(slot) + ".");
            } catch (IllegalArgumentException error) {
                listener.reply("I couldn’t move this item. Check your plan and try again.");
            }
        });
    }
}
