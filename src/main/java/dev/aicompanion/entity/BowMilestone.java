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
import net.minecraft.world.item.Items;

/** The bow and arrows for the dragon, made in lots so one missing lot does not hold the rest. */
final class BowMilestone extends Milestone {
    BowMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.BOW, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new BowMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.carried(Items.BOW) > 0 && facts.carried(Items.ARROW) >= count;
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        for (Item part : List.of(Items.BOW, Items.ARROW, Items.STRING, Items.FEATHER, Items.FLINT)) signature.add(facts.carried(part));
    }

    @Override
    void counts(CompanionFacts facts, boolean fallback, Map<Item, Integer> into) {
        java.util.function.BiConsumer<Item, Integer> least = (wanted, n) -> into.merge(wanted, n, Math::max);
        least.accept(Items.ARROW, CompanionMilestones.ARROWS);
        if (satisfied(facts, fallback, List.of())) return;
        least.accept(Items.STRING, 3);
        least.accept(Items.FLINT, CompanionMilestones.ARROWS / 4);
        least.accept(Items.FEATHER, CompanionMilestones.ARROWS / 4);
        least.accept(Items.STICK, CompanionMilestones.ARROWS / 4);
    }

    @Override
    public boolean doneAbove(CompanionFacts facts, boolean fallback) {
        return true;
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        List<Step> steps = new ArrayList<>();
        if (facts.carried(Items.BOW) == 0) steps.add(CompanionMilestones.obtain(Items.BOW, 1));
        for (int lot = facts.carried(Items.ARROW) / CompanionMilestones.ARROW_LOT * CompanionMilestones.ARROW_LOT + CompanionMilestones.ARROW_LOT;
                lot <= count; lot += CompanionMilestones.ARROW_LOT) steps.add(CompanionMilestones.obtain(Items.ARROW, lot));
        return steps;
    }
}
