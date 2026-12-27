package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionActionResult;

import java.util.List;
import java.util.function.Consumer;

/**
 * The canned «Сейчас сделаю» of a model plan: said once, when the server takes the first step, so a refused order is never
 * promised. A plan that has to wait says that instead. No client classes: GameTests use it as the game does.
 */
public final class CompanionAcknowledgement {
    public static final String LATER = "Сначала закончу то, что делаю, потом возьмусь за это.";
    private final Runnable say;
    private Consumer<String> notice = line -> { };
    private boolean over, waited;

    public CompanionAcknowledgement(Runnable say) { this.say = say; }

    /** What of the reply is said, and kept in the history, as soon as it comes: a plan's words are the canned ones and wait for the server. */
    public static String saidAtOnce(CompanionReply reply, String text) { return reply.actions().isEmpty() ? text : ""; }

    void notices(Consumer<String> notice) { this.notice = notice; }

    /** The order waits for other work: said once, and not after the acknowledgement. */
    synchronized void waits() {
        if (over || waited) return;
        waited = true;
        notice.accept(LATER);
    }

    /** A part of the plan was given up before anything started: the words about it would be false. */
    synchronized void never() { over = true; }

    /** The server took a step. One done at once that has its own words to say needs no «Сейчас» before them. */
    synchronized void taken(PlannedAction step, CompanionActionResult result, boolean finished) {
        if (over || finished && result.status() != CompanionActionResult.Status.ACCEPTED
                && !CompanionDialogue.summarize(List.of(step), result.message()).isBlank()) return;
        over = true;
        say.run();
    }
}
