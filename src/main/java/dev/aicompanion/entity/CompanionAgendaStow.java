package dev.aicompanion.entity;

import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * With the bag full on a goal, the iron armor left under the diamond one and whatever else the goal has no use for (lapis, wool, gates: the same surplus
 * he puts away of his own accord when free) go into a chest, by the ordinary store order: a chest near by, or his own, made and set down. Thrown out is only a piece about to break (CompanionFreeCell). On the surface of the Overworld only: a mine's stairs
 * and the Nether are no place to leave things.
 */
final class CompanionAgendaStow {
    static final String STOW = "stow";
    /** In a row, storings that left the bag full: after those the goal goes on as it is. */
    private static final int TRIES = 3;
    /** Eight planks: without them a chest only stands somewhere near or does not, and one try tells which. */
    private static final int CHEST_LOGS = 2, CHEST_PLANKS = 8;
    /** Cells the surplus must hold to be worth the walk to a chest. */
    private static final int WORTH = 2;

    private CompanionAgendaStow() { }

    static boolean begin(MinecraftServer server, UUID owner, Goal goal, CompanionEntity c, CompanionFacts facts) {
        if (c.level().dimension() != Level.OVERWORLD || facts.belowMine() || goal.counter(STOW)[0] >= (woodForChest(c) ? TRIES : 1) || !c.freeCell.wantsRoom()) return false;
        List<PlannedAction> plan = new ArrayList<>();
        c.freeCell.outwornArmor().forEach((item, count) -> plan.add(new PlannedAction("store_items", 0, count, BuiltInRegistries.ITEM.getKey(item).toString(), "auto")));
        boolean armor = !plan.isEmpty(), more = surplusCells(c) >= WORTH;
        if (more) plan.add(new PlannedAction("store_items", 0, 1, CompanionWork.SURPLUS, "auto"));
        if (plan.isEmpty()) return false;
        goal.counter(STOW)[0]++;
        c.autonomySay("Сумка полна — сложу " + (!more ? "старую броню" : armor ? "старую броню и лишнее" : "лишнее") + " в сундук.");
        CompanionAgenda.start(server, owner, goal, c, STOW, null, plan);
        return true;
    }

    private static boolean woodForChest(CompanionEntity c) {
        int logs = 0, planks = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            var stack = c.getItem(slot);
            if (stack.is(Items.CHEST)) return true;
            if (stack.is(ItemTags.LOGS)) logs += stack.getCount();
            if (stack.is(ItemTags.PLANKS)) planks += stack.getCount();
        }
        return logs >= CHEST_LOGS || planks >= CHEST_PLANKS;
    }

    /** Cells of his bag a SURPLUS store order would empty now. */
    private static int surplusCells(CompanionEntity owner) {
        int cells = 0;
        int[] keeps = CompanionChests.leftoverKeeps(owner, CompanionWork.SURPLUS);
        for (int slot = 0; slot < keeps.length; slot++) if (!owner.getItem(slot).isEmpty() && CompanionChests.resource(owner.getItem(slot)) && keeps[slot] == 0) cells++;
        return cells;
    }

    /** A bag with room again makes the next full one a new case. */
    static void ended(Goal goal, CompanionEntity c) { if (!c.freeCell.wantsRoom()) goal.counter(STOW)[0] = 0; }
}
