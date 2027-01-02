package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Step;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The mine expedition of the diamond goal and the iron trips of the big goals. */
final class ExpeditionMilestone extends Milestone {
    ExpeditionMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.EXPEDITION, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new ExpeditionMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.carried(item) >= count;
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        signature.add(facts.carried(item));
        signature.add(facts.mineOpened());
    }

    @Override
    void counts(CompanionFacts facts, boolean fallback, Map<Item, Integer> into) {
        java.util.function.BiConsumer<Item, Integer> least = (wanted, n) -> into.merge(wanted, n, Math::max);
        least.accept(item, count);
        least.accept(Items.TORCH, CompanionMilestones.TORCHES_MIN);
        least.accept(Items.STICK, CompanionMilestones.STICKS_MIN);
    }

    @Override
    int plugs() {
        return CompanionMilestones.SEALS_MIN;
    }

    @Override
    public boolean dependsOn(Item output, CompanionFacts facts, boolean fallback) {
        return CompanionMilestones.READY_FOOD.contains(output) && facts.foodPoints() < CompanionMilestones.FOOD_POINTS;
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        // Below the entrance only the sword is made up (after a death he comes back to his things down there and must not
        // go on bare-handed); the rest of the kit waits, the way up is for a retreat or a pickaxe he cannot make there.
        // A trip for the iron of his first iron pickaxe: the iron he already has is for it, not for a sword or a shield of the kit.
        boolean keepIron = item == Items.RAW_IRON && facts.carried(Items.IRON_PICKAXE) + facts.carried(Items.DIAMOND_PICKAXE)
                + facts.carried(Items.NETHERITE_PICKAXE) == 0;
        List<Step> steps = facts.inMine() ? swordSteps(facts, keepIron) : supplySteps(facts, keepIron);
        if (facts.inMine()) steps.addAll(shieldSteps(facts, false));
        steps.add(digStep(facts));
        return steps;
    }

    @Override
    boolean woodlessKit(CompanionFacts facts) {
        return facts.foodPoints() >= CompanionMilestones.FOOD_POINTS && facts.carried(Items.TORCH) >= CompanionMilestones.TORCHES_WOODLESS;
    }

    @Override
    boolean torchesShort(Item output, CompanionFacts facts, int wanted) {
        return (output == Items.CHARCOAL || output == Items.COAL)
                && facts.carried(Items.TORCH) + 4L * (facts.carried(Items.COAL) + facts.carried(Items.CHARCOAL)) < wanted;
    }

    private List<Step> supplySteps(CompanionFacts facts, boolean keepIron) {
        List<Step> steps = new ArrayList<>();
        // The coal he carries is made into torches first: a trip for ore to reach the full stock may find none, and then the bag's coal must still be enough.
        int sticksLeft = facts.carried(Items.STICK);
        boolean stockShort = false;
        int stockSticks = 0;
        // A trip for iron cooks before it makes torches (CompanionAgendaWaits.foodFirst): one coal is left to cook the meat on.
        int coal = Math.max(0, facts.carried(Items.COAL) - (item == Items.RAW_IRON && facts.foodPoints() < CompanionMilestones.FOOD_POINTS ? 1 : 0));
        if (facts.carried(Items.TORCH) < CompanionMilestones.TORCHES_STOCK) {
            int torches = (int) Math.clamp(facts.carried(Items.TORCH) + 4L * coal, CompanionMilestones.TORCHES_MIN, CompanionMilestones.TORCHES_STOCK);
            stockShort = torches < CompanionMilestones.TORCHES_STOCK;
            if (torches > facts.carried(Items.TORCH)) steps.add(CompanionMilestones.obtain(Items.TORCH, torches));
            // Only the coal in the bag turns into torches here: a torch the plan cannot make takes no stick.
            int made = (int) Math.min(torches - facts.carried(Items.TORCH), 4L * coal);
            sticksLeft -= (made + 3) / 4;
            stockSticks = (CompanionMilestones.TORCHES_STOCK - torches + 3) / 4;
        }
        if (facts.carried(Items.STONE_PICKAXE) < CompanionMilestones.STONE_PICKAXES_MIN) {
            // With no coal the torches are made of charcoal, which takes all the wood there is: the pickaxes come first (seed 20261031, 30.12: one board short of the second one).
            boolean charcoal = facts.carried(Items.COAL) + facts.carried(Items.CHARCOAL) == 0;
            steps.add(charcoal ? 0 : steps.size(), CompanionMilestones.obtain(Items.STONE_PICKAXE, CompanionMilestones.STONE_PICKAXES_STOCK));
            sticksLeft -= CompanionMilestones.STICKS_PER_PICKAXE * (CompanionMilestones.STONE_PICKAXES_STOCK - facts.carried(Items.STONE_PICKAXE));
        }
        steps.addAll(swordSteps(facts, keepIron));
        if (sparePickaxe(facts)) steps.add(CompanionMilestones.obtain(Items.IRON_PICKAXE, 2));
        if (facts.carried(Items.CRAFTING_TABLE) == 0) steps.add(CompanionMilestones.obtain(Items.CRAFTING_TABLE, 1));
        // The torches and the pickaxes made above take their sticks first, the full stock of torches too (seed 314159: it took the last eight, and the
        // pickaxes ran out at the diamonds' depth): what is left must still be enough for a pickaxe made below.
        boolean stockTorches = stockShort && facts.coalInSight();
        if (stockTorches) sticksLeft -= stockSticks;
        if (sticksLeft < CompanionMilestones.STICKS_MIN) steps.add(CompanionMilestones.obtain(Items.STICK, CompanionMilestones.STICKS_STOCK));
        if (facts.carried(held -> CompanionSeal.seals(new ItemStack(held))) < CompanionMilestones.SEALS_MIN)
            steps.add(CompanionMilestones.obtain(Items.COBBLESTONE, CompanionMilestones.SEALS_STOCK));
        if (facts.foodPoints() < CompanionMilestones.FOOD_POINTS)
            steps.addAll(foodSteps(facts,
                    Math.ceilDiv(CompanionMilestones.FOOD_POINTS - facts.foodPoints(), CompanionMilestones.READY_FOOD_POINTS)));
        // The full stock last, and only for coal in sight: coal fetched from afar may not be found, and a failed step must not take the rest of the kit with it.
        if (stockTorches) steps.add(CompanionMilestones.obtain(Items.TORCH, CompanionMilestones.TORCHES_STOCK));
        steps.addAll(shieldSteps(facts, !keepIron));
        return steps;
    }

    private static List<Step> swordSteps(CompanionFacts facts, boolean keepIron) {
        List<Step> steps = new ArrayList<>();
        if (facts.carried(CompanionMilestones.MINE_SWORDS::contains) == 0)
            steps.add(CompanionMilestones.obtain(!keepIron && facts.carried(Items.IRON_INGOT) >= CompanionMilestones.IRON_SWORD_INGOTS
                    ? Items.IRON_SWORD : Items.STONE_SWORD, 1));
        return steps;
    }
}
