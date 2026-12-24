package dev.aicompanion.client;

import java.util.concurrent.CompletableFuture;

/**
 * Counts the orders that replaced the player's plans: a plan of an older generation is stale. The model answers the messages one at a time, in
 * the order they were sent, and each keeps the moment it was sent at: an order of the player's own after it drops it, and the plan of the message
 * before it is done first, whatever either of them starts with.
 */
public final class CompanionPlanGenerations {
    private volatile long current;
    /** The last moment, the one of the player's last order that replaced the plans, and the one of the last plan of the model's taken up. */
    private volatile long moment, ordered, planned;
    /** Done when no plan of the model's is under way. */
    private volatile CompletableFuture<?> open = CompletableFuture.completedFuture(null);

    public long get() { return current; }
    /** What a message keeps when it is sent. */
    public long sent() { return moment; }
    /** The player's own order replaces the plans. */
    public synchronized long incrementAndGet() { ordered = ++moment; return ++current; }
    /**
     * {@code replace} does it for a plan of the model's that starts with a priority order, {@code first}. Not for the answer to a message sent
     * before the answer to an earlier one came, while the plan of that one is under way: this one was promised to be done next, so its plan goes
     * behind. A «стоп» does not wait.
     * ponytail: a correction («нет, лучше иди за мной») waits its turn too; to let it cut in, tell it from a «потом…» by the words of the message.
     */
    public void byModel(long sent, String first, Runnable replace) {
        if (sent < planned && !open.isDone() && !"stop".equals(first)) return;
        long before = ordered;
        replace.run();
        ordered = before;
    }
    /** A plan of the model's is taken up; {@code plan} completes when it is over. */
    public synchronized void taken(CompletableFuture<?> plan) {
        planned = ++moment;
        open = open.isDone() ? plan : CompletableFuture.allOf(open, plan);
    }
    /** Whether a message sent at that moment is still to be answered. */
    public boolean stands(long sent) { return sent >= ordered; }
    /**
     * Null when the message stands. Else what the player reads about it: a line when he was told that it is done next ({@code promised}),
     * empty when not.
     */
    public String dropped(long sent, boolean promised, String text) {
        return stands(sent) ? null : promised ? "Просьба «" + text + "» отменена новым приказом." : "";
    }
}
