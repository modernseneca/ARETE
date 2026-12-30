package org.arete.discipline;

import static org.arete.discipline.AuraCommand.Action;
import java.time.LocalTime;

/** JVM regression checks for the speech and keyboard command boundary. */
public final class AuraCommandChecks {
    public static void main(String[] args) {
        check("No, wait! Don’t do that. Reschedule it to 3 p.m.", false, Action.MOVE, "", -1, LocalTime.of(15, 0));
        check("Aura, move my call Leo to tomorrow at 3:15 PM", false, Action.MOVE, "call leo", 1, LocalTime.of(15, 15));
        check("Change that to tomorrow", false, Action.MOVE, "", 1, null);
        check("reschedule that", false, Action.CLARIFY_TIME, "", -1, null);
        check("Move it to 3", false, Action.CLARIFY_TIME, "", -1, null);
        check("three p.m.", true, Action.MOVE, "", -1, LocalTime.of(15, 0));
        check("move it to 24:15", false, Action.CLARIFY_TIME, "", -1, null);
        check("move that to the next free slot", false, Action.MOVE, "", -1, null);
        check("Tomorrow at noon", true, Action.MOVE, "", 1, LocalTime.NOON);
        check("12 AM", true, Action.MOVE, "", -1, LocalTime.MIDNIGHT);
        check("What’s next?", false, Action.NEXT, "", -1, null);
        check("No, wait, don't do that", true, Action.CANCEL, "", -1, null);
        check("Pause.", true, Action.WAIT, "", -1, null);
        check("Confirm move", true, Action.CONFIRM, "", -1, null);
        check("Yes", true, Action.CHECK, "", -1, null);
        check("No, make it 4 PM instead", true, Action.MOVE, "", -1, LocalTime.of(16,0));
        check("How about tomorrow at 2 PM?", true, Action.MOVE, "", 1, LocalTime.of(14,0));
        check("Can you move it to midnight?", false, Action.MOVE, "", -1, LocalTime.MIDNIGHT);
        check("Don't move that", true, Action.CANCEL, "", -1, null);
        check("Do not reschedule my call", true, Action.CANCEL, "", -1, null);
        check("Aura, remind me to phone Leo at 3 pm", true, Action.DRAFT, "", -1, null);
        check("replay the briefing", false, Action.REVIEW, "", -1, null);
        check("Continue my briefing", false, Action.RESUME, "", -1, null);
        check("Remind me every 20 minutes to call Leo", false, Action.DRAFT, "", -1, null);
        String output = "Move Call Leo to tomorrow at 3 PM?";
        if (!AuraCommand.interruption("move call Leo", output).isEmpty()) throw new AssertionError("Speaker echo");
        if (!AuraCommand.interruption("move call Leo to tomorrow at three", output).isEmpty())
            throw new AssertionError("Speaker echo with a transcribed number");
        if (!AuraCommand.interruption("I bought some coffee", output).isEmpty()) throw new AssertionError("Background speech");
        if (!AuraCommand.interruption("don't move it", output).equals("don't move it"))
            throw new AssertionError("Lost negation during interruption");
        if (!AuraCommand.interruption("my meeting, wait, move it to tomorrow", output).equals("wait move it to tomorrow"))
            throw new AssertionError("Spoken interruption");
        System.out.println("Aura command and interruption checks passed");
    }

    private static void check(String phrase, boolean waiting, Action action, String target, int days, LocalTime time) {
        AuraCommand command = AuraCommand.parse(phrase, waiting);
        if (command.action() != action || !command.target().equals(target) || command.days() != days
                || !java.util.Objects.equals(command.time(), time)) throw new AssertionError(phrase + " -> " + command);
    }
}
