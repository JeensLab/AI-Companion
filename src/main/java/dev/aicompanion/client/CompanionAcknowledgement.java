package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionActionResult;

import java.util.List;
import java.util.function.Consumer;

/**
 * The canned «Сейчас сделаю» of a model plan: said once, when the server takes a step, so a refused order is never
 * promised. A plan that has to wait says that instead. No client classes: GameTests use it as the game does.
 */
public final class CompanionAcknowledgement {
    public static final String LATER = "Сначала закончу то, что делаю, потом возьмусь за это.";
    /** His own work turns the step away: it is tried once more and may still be refused, so nothing is promised. */
    public static final String BUSY = "Погоди, руки заняты.";
    private final String plan;
    private final Consumer<String> say;
    private Consumer<String> notice = line -> { };
    private boolean over, queued, busy, partOnly;

    /** {@code plan}: the words of the whole plan, blank when there are none to hold back. */
    public CompanionAcknowledgement(String plan, Consumer<String> say) {
        this.plan = plan;
        this.say = say;
    }

    /**
     * What of the reply is said as soon as it comes: the model's own words, and «Проверю, …» of a building or a way, which
     * promise nothing. The other words of a plan wait for the server.
     */
    public static String saidAtOnce(CompanionReply reply, String text) {
        if (reply.actions().isEmpty()) return text;
        return switch (reply.actions().getFirst().type()) {
            case "build_house", "guide_landmark", "guide_death" -> text;
            default -> "";
        };
    }

    void notices(Consumer<String> notice) { this.notice = notice; }

    /** The order stands in the queue behind other work. */
    synchronized void queued() {
        if (over || queued) return;
        queued = true;
        notice.accept(LATER);
    }

    synchronized void busy() {
        if (over || busy) return;
        busy = true;
        notice.accept(BUSY);
    }

    /** A part of the plan was given up: the words of the whole would promise it. */
    synchronized void gaveUp() { partOnly = true; }

    /**
     * The server took a step. One done at once that has its own words to say needs none before them, and what follows it,
     * like what is left after a part was given up, is named by its own step.
     */
    synchronized void taken(PlannedAction step, CompanionActionResult result, boolean finished) {
        if (over || !result.success()) return;
        if (finished && result.status() != CompanionActionResult.Status.ACCEPTED
                && !CompanionDialogue.summarize(List.of(step), result.message()).isBlank()) {
            partOnly = true;
            return;
        }
        String words = partOnly ? CompanionDialogue.acknowledge(List.of(step)) : plan;
        if (words.isBlank()) return;
        over = true;
        say.accept(words);
    }
}
