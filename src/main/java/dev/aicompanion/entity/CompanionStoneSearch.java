package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.function.Predicate;

/** Incremental loaded-section search. Keeps exposed targets spread across the search area. */
final class CompanionStoneSearch {
    private final BlockPos origin;
    private final int radius;
    private final int minY;
    private final int maxY;
    private final Deque<CompanionSectionScan.Section> pending = new ArrayDeque<>();
    /** The floors of his own stairs: the face kept for a cell is not one of them, or a wall beside it would be lost. */
    private final Set<BlockPos> kept;
    private final Map<BlockPos, BlockPos> samples = new LinkedHashMap<>();

    /** A face under water that is dived for (CompanionDiveDig), and those of the samples that are such. */
    private final Predicate<BlockPos> under;
    private final Set<BlockPos> wet = new HashSet<>();

    CompanionStoneSearch(ServerLevel level, BlockPos origin, int radius, Set<BlockPos> kept, Predicate<BlockPos> under) {
        this.kept = kept; this.under = under;
        this.origin = origin.immutable(); this.radius = Math.clamp(radius, 16, CompanionEntity.MAX_SEARCH_RADIUS);
        minY = Math.max(level.getMinBuildHeight(), origin.getY() - 24);
        maxY = Math.min(level.getMaxBuildHeight() - 1, origin.getY() + 32);
        pending.addAll(CompanionSectionScan.nearestFirst(level, origin, radius, minY, maxY, CompanionWork::isStone));
    }

    boolean scan(ServerLevel level) {
        for (int budget = 0; budget < 4 && !pending.isEmpty(); budget++) {
            CompanionSectionScan.Section next = pending.removeFirst();
            CompanionSectionScan.forEachBlock(level, next, minY, maxY, CompanionWork::isStone, (pos, state) -> {
                long dx = pos.getX() - origin.getX(), dz = pos.getZ() - origin.getZ();
                if (dx * dx + dz * dz > (long)radius * radius) return;
                boolean dry = exposed(level, pos);
                if (!dry && !under.test(pos) || kept.contains(pos)) return;
                // One starting face per 3x3x3 cell prevents an inaccessible cave nearby from
                // crowding every reachable cliff out of the result. New faces are added after mining.
                BlockPos cell = new BlockPos(Math.floorDiv(pos.getX(), 3), Math.floorDiv(pos.getY(), 3), Math.floorDiv(pos.getZ(), 3));
                BlockPos old = samples.get(cell);
                boolean oldWet = old != null && wet.contains(old);
                if (old == null || (oldWet == !dry ? pos.distSqr(origin) < old.distSqr(origin) : dry)) {
                    samples.put(cell, pos);
                    if (!dry) wet.add(pos);
                }
            });
        }
        return pending.isEmpty();
    }

    List<BlockPos> results() {
        return samples.values().stream().sorted(Comparator.comparingDouble(pos -> pos.distSqr(origin))).limit(4096).toList();
    }

    private static boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (side == Direction.DOWN) continue;
            BlockPos adjacent = pos.relative(side);
            if (level.hasChunkAt(adjacent) && level.getFluidState(adjacent).isEmpty() && level.getBlockState(adjacent).getCollisionShape(level, adjacent).isEmpty()) return true;
        }
        return false;
    }
}
