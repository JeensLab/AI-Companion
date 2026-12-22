package dev.aicompanion.client;

import java.util.function.Consumer;

/**
 * The queue as it was when «продолжай» was asked of the server: the generation of plans (a «стой» or an order that drops them turns it)
 * and the last request submitted. The answer comes back later, and one to a queue that changed meanwhile does nothing.
 */
public record CompanionGoOnMark(long generation, long newest) {
    /** {@code now}: the queue as the answer arrives. {@code answer}: his words, null when something waits to be resumed. */
    public void answered(CompanionGoOnMark now, String answer, Consumer<String> say, Runnable resume) {
        if (!equals(now)) return;
        if (answer != null) say.accept(answer);
        else resume.run();
    }
}
