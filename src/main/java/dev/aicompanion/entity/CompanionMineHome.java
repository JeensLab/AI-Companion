package dev.aicompanion.entity;

import net.minecraft.nbt.CompoundTag;

/**
 * The record of his mine by the home put aside while he digs a temporary one far from it (the owner 05.12) and taken back: kept in {@link
 * CompanionMineSite#home}, moved here out of CompanionMineSite.
 */
final class CompanionMineHome {
    private CompanionMineHome() { }

    /** The mine by the home put aside: there is no record until a temporary one is begun. */
    static void putAside(CompanionMineSite mine) {
        CompoundTag tag = new CompoundTag();
        mine.save(tag);
        mine.home = tag.getCompound(CompanionMineSite.KEY).copy();
        mine.clear();
    }

    /** The record put aside as a mine of its own, to measure by; null with none. */
    static CompanionMineSite aside(CompanionMineSite mine) {
        if (mine.home == null) return null;
        CompoundTag tag = new CompoundTag();
        tag.put(CompanionMineSite.KEY, mine.home.copy());
        CompanionMineSite site = new CompanionMineSite();
        site.load(tag);
        return site;
    }

    /** Back to the mine by the home: the temporary record is dropped, what he holds and remembers apart from the record stays. */
    static void back(CompanionMineSite mine) {
        if (mine.home == null) return;
        CompoundTag tag = new CompoundTag(), kept = mine.home;
        mine.save(tag);
        tag.put(CompanionMineSite.KEY, kept);
        tag.remove(CompanionMineSite.HOME_KEY);
        mine.load(tag);
    }

    /** The record put aside is of no mine by the home any more (a home named since, far from it): it is dropped, the mine he has stays his. */
    static void drop(CompanionMineSite mine) { mine.home = null; }
}
