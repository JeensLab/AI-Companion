package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/**
 * The stone pickaxe of a way dug by hand outside the mine (stairs down to a place, stairs out of a pit to the player; ticket 459): with no
 * pickaxe left for rock it is made where he stands of what the bag holds, as in the mine, and the bench he set down for it is taken up again.
 */
final class CompanionSpotPickaxe {
    private static final int PICKUP_WAIT = 20 * 3;

    private final CompanionWork w;
    private final CompanionExpeditionDig dig;
    private final CompanionExpeditionSupply supply;
    private boolean making;
    private BlockPos bench;
    private long pickupUntil;
    /** Why no pickaxe came of it, said to the player; empty when nothing went wrong or there was nothing to make one of. */
    String why = "";

    CompanionSpotPickaxe(CompanionWork w, CompanionExpeditionDig dig) {
        this.w = w;
        this.dig = dig;
        supply = new CompanionExpeditionSupply(w, dig);
    }

    /** The dig had no tool: true when a stone pickaxe is to be made and the way goes on. */
    boolean begin() {
        // Failed once: not tried over and over.
        if (!why.isEmpty()) return false;
        // With a pickaxe for rock it was an ore that wants a better one: another stone one would not take it either.
        if (rockTool()) { why = "Эту руду на пути нечем взять: нужна кирка покрепче, чем у меня."; return false; }
        return making = supply.canMakePickaxe() && w.owner.companionInventory.stream().noneMatch(this::theirs);
    }

    /** Stone or wood he is bringing to the player is not spent on a pickaxe. */
    private boolean theirs(ItemStack stack) {
        return (stack.is(ItemTags.STONE_TOOL_MATERIALS) || stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS))
                && (w.owner.carriedForPlayer(stack) || w.handOver.reserved(stack) > 0);
    }

    /** True while the tick goes to the pickaxe or to its bench. */
    boolean busy(ServerLevel level) {
        if (making) {
            make();
            return why.isEmpty();
        }
        if (level.getGameTime() < pickupUntil && w.owner.hasPendingLoot()) return true;
        if (bench == null) return false;
        if (!level.getBlockState(bench).is(Blocks.CRAFTING_TABLE) || w.owner.distanceToSqr(bench.getCenter()) > 16) { leave(); bench = null; return false; }
        // A cell for it is freed of junk, as for the drops of any block.
        w.owner.freeCell.forDrops(List.of(new ItemStack(Items.CRAFTING_TABLE)));
        switch (w.handOver.takeUp(level, bench, "Забираю свой верстак.")) {
            case CompanionHandOver.Taking.WORKING -> { }
            case CompanionHandOver.Taking.FULL -> { leave(); bench = null; }
            case CompanionHandOver.Taking.DONE -> { w.mine.taken(bench); bench = null; pickupUntil = level.getGameTime() + PICKUP_WAIT; }
        }
        return true;
    }

    /** Stopped for now: a bench still standing is a travelling one, which a work order picks up when it ends. */
    void pause() {
        leave();
        why = "";
        making = false;
        supply.forgiveFailedCrafts();
    }

    private void make() {
        var owner = w.owner;
        // As in the craft itself: the bench goes up again at once, so a cell of the stairs that shuts the way back will do.
        owner.placement.takenUpAtOnce = true;
        try { owner.freeCell.forCraft("minecraft:stone_pickaxe", 1, owner.hasCraftingTableNearby()); }
        finally { owner.placement.takenUpAtOnce = false; }
        if (!supply.craftStonePickaxe()) {
            making = false;
            why = "Копать нечем, а новую кирку сделать не вышло. " + owner.getLastTaskResult();
        } else if (rockTool()) {
            // Not yet while a niche is still being cut for the bench.
            making = false;
            bench = owner.placement.benchSetDown;
        }
    }

    private boolean rockTool() { return dig.hasTool(Blocks.STONE.defaultBlockState()); }

    private void leave() {
        if (bench != null && !w.owner.fieldBenches.contains(bench)) w.owner.fieldBenches.add(bench);
    }
}
