package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Step;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;

/** A piece of gear to wear: the carried one is put on, a missing one is made of its material. */
final class PieceMilestone extends Milestone {
    PieceMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.PIECE, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new PieceMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    public String label(boolean fallback) {
        Tier level = CompanionMilestones.effective(tier, fallback);
        return (piece.slot == null ? "" : "надеть ") + "«" + CompanionWork.itemName(piece.item(level)) + "»";
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        Tier level = CompanionMilestones.effective(tier, fallback);
        return piece.slot == null ? CompanionMilestones.carriedAtLeast(facts, piece, level) > 0
                : CompanionMilestones.atLeast(piece, level).contains(facts.worn(piece.slot));
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        Tier level = CompanionMilestones.effective(tier, fallback);
        signature.add(CompanionMilestones.carriedAtLeast(facts, piece, level));
        signature.add(materialCount(facts, level));
        if (level == Tier.IRON) signature.add(facts.carried(net.minecraft.world.item.Items.RAW_IRON));
    }

    @Override
    void counts(CompanionFacts facts, boolean fallback, Map<Item, Integer> into) {
        java.util.function.BiConsumer<Item, Integer> least = (wanted, n) -> into.merge(wanted, n, Math::max);
        Tier level = CompanionMilestones.effective(tier, fallback);
        if (satisfied(facts, fallback, List.of()) || CompanionMilestones.carriedAtLeast(facts, piece, level) > 0) return;
        into.merge(level.material, piece.cost, Integer::sum);
        if (level == Tier.IRON) into.merge(net.minecraft.world.item.Items.RAW_IRON, piece.cost, Integer::sum);
        if (piece.slot == null) least.accept(net.minecraft.world.item.Items.STICK, CompanionMilestones.STICKS_MIN);
    }

    @Override
    public boolean dependsOn(Item output, CompanionFacts facts, boolean fallback) {
        return CompanionMilestones.carriedAtLeast(facts, piece, CompanionMilestones.effective(tier, fallback)) == 0
                && output == CompanionMilestones.effective(tier, fallback).material;
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        Tier level = CompanionMilestones.effective(tier, fallback);
        Item wanted = piece.item(level);
        if (piece.slot == null) return List.of(CompanionMilestones.obtain(wanted, 1));
        Item carried = CompanionMilestones.bestCarried(facts, piece, level);
        return carried != null ? List.of(CompanionMilestones.equip(carried))
                : List.of(CompanionMilestones.obtain(wanted, 1), CompanionMilestones.equip(wanted));
    }

    @Override
    int iron(CompanionFacts facts, boolean fallback) {
        return CompanionMilestones.effective(tier, fallback) == Tier.IRON
                && CompanionMilestones.carriedAtLeast(facts, piece, Tier.IRON) == 0 ? piece.cost : 0;
    }
}
