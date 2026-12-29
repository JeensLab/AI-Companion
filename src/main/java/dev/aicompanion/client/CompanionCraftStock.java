package dev.aicompanion.client;

import net.minecraft.core.registries.BuiltInRegistries;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The runner's words about a craft that takes from the chests, or is short of something. */
final class CompanionCraftStock {
    private CompanionCraftStock() { }

    static String took(PlannedAction take) {
        return "Взял из сундука: «" + CompanionDialogue.itemName(take.item()) + "» — " + take.count() + ".";
    }

    /** What follows «Не хватает» in {@link #line}, for CompanionDialogue to say it with its numbers. */
    static final String LIST = ": [^.\\n]+";

    /** «Не хватает: брёвна — 6, «Уголь» — 16.» */
    static String line(List<String> parts) { return "Не хватает: " + String.join(", ", parts) + "."; }

    /**
     * Several things lacked are all named; one is said with its count from the chain, {@code one}. A chain through a furnace is
     * left to that too: the crafting planner would name what comes out of it, not what has to be dug.
     */
    static CompletableFuture<String> several(CompanionPlanRunner.Port port, String item, int count, List<PlannedAction> chain,
                                             java.util.function.Supplier<CompletableFuture<String>> one) {
        if (chain.stream().anyMatch(step -> "smelt_items".equals(step.type()))) return one.get();
        return port.craftLacking(item, count).thenCompose(parts -> parts.size() > 1 ? CompletableFuture.completedFuture(line(parts)) : one.get());
    }

    /** A craft that failed for good says what the bag lacks for it, before the reason the step gave. */
    static CompletableFuture<String> withLack(CompanionPlanRunner.Port port, PlannedAction action, String message) {
        if (!"craft_item".equals(action.type()) || action.count() < 1) return CompletableFuture.completedFuture(message);
        return port.craftLacking(action.item(), action.count()).handle((parts, failure) -> failure != null || parts.isEmpty() ? message : line(parts) + " " + message);
    }
}
