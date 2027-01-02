package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Step;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** An item hunted from what is in sight now. */
final class PreyMilestone extends Milestone {
    PreyMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.PREY, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new PreyMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return toGet(facts) == 0;
    }

    @Override
    Milestone wanting(int eyes) {
        String text = item == Items.BLAZE_ROD
                ? CompanionMilestones.amount((eyes + 1) / 2, "огненных стержней", "огненные стержни")
                : CompanionMilestones.amount(eyes, "жемчужин Края", "жемчуг Края");
        return copy(eyes, text, done);
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        signature.add(facts.carried(item));
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.prey(item) ? List.of(new Step("hunt_drop", BuiltInRegistries.ITEM.getKey(item).toString(), toGet(facts), "auto")) : List.of();
    }
}
