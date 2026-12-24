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
    /**
     * {@code replace} does it for a plan of the model's that starts with a priority order, {@code first}. Not for the answer to a message sent
     * before another such plan replaced the others: what he is at is the request before it then, and this one was promised to be done next, so
     * its plan goes behind. A «стоп» does not wait.
     * ponytail: a correction («нет, лучше иди за мной») waits its turn too; to let it cut in, tell it from a «потом…» by the words of the message.
     */
    public void byModel(long asked, String first, Runnable replace) {
        if (asked != current && !"stop".equals(first)) return;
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
