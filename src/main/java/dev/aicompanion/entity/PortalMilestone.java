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

/** A built or found Nether portal. */
final class PortalMilestone extends Milestone {
    PortalMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.PORTAL, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new PortalMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.portal() || CompanionMilestones.rodsForFrames(facts, all);
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        signature.add(facts.carried(Items.OBSIDIAN));
    }

    @Override
    void counts(CompanionFacts facts, boolean fallback, Map<Item, Integer> into) {
        java.util.function.BiConsumer<Item, Integer> least = (wanted, n) -> into.merge(wanted, n, Math::max);
        least.accept(Items.OBSIDIAN, 10);
        least.accept(Items.BUCKET, 1);
    }

    @Override
    public boolean doneAbove(CompanionFacts facts, boolean fallback) {
        // Short of obsidian the portal stage has to get it first, and that may be down here (CompanionLavaTrip); a frame begun, or the player down here too, and it is built here.
        return facts.carried(Items.OBSIDIAN) >= CompanionPortalBuild.OBSIDIAN && facts.inFrame() == 0 && !facts.playerBelow();
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return List.of(new Step("build_portal", "", 1, "auto"));
    }
}
