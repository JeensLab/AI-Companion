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

    public Set<BlockPos> cells() { return Collections.unmodifiableSet(cells); }

    /** Past the cap the oldest is forgotten. */
    void add(BlockPos cell) {
        cells.remove(cell);
        if (cells.size() >= MAX) cells.remove(cells.iterator().next());
        cells.add(cell.immutable());
    }

    void remove(BlockPos cell) { cells.remove(cell); }

    void save(CompoundTag mine) {
        if (!cells.isEmpty()) mine.putLongArray(KEY, cells.stream().mapToLong(BlockPos::asLong).toArray());
    }

    /** A save from before the list has none. */
    void load(CompoundTag mine) {
        cells.clear();
        for (long packed : mine.getLongArray(KEY)) if (cells.size() < MAX) cells.add(BlockPos.of(packed));
    }
}
