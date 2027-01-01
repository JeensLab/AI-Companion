package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Scans only loaded chunk sections whose palette contains logs; does not load or generate chunks. */
public final class CompanionLogSearch {
    /** A long goal's wood (the sticks and bench of a pickaxe) is looked for at least this far, whatever the player's own search range. */
    static final int GOAL_RADIUS = 64;

    /** Cells of log sections read so far, by any search: the measure of its work for the tests. */
    static long cellsRead;
    /** Known logs asked about so far by a wood order, the other half of its work. */
    static long logsTested;

    private CompanionLogSearch() { }

    /** The range of the log search: the player's, and for a step of a goal at least {@link #GOAL_RADIUS}; his own orders keep their setting. */
    static int radius(CompanionEntity c) {
        if (c.autonomy.chopHelp.helping()) return CompanionChopHelp.RANGE;
        return c.getOwnerId() != null && CompanionAgenda.running(c.getOwnerId()) ? Math.max(c.getSearchRadius(), GOAL_RADIUS) : c.getSearchRadius();
    }

    /**
     * A look for one log within {@link #GOAL_RADIUS}, a little each tick, for a walk: no list and no sorting, and the first that will do ends
     * it. Chunks are taken from near to far. A tick passes over {@link #CHUNKS} of them at the most and reads one section with logs in its
     * palette. Loaded chunks only.
     */
    static final class Glance {
        private static final int CHUNKS = 8;
        /** Every chunk a look can touch, as steps from the middle one, the nearest first. */
        private static final int[][] NEAR_FIRST = nearFirst((GOAL_RADIUS >> 4) + 1);
        private BlockPos from;
        private int chunkIndex, sectionIndex;

        private static int[][] nearFirst(int reach) {
            List<int[]> steps = new ArrayList<>();
            for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) steps.add(new int[]{x, z});
            steps.sort(Comparator.comparingInt(step -> step[0] * step[0] + step[1] * step[1]));
            return steps.toArray(int[][]::new);
        }

        /** A new walk: nothing is left of the look made on the last one. */
        void reset() { from = null; }

        BlockPos look(ServerLevel level, BlockPos origin, net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> tag, java.util.function.Predicate<BlockPos> wanted) {
            if (from == null) { from = origin.immutable(); chunkIndex = sectionIndex = 0; }
            int west = (from.getX() - GOAL_RADIUS) >> 4, east = (from.getX() + GOAL_RADIUS) >> 4;
            int north = (from.getZ() - GOAL_RADIUS) >> 4, south = (from.getZ() + GOAL_RADIUS) >> 4;
            int minY = Math.max(level.getMinBuildHeight(), from.getY() - 16), maxY = Math.min(level.getMaxBuildHeight() - 1, from.getY() + 48);
            int lowest = level.getSectionIndex(minY), highest = level.getSectionIndex(maxY);
            var pos = new BlockPos.MutableBlockPos();
            for (int passed = 0; passed < CHUNKS && chunkIndex < NEAR_FIRST.length; chunkIndex++, sectionIndex = 0) {
                int cx = (from.getX() >> 4) + NEAR_FIRST[chunkIndex][0], cz = (from.getZ() >> 4) + NEAR_FIRST[chunkIndex][1];
                if (cx < west || cx > east || cz < north || cz > south) continue;
                passed++;
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int index = Math.max(lowest, sectionIndex); index <= highest; index++) {
                    var section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(tag))) continue;
                    int bottom = level.getSectionYFromSectionIndex(index) << 4;
                    for (int y = Math.max(bottom, minY); y <= Math.min(bottom + 15, maxY); y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                        if (!section.getBlockState(x, y & 15, z).is(tag)) continue;
                        pos.set((cx << 4) + x, y, (cz << 4) + z);
                        long dx = pos.getX() - from.getX(), dz = pos.getZ() - from.getZ();
                        if (dx * dx + dz * dz > (long) GOAL_RADIUS * GOAL_RADIUS || !wanted.test(pos)) continue;
                        from = null;
                        return pos.immutable();
                    }
                    sectionIndex = index + 1;
                    return null;
                }
            }
            if (chunkIndex >= NEAR_FIRST.length) from = null;
            return null;
        }
    }

    public static List<BlockPos> find(ServerLevel level, BlockPos origin, int radius) { return find(level, origin, radius, BlockTags.LOGS); }

    /** The logs of the tag joined to {@code seed} (diagonals too) within 12 blocks sideways and 24 up or down, at most 512, in the order they were reached: one tree, or one building's wall. A garden's frame and the trees against it are told apart: of the two, the one {@code seed} is in. */
    static java.util.Set<BlockPos> connected(ServerLevel level, BlockPos seed, net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> tag) {
        java.util.Set<BlockPos> found = new java.util.LinkedHashSet<>(), visited = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        queue.add(seed.immutable()); visited.add(seed.immutable());
        while (!queue.isEmpty() && found.size() < 512) {
            BlockPos pos = queue.removeFirst();
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(tag)) continue;
            found.add(pos.immutable());
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos next = pos.offset(dx, dy, dz);
                if (Math.abs(next.getX() - seed.getX()) > 12 || Math.abs(next.getZ() - seed.getZ()) > 12 || Math.abs(next.getY() - seed.getY()) > 24 || !visited.add(next)) continue;
                if (level.hasChunkAt(next) && level.getBlockState(next).is(tag)) queue.addLast(next);
            }
        }
        var frame = CompanionBuildings.gardenFrame(level, found);
        if (frame.contains(seed)) found.retainAll(frame);
        else if (!frame.isEmpty()) {
            found.removeAll(frame);
            found.retainAll(joined(found, seed));
        }
        return found;
    }

    /** Those of {@code logs} still joined to {@code seed}: a garden taken out, it must not leave a tree and a wall across it as one. */
    private static java.util.Set<BlockPos> joined(java.util.Set<BlockPos> logs, BlockPos seed) {
        java.util.Set<BlockPos> part = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        if (logs.contains(seed)) { part.add(seed); queue.add(seed); }
        while (!queue.isEmpty()) {
            BlockPos pos = queue.removeFirst();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos next = pos.offset(dx, dy, dz);
                if (logs.contains(next) && part.add(next)) queue.add(next);
            }
        }
        return part;
    }

    /** Only blocks of the tag: a named species, or all logs. */
    public static List<BlockPos> find(ServerLevel level, BlockPos origin, int radius, net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> tag) {
        List<BlockPos> found = new ArrayList<>();
        int limit = Math.max(16, Math.min(CompanionEntity.MAX_SEARCH_RADIUS, radius));
        int minY = Math.max(level.getMinBuildHeight(), origin.getY() - 16);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, origin.getY() + 48);
        for (int cx = (origin.getX() - limit) >> 4; cx <= (origin.getX() + limit) >> 4; cx++) {
            for (int cz = (origin.getZ() - limit) >> 4; cz <= (origin.getZ() + limit) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int sectionIndex = level.getSectionIndex(minY); sectionIndex <= level.getSectionIndex(maxY); sectionIndex++) {
                    var section = chunk.getSection(sectionIndex);
                    if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(tag))) continue;
                    int bottom = level.getSectionYFromSectionIndex(sectionIndex) << 4;
                    cellsRead += (Math.min(bottom + 15, maxY) - Math.max(bottom, minY) + 1) * 256;
                    for (int y = Math.max(bottom, minY); y <= Math.min(bottom + 15, maxY); y++) {
                        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                            int worldX = (cx << 4) + x, worldZ = (cz << 4) + z;
                            long dx = worldX - origin.getX(), dz = worldZ - origin.getZ();
                            if (dx * dx + dz * dz > (long) limit * limit) continue;
                            if (section.getBlockState(x, y & 15, z).is(tag)) found.add(new BlockPos(worldX, y, worldZ));
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin) + Math.max(0, pos.getY() - origin.getY()) * 4));
        return found;
    }
}
