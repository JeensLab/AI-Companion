package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Step;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A stock of one item, with the obsidian and flint and steel shortcuts of the portal. */
final class StockMilestone extends Milestone {
    StockMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.STOCK, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new StockMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.carried(item) >= count || item == Items.OBSIDIAN && (facts.carried(item) + facts.inFrame() >= count || facts.portal())
                // Nor is the flint and steel that lights it; preparing for the Nether alone still asks for one, whatever rods he has.
                || (item == Items.OBSIDIAN || item == Items.FLINT_AND_STEEL && all.stream().anyMatch(other -> other instanceof EyesMilestone))
                        && CompanionMilestones.rodsForFrames(facts, all);
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        signature.add(facts.carried(item));
    }

    @Override
    void counts(CompanionFacts facts, boolean fallback, Map<Item, Integer> into) {
        into.merge(item, count, Math::max);
    }

    @Override
    public boolean dependsOn(Item output, CompanionFacts facts, boolean fallback) {
        return output == item || output == Items.IRON_INGOT && iron(facts, fallback) > 0;
    }

    @Override
    public boolean doneAbove(CompanionFacts facts, boolean fallback) {
        return item == Items.COBBLESTONE || super.doneAbove(facts, fallback);
    }

    @Override
    boolean rationBelow(CompanionFacts facts) {
        return facts.belowMine() && item == Items.COBBLESTONE
                && facts.carried(held -> CompanionSeal.seals(new ItemStack(held))) >= CompanionMilestones.SEALS_MIN;
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        if (!supported) return List.of();
        if (item == Items.OBSIDIAN && facts.carried(Items.DIAMOND) >= Piece.PICKAXE.cost
                && facts.carried(Items.DIAMOND_PICKAXE) + facts.carried(Items.NETHERITE_PICKAXE) == 0)
            return List.of(CompanionMilestones.obtain(Items.DIAMOND_PICKAXE, 1), CompanionMilestones.obtain(item, count - facts.inFrame()));
        return List.of(CompanionMilestones.obtain(item, item == Items.OBSIDIAN ? count - facts.inFrame() : count));
    }

    @Override
    int iron(CompanionFacts facts, boolean fallback) {
        if (facts.carried(item) >= count) return 0;
        return item == Items.FLINT_AND_STEEL ? 1 : item == Items.WATER_BUCKET && facts.carried(Items.BUCKET) == 0 ? CompanionMilestones.BUCKET_INGOTS : 0;
    }
}
