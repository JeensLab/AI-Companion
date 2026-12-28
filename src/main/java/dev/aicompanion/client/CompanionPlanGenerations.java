package dev.aicompanion.client;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Counts the orders that replaced the player's plans: a plan of an older generation is stale. The model answers the messages one at a time, in
 * the order they were sent, and each keeps the moment it was sent at: an order of the player's own after it drops it, and the plan of the message
 * before it is done first, whatever either of them starts with, unless it only calls him: help or «иди сюда» cannot wait for a pen to be built.
 */
public final class CompanionPlanGenerations {
    /** Why such a call replaces the plans: what he was at is put aside for «продолжай», a plan of one step too. */
    public static final String URGENT_CALL = "urgent_call";
    private static final Set<String> CALLS = Set.of("come", "enter_room", "wait", "protect", "hunt_mobs");
    private static final Set<String> BESIDE_A_CALL = Set.of("follow", "stop_protect", "equip_item", "unequip_item");
    private volatile long current;
    /** The last moment, the one of the player's last order that replaced the plans, and the one of the last plan of the model's taken up. */
    private volatile long moment, ordered, planned;
    // Speech can finish out of order. Only recordings made before the replacing order are stale.
    private long recordings, cancelledThrough;
    /** Done when no plan of the model's is under way. */
    private volatile CompletableFuture<?> open = CompletableFuture.completedFuture(null);

    public long get() { return current; }
    /** What a message keeps when it is sent. */
    public long sent() { return moment; }
    public synchronized long beginRecording() { return ++recordings; }
    public synchronized boolean acceptsRecording(long recording) { return recording > cancelledThrough; }
    /** A typed order or a world change cancels every recording so far. */
    public long incrementAndGet() { return incrementAndGet(0); }
    /** A spoken order leaves later recordings intact, even when they are already being transcribed. */
    public synchronized long incrementAndGet(long recording) {
        cancelledThrough = recording == 0 ? recordings : Math.max(cancelledThrough, recording);
        ordered = ++moment;
        return ++current;
    }
    /** {@code replace} does it; what he asked the model before it is dropped ({@link #stands}), so the message after it does not wait for those answers. */
    public void byPlayer(Runnable replace) {
        replace.run();
        OpenRouterClient.dropAsked();
    }
    /**
     * {@code replace} does it, for the reason it is given, for a {@code plan} of the model's that starts with a priority order. Not for the answer
     * to a message sent before the answer to an earlier one came, while the plan of that one is under way: this one was promised to be done next,
     * so its plan goes behind. A «стоп» and a plain call do not wait.
     * ponytail: a correction («нет, лучше иди за мной») waits its turn too; to let it cut in, tell it from a «потом…» by the words of the message.
     */
    public void byModel(long sent, List<PlannedAction> plan, Consumer<String> replace) {
        boolean next = sent < planned && !open.isDone() && !"stop".equals(plan.getFirst().type());
        if (next && !onlyCalls(plan)) return;
        long before = ordered;
        long beforeSpeech = cancelledThrough;
        replace.accept(next ? URGENT_CALL : CompanionLocalCommands.priorityReason(plan));
        ordered = before;
        cancelledThrough = beforeSpeech;
    }
    /** «Иди сюда», «помоги!», «подожди», «убей зомби», maybe with a sword in hand: the plan has no work of its own that could wait. */
    private static boolean onlyCalls(List<PlannedAction> plan) {
        return plan.stream().anyMatch(step -> CALLS.contains(step.type())) && plan.stream().allMatch(step -> CALLS.contains(step.type()) || BESIDE_A_CALL.contains(step.type()));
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
