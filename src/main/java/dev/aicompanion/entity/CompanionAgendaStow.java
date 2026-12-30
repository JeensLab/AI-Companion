package dev.aicompanion.entity;

import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The iron armor a goal leaves in the bag under the diamond one goes into a chest when the bag is full, by the ordinary store order: a chest near by,
 * or his own, made and set down. Thrown out is only a piece about to break (CompanionFreeCell). On the surface of the Overworld only: a mine's stairs
 * and the Nether are no place to leave things.
 */
final class CompanionAgendaStow {
    static final String STOW = "stow";
    /** In a row, storings that left armor in the bag: after those the goal goes on as it is. */
    private static final int TRIES = 3;

    private CompanionAgendaStow() { }

    static boolean begin(MinecraftServer server, UUID owner, Goal goal, CompanionEntity c, CompanionFacts facts) {
        if (c.level().dimension() != Level.OVERWORLD || facts.belowMine() || goal.counter(STOW)[0] >= TRIES || !c.freeCell.wantsRoom()) return false;
        List<PlannedAction> plan = new ArrayList<>();
        c.freeCell.outwornArmor().forEach((item, count) -> plan.add(new PlannedAction("store_items", 0, count, BuiltInRegistries.ITEM.getKey(item).toString(), "auto")));
        if (plan.isEmpty()) return false;
        goal.counter(STOW)[0]++;
        c.autonomySay("Сумка полна — сложу старую броню в сундук.");
        CompanionAgenda.start(server, owner, goal, c, STOW, null, plan);
        return true;
    }

    /** What went into the chest makes the next full bag a new case. */
    static void ended(Goal goal, CompanionEntity c) { if (c.freeCell.outwornArmor().isEmpty()) goal.counter(STOW)[0] = 0; }
}
