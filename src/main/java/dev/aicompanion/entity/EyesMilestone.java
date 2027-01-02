package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Step;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The eyes of the End and what is made for them. */
final class EyesMilestone extends Milestone {
    EyesMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.EYES, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new EyesMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.ours(Items.ENDER_EYE) >= count;
    }

    @Override
    Milestone wanting(int eyes) {
        return copy(eyes, CompanionMilestones.amount(eyes, "очей Края", "очи Края"), done);
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        signature.add(facts.carried(Items.ENDER_EYE));
    }

    @Override
    void counts(CompanionFacts facts, boolean fallback, Map<Item, Integer> into) {
        java.util.function.BiConsumer<Item, Integer> least = (wanted, n) -> into.merge(wanted, n, Math::max);
        for (Item part : List.of(Items.ENDER_EYE, Items.ENDER_PEARL, Items.BLAZE_POWDER)) least.accept(part, count);
        least.accept(Items.BLAZE_ROD, count / 2);
        // Every eye he has: the throws on the way to the stronghold break some.
        least.accept(Items.ENDER_EYE, Integer.MAX_VALUE);
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        int made = eyesToMake(facts);
        return made == 0 ? List.of() : List.of(CompanionMilestones.obtain(Items.ENDER_EYE, facts.carried(Items.ENDER_EYE) + made));
    }

    /** Of the eyes still to be made, those his own bag makes: the player's pearls and rods are his to give. */
    private int eyesToMake(CompanionFacts facts) {
        return Math.clamp(Math.min(facts.carried(Items.ENDER_PEARL), facts.carried(Items.BLAZE_POWDER) + 2 * facts.carried(Items.BLAZE_ROD)),
                0, Math.max(0, count - facts.ours(Items.ENDER_EYE)));
    }
}
