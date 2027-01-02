package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Step;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.List;
import net.minecraft.world.item.Item;

/** Ready food of the mine or of the dragon goal. */
final class FoodMilestone extends Milestone {
    FoodMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.FOOD, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new FoodMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.carried(CompanionMilestones.READY_FOOD::contains) >= count;
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        signature.add(facts.carried(CompanionMilestones.READY_FOOD::contains));
        signature.add(facts.carried(CompanionMilestones.RAW_MEAT::contains));
    }

    @Override
    boolean rationBelow(CompanionFacts facts) {
        return facts.belowMine() && facts.foodPoints() >= CompanionMilestones.FOOD_POINTS;
    }

    @Override
    public boolean dependsOn(Item output, CompanionFacts facts, boolean fallback) {
        return CompanionMilestones.READY_FOOD.contains(output);
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return foodSteps(facts, count - facts.carried(CompanionMilestones.READY_FOOD::contains));
    }
}
