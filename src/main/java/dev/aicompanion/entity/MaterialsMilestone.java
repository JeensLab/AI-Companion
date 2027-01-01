package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import dev.aicompanion.entity.CompanionMilestones.Piece;
import dev.aicompanion.entity.CompanionMilestones.Step;
import dev.aicompanion.entity.CompanionMilestones.Tier;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The material for the pieces still missing at the chosen tier, diamonds falling back to iron. */
final class MaterialsMilestone extends Milestone {
    MaterialsMilestone(String key, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        super(key, Kind.MATERIALS, piece, tier, item, count, label, supported, done);
    }

    @Override
    Milestone copy(int count, String label, boolean done) {
        return new MaterialsMilestone(key, piece, tier, item, count, label, supported, done);
    }

    @Override
    public String label(boolean fallback) {
        return "материал на снаряжение: «" + CompanionWork.itemName(CompanionMilestones.effective(tier, fallback).material) + "»";
    }

    @Override
    boolean concernsDiamonds(boolean fallback) {
        return CompanionMilestones.effective(tier, fallback) == Tier.DIAMOND;
    }

    @Override
    Milestone mined(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return Milestone.of(key, Kind.EXPEDITION, null, Tier.DIAMOND, Items.DIAMOND, need(facts, fallback, all, true), label(fallback), true);
    }

    @Override
    boolean satisfiedNow(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return facts.carried(CompanionMilestones.effective(tier, fallback).material) >= need(facts, fallback, all, true);
    }

    @Override
    void progressInto(CompanionFacts facts, boolean fallback, List<Milestone> all, List<Integer> signature) {
        Tier level = CompanionMilestones.effective(tier, fallback);
        signature.add(materialCount(facts, level));
        if (level == Tier.IRON) signature.add(facts.carried(Items.RAW_IRON));
    }

    @Override
    public boolean dependsOn(Item output, CompanionFacts facts, boolean fallback) {
        return output == CompanionMilestones.effective(tier, fallback).material;
    }

    @Override
    public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
        return List.of(CompanionMilestones.obtain(CompanionMilestones.effective(tier, fallback).material, need(facts, fallback, all, true)));
    }

    @Override
    boolean coversAll(CompanionFacts facts, List<Milestone> all) {
        return facts.carried(tier.material) >= need(facts, false, all, false);
    }
}
