package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** How long the pickup of {@link CompanionLoot} has waited for nothing, and which drops have had their turn (issue 194). */
final class CompanionLootPatience {
    /** The wait with nothing taken and no way made to the drops before he gives some up. */
    static final int BARREN_LIMIT = 20 * 120;
    int barren;
    /** The last tick he led the player somewhere ({@link CompanionLootRubble#leftWhileLeading}); 0 for never. */
    long ledAt;
    /**
     * The nearest he has been to the nearest waited drop since the last one taken, and the cells broken on the way: each can be bettered
     * only once, so walking off and back or changing drops is no progress.
     */
    private double closest = Double.MAX_VALUE;
    private final Set<BlockPos> broken = new HashSet<>();
    /** Drops the chase has stalled on at least once; its count of tries starts over after a walk or a drift, this does not. */
    private final Set<UUID> tried = new HashSet<>();
    /** Drops still untried when a wait ran out: they are left one more wait, and go with the next one whatever they are. */
    private final Set<UUID> spared = new HashSet<>();

    /** A second of the wait with the nearest waited drop this far off; true when it has run out. */
    boolean runsOut(double near) {
        boolean nearer = closest != Double.MAX_VALUE && near < closest - 1;
        if (nearer || closest == Double.MAX_VALUE) closest = near;
        if (nearer) barren = 0;
        if (nearer || (barren += 20) < BARREN_LIMIT) return false;
        restart();
        return true;
    }
    /** The wait starts over. */
    void restart() { barren = 0; closest = Double.MAX_VALUE; broken.clear(); }
    /** Something taken: the wait starts over, and the untried get their full turn again. */
    void took() { restart(); spared.clear(); }
    /** A cell broken on a way: the same cell broken again is no progress. */
    void broke(BlockPos cell) { if (broken.add(cell.immutable())) barren = 0; }
    /**
     * A drop still sinking or coming up in deep water: not yet a failed try, whether a way to it is found or not. At the surface it
     * only bobs with air over it, and one pressed under a block does not move: both are waited for no longer than before.
     */
    static boolean underway(ItemEntity item) {
        return item.isInWater() && Math.abs(item.getY() - item.yo) > .001 && item.level().getFluidState(item.blockPosition().above()).is(FluidTags.WATER);
    }
    void tried(UUID id) { tried.add(id); }
    boolean wasTried(UUID id) { return tried.contains(id); }
    /** Whether the drop goes when the wait runs out: out of reach, stalled on, or passed over by the wait before. */
    boolean givesUp(UUID id, boolean unreachable) { return unreachable || tried.contains(id) || !spared.add(id); }
    /** The drop starts anew. */
    void forget(UUID id) { tried.remove(id); spared.remove(id); }
    void clear() { restart(); tried.clear(); spared.clear(); }
    /** The wait and whose turn has been: a reload starts neither over. Absent in older saves: nothing. */
    void save(CompoundTag tag) {
        tag.putInt("LootBarren", barren);
        tag.put("LootTried", saved(tried));
        tag.put("LootSpared", saved(spared));
    }
    void load(CompoundTag tag) {
        barren = tag.getInt("LootBarren");
        for (Tag id : tag.getList("LootTried", Tag.TAG_INT_ARRAY)) tried.add(NbtUtils.loadUUID(id));
        for (Tag id : tag.getList("LootSpared", Tag.TAG_INT_ARRAY)) spared.add(NbtUtils.loadUUID(id));
    }
    private static ListTag saved(Set<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) list.add(NbtUtils.createUUID(id));
        return list;
    }
}
