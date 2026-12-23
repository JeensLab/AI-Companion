package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import net.neoforged.neoforge.event.CommandEvent;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * The queue and the player's words as they were when «продолжай» was asked of the server: the generation of plans, the last request
 * submitted, and how often he has spoken or pressed something since the game started. The answer comes back later, and one to anything
 * newer does nothing: an order on its way to the model has not touched the queue yet, and a command or a button never does.
 */
public record CompanionGoOnMark(long generation, long newest, long words) {
    /** Single player: the client and its server share it. */
    private static final AtomicLong HEARD = new AtomicLong();

    /** A new word, command or button of the player. */
    public static void heard() { HEARD.incrementAndGet(); }

    /** A «/companion …» command of his: the stop and the rest of them act on the server alone. */
    public static void onCommand(CommandEvent event) {
        if (event.getParseResults().getReader().getString().startsWith("companion ")) heard();
    }

    public static CompanionGoOnMark of(long generation, long newest) { return new CompanionGoOnMark(generation, newest, HEARD.get()); }

    /** {@code now}: the mark as the answer arrives. {@code answer}: his words, null when something waits to be resumed. */
    public void answered(CompanionGoOnMark now, String trace, String answer, Consumer<String> say, Runnable resume) {
        if (!equals(now)) CompanionDiagnostics.event(trace, "go_on_dropped", "asked", this, "now", now);
        else if (answer != null) say.accept(answer);
        else resume.run();
    }
}
