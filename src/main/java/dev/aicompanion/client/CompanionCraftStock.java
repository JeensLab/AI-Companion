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

    /** «Не хватает: брёвна — 6, «Уголь» — 16.» */
    static String line(List<String> parts) { return "Не хватает: " + String.join(", ", parts) + "."; }

    /** A craft that failed for good says what the bag lacks for it, before the reason the step gave. */
    static CompletableFuture<String> withLack(CompanionPlanRunner.Port port, PlannedAction action, String message) {
        if (!"craft_item".equals(action.type()) || action.count() < 1) return CompletableFuture.completedFuture(message);
        return port.craftLacking(action.item(), action.count()).handle((parts, failure) -> failure != null || parts.isEmpty() ? message : line(parts) + " " + message);
    }
}
