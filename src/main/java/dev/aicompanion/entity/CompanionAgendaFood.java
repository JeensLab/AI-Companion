package dev.aicompanion.entity;

import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.UUID;

/**
 * A goal's food before the hunt: what already lies ready in the chests of the home. What he left in his own furnaces is a batch of his own
 * and is collected as any other (CompanionFurnaceBatches.keepLeftover).
 */
final class CompanionAgendaFood {
    static final String HOME_FOOD = "food:home";
    private static final int RETRY_TICKS = 20 * 60 * 5;

    private CompanionAgendaFood() { }

    /** True when the step taken now is the walk to the chest of the home; only as far as he walks to his chests under a goal. */
    static boolean fromHome(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, Milestone pick, CompanionFacts facts, CompanionEntity c) {
        if (pick.kind() != Kind.FOOD && pick.kind() != Kind.EXPEDITION || facts.belowMine() || !(c.level() instanceof ServerLevel level)) return false;
        int missing = CompanionMilestones.portionsShort(pick, facts), had = facts.carried(CompanionMilestones.READY_FOOD::contains);
        if (missing <= 0 || had <= goal.chestFoodHad && level.getGameTime() < goal.chestFoodAfter) return false;
        var home = c.places.home();
        if (home == null || home.pos().distSqr(c.blockPosition()) > CompanionHomeTrip.CHAIN_TRIP * CompanionHomeTrip.CHAIN_TRIP) return false;
        Item found = null;
        int there = 0;
        for (BlockPos pos : CompanionContainers.blockEntitiesNear(level, home.pos(), CompanionHomeTrip.HOME_RADIUS)) {
            Container chest = CompanionContainers.chestAt(level, pos);
            if (chest == null) continue;
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stack = chest.getItem(slot);
                // Golden carrots are no ration to take out of a chest.
                if (stack.isEmpty() || !CompanionMilestones.READY_FOOD.contains(stack.getItem()) || stack.is(Items.GOLDEN_CARROT)) continue;
                if (found == null && c.work.items.canStore(List.of(stack.copyWithCount(1)))) found = stack.getItem();
                if (stack.is(found)) there += stack.getCount();
            }
        }
        if (found == null) return false;
        goal.chestFoodHad = had;
        goal.chestFoodAfter = level.getGameTime() + RETRY_TICKS;
        data.setDirty();
        CompanionAgenda.start(server, owner, goal, c, HOME_FOOD, null, List.of(new PlannedAction("take_items", 0, Math.min(missing, there),
                BuiltInRegistries.ITEM.getKey(found).toString(), "auto", CompanionChests.HOME)));
        return true;
    }
}
