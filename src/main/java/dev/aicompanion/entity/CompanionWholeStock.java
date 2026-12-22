package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;

/**
 * «Всё» of one named thing (issue 52). A craft of it uses the bag only and never goes to gather: a stack at a time, a few
 * ticks apart, a smaller one where a stack is not made, ten stacks at most.
 */
final class CompanionWholeStock {
    /** A take's or a hand-over's requestedCount for «всё»: whatever there is of the thing. */
    static final int EVERY = Integer.MAX_VALUE;
    private static final int MOST = dev.aicompanion.client.CompanionPlanCodec.MAX_CRAFT;
    /** Ticks between two stacks: each is planned in a tick of its own. */
    private static final int PACE = 4;

    final CompanionWork w;
    /** The order the two numbers below belong to. */
    private long task = -1;
    private int made, stack;

    CompanionWholeStock(CompanionWork w) { this.w = w; }

    /** The actions for which count 0 on the server means «всё» of the item. */
    static boolean takesAction(String action) {
        return "bench_craft".equals(action) || "cutter_craft".equals(action) || "give_items".equals(action) || "take_items".equals(action);
    }

    /** A craft of «всё» is under way: its stacks are one deed, told when it ends. */
    boolean running() {
        return w.job == CompanionWork.Job.CRAFT && w.phase == CompanionWork.Phase.CRAFT && w.requestedCount == CompanionWork.ALL_CARRIED;
    }

    void craft() {
        if (!(w.owner.level() instanceof ServerLevel level)) return;
        if (task != w.taskId) { task = w.taskId; made = 0; stack = 64; }
        int size = Math.min(stack, MOST - made);
        CompanionCrafting.Plan plan = CompanionCrafting.plan(level, w.owner.companionInventory, w.requestedItem, size,
                w.owner.hasCraftingTableNearby(), w.owner.placement.inReach(Blocks.STONECUTTER) != null);
        if (!plan.success()) {
            if (size > 1) { stack = size / 2; w.cooldown = PACE; }
            else if (made == 0) w.finish(false, plan.message());
            else end(plan.shortage() ? " — из сумки больше не выходит." : ". " + plan.message());
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(w.requestedItem));
        int before = w.items.countCarried(item);
        CompanionActionResult result = w.owner.placement.craftFromBag(w.requestedItem, size, false, plan);
        if (!result.success()) {
            if (made == 0) w.finish(false, result.message());
            else end(". " + result.message());
            return;
        }
        made += w.items.countCarried(item) - before;
        if (made >= MOST) end(". За раз больше " + MOST + " не делаю.");
        else w.cooldown = PACE;
    }

    private void end(String tail) {
        String report = "Скрафтил всего " + made + " «" + CompanionWork.itemName(w.requestedItem) + "»" + tail;
        if (w.requestedItem.matches(".*_(pickaxe|axe|shovel|hoe|sword)")) report += " " + w.owner.equipForWork(w.requestedItem).message();
        w.finish(CompanionActionResult.ok(report + " В сумке: " + w.owner.getStoredItemsSummary() + ".")
                .withEvidence(new CompanionActionResult.Evidence(w.taskId, "craft_item", w.requestedItem, made, w.owner.getUUID(), null, null)));
    }
}
