package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Cave cells he opened and left open (ticket 289), to be plugged when he is by them again. Part of the mine's record
 * ({@link CompanionMineSite}) and saved in it; a new mine keeps them, as the holes are still in the world.
 */
public final class CompanionMineBreaches {
    private static final String KEY = "Breaches";
    private static final int MAX = 32;

    private final Set<BlockPos> cells = new LinkedHashSet<>();

    /**
     * The air of his own mine: the stairs and the way above (by their floors, so stairs the record only keeps the floors of count too),
     * the tunnels old and new, and what a restart or a niche left.
     */
    static Set<BlockPos> own(CompanionMineSite mine) {
        Set<BlockPos> air = CompanionMineSite.mineCells(mine);
        air.addAll(mine.dug());
        for (BlockPos floor : mine.stairFloors()) air.addAll(CompanionShaftPlan.column(floor.above()));
        return air;
    }

    public Set<BlockPos> cells() { return Collections.unmodifiableSet(cells); }

    /** Past the cap the oldest is forgotten. */
    void add(BlockPos cell) {
        cells.remove(cell);
        if (cells.size() >= MAX) cells.remove(cells.iterator().next());
        cells.add(cell.immutable());
    }

    void remove(BlockPos cell) { cells.remove(cell); }

    void clear() { cells.clear(); }

    void save(CompoundTag mine) {
        if (!cells.isEmpty()) mine.putLongArray(KEY, cells.stream().mapToLong(BlockPos::asLong).toArray());
    }

    /** A save from before the list has none. */
    void load(CompoundTag mine) {
        cells.clear();
        for (long packed : mine.getLongArray(KEY)) if (cells.size() < MAX) cells.add(BlockPos.of(packed));
    }
}
