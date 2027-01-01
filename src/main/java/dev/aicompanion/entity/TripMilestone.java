package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.List;
import net.minecraft.world.item.Item;

/** A place reached only with the player, or a prey carried there. */
final class TripMilestone extends Milestone {
    TripMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.TRIP, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new TripMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return item != null && CompanionMilestones.toGet(facts, item,
                Math.min(count > 0 ? count : CompanionMilestones.EYES, CompanionMilestones.FRAMES)) == 0;
    }

    @Override
    Milestone wanting(int eyes) {
        return item == null ? this : copy(eyes, label, done);
    }
}
