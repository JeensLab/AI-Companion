package dev.aicompanion.client;

/**
 * Counts the orders that replaced the player's plans: a plan of an older generation is stale. A message still at the model is so only when the
 * order was the player's own. The model answers the messages one at a time, in the order they were sent, so when it is a plan of the model's
 * that replaces the others («подойди и дай хлеба»), every message without an answer was sent after the one it answers, and is done next.
 */
public final class CompanionPlanGenerations {
    private volatile long current;
    /** The generation of the player's last order that replaced the plans: a message sent before it is not answered any more. */
    private volatile long ordered;

    public long get() { return current; }
    /** The player's own order replaces the plans. */
    public synchronized long incrementAndGet() { return ordered = ++current; }
    /** {@code replace} does it for a plan of the model's. */
    public void byModel(Runnable replace) {
        long before = ordered;
        replace.run();
        ordered = before;
    }
    /** Whether a message sent in the generation {@code asked} is still to be answered. */
    public boolean stands(long asked) { return asked >= ordered; }
    /**
     * Null when the message stands. Else what the player reads about it: a line when he was told that it is done next ({@code promised}),
     * empty when not.
     */
    public String dropped(long asked, boolean promised, String text) {
        return stands(asked) ? null : promised ? "Просьба «" + text + "» отменена новым приказом." : "";
    }
}
