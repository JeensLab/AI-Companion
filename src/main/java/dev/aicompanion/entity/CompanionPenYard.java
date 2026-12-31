package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The ground inside a pen, cell by cell, and the gate to it; {@code side}: which way out of it the gate opens. A pen of his, or one that
 * stands there already, the player's or a village's, of any shape: that one is known by its gate, with a piece of ground behind it that
 * an animal cannot leave, fenced round for the most part.
 */
record CompanionPenYard(BlockPos gate, Direction side, Set<BlockPos> cells, boolean his) {
    /** So far round the player a ready pen is looked for, and so far up and down. */
    private static final int NEAR = 32, NEAR_Y = 8;
    /** A closet is no pen, nor is a whole estate with a fence round it. */
    private static final int LEAST = 4, MOST = 400;
    /** So many of the nearest gates are looked behind: a search behind one in the open sees MOST cells. */
    private static final int GATES = 8;
    /** An animal goes down no farther than this. */
    private static final int DROP = 3;

    /** His own: four by four behind a ring of fences, by its north-west cell. */
    static CompanionPenYard his(BlockPos base, BlockPos gate, Direction side) {
        Set<BlockPos> cells = new HashSet<>();
        for (int x = 1; x <= CompanionPen.INSIDE; x++) for (int z = 1; z <= CompanionPen.INSIDE; z++) cells.add(base.offset(x, 0, z));
        return new CompanionPenYard(gate, side, cells, true);
    }

    /** The nearest ready pen for these animals (null: any): one where such live already before an empty one, never one of others. {@code his}: the gates of his own. */
    static CompanionPenYard find(ServerLevel level, BlockPos from, CompanionGame.Kind kind, Set<BlockPos> his) {
        CompanionPenYard empty = null;
        for (BlockPos gate : gates(level, from)) {
            if (his.contains(gate)) continue;
            CompanionPenYard yard = behind(level, gate);
            if (yard == null) continue;
            List<Animal> in = yard.animals(level);
            if (in.isEmpty()) { if (empty == null) empty = yard; }
            else if (kind == null || in.stream().anyMatch(animal -> CompanionGame.Kind.of(animal) == kind)) return yard;
        }
        return empty;
    }

    private static List<BlockPos> gates(ServerLevel level, BlockPos from) {
        List<BlockPos> found = new ArrayList<>();
        int bottom = Math.max(from.getY() - NEAR_Y, level.getMinBuildHeight()), top = Math.min(from.getY() + NEAR_Y, level.getMaxBuildHeight() - 1);
        for (int cx = from.getX() - NEAR >> 4; cx <= from.getX() + NEAR >> 4; cx++) for (int cz = from.getZ() - NEAR >> 4; cz <= from.getZ() + NEAR >> 4; cz++) {
            if (!level.hasChunk(cx, cz)) continue;
            var chunk = level.getChunk(cx, cz);
            for (int sy = bottom >> 4; sy <= top >> 4; sy++) {
                // Only the sections whose palette may hold a gate are read block by block.
                var section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
                if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(BlockTags.FENCE_GATES))) continue;
                for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                    BlockPos at = new BlockPos((cx << 4) + x, (sy << 4) + y, (cz << 4) + z);
                    if (at.getY() >= bottom && at.getY() <= top && Math.abs(at.getX() - from.getX()) <= NEAR && Math.abs(at.getZ() - from.getZ()) <= NEAR
                            && section.getBlockState(x, y, z).is(BlockTags.FENCE_GATES)) found.add(at);
                }
            }
        }
        found.sort(Comparator.comparingDouble(gate -> gate.distSqr(from)));
        return found.size() > GATES ? found.subList(0, GATES) : found;
    }

    /** The shut-in ground on one side of the gate, the smaller where both are shut in; null when neither is a pen. */
    private static CompanionPenYard behind(ServerLevel level, BlockPos gate) {
        if (!(level.getBlockState(gate).getBlock() instanceof FenceGateBlock)) return null;
        Direction facing = level.getBlockState(gate).getValue(FenceGateBlock.FACING);
        CompanionPenYard best = null;
        for (Direction inward : new Direction[]{facing, facing.getOpposite()}) {
            Set<BlockPos> cells = shutIn(level, gate, gate.relative(inward));
            if (cells != null && (best == null || cells.size() < best.cells.size())) best = new CompanionPenYard(gate, inward.getOpposite(), cells, false);
        }
        return best;
    }

    /** All the cells an animal can walk to from this one, the gate being shut; null when it can get away, or when what holds it is a house and no fence. */
    private static Set<BlockPos> shutIn(ServerLevel level, BlockPos gate, BlockPos from) {
        if (!level.hasChunkAt(from)) return null;
        BlockPos first = footing(level, from);
        if (first == null) return null;
        Set<BlockPos> cells = new HashSet<>(Set.of(first));
        ArrayDeque<BlockPos> open = new ArrayDeque<>(cells);
        int edge = 0, fences = 0;
        while (!open.isEmpty()) {
            BlockPos cell = open.poll();
            for (Direction way : Direction.Plane.HORIZONTAL) {
                BlockPos next = cell.relative(way);
                if (next.getX() == gate.getX() && next.getZ() == gate.getZ()) continue;
                if (!level.hasChunkAt(next)) return null;
                BlockPos foot;
                if (free(level, next)) {
                    foot = footing(level, next);
                    if (foot == null) return null;
                } else if (height(level, next) <= 1 && free(level, next.above()) && free(level, cell.above())) foot = next.above();
                else {
                    BlockState held = level.getBlockState(next);
                    edge++;
                    if (held.is(BlockTags.FENCES) || held.is(BlockTags.WALLS) || held.is(BlockTags.FENCE_GATES)) fences++;
                    continue;
                }
                if (!cells.add(foot)) continue;
                if (cells.size() > MOST) return null;
                open.add(foot);
            }
        }
        return cells.size() >= LEAST && fences * 2 >= edge ? cells : null;
    }

    /** Where one that steps into this free cell comes to stand; null when there is no ground near. */
    private static BlockPos footing(ServerLevel level, BlockPos cell) {
        for (int down = 0; down <= DROP; down++, cell = cell.below()) if (!free(level, cell.below())) return cell;
        return null;
    }
    /** Nothing in the cell to stop an animal: air, grass, water, a carpet, an open gate. */
    private static boolean free(ServerLevel level, BlockPos cell) { return height(level, cell) <= .5; }
    private static double height(ServerLevel level, BlockPos cell) {
        var shape = level.getBlockState(cell).getCollisionShape(level, cell);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    /** Somebody at this point is inside; a jump, or a cell dug under the feet, is not out of it. */
    boolean contains(Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        for (int up = -1; up <= 2; up++) if (cells.contains(pos.below(up))) return true;
        return false;
    }

    /** Inside, or on the ring round it. */
    boolean ringed(BlockPos pos) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int up = -1; up <= 2; up++) if (cells.contains(pos.offset(dx, -up, dz))) return true;
        return false;
    }

    /** All that is inside, and more: what it finds is to be asked {@link #contains}. */
    AABB box() {
        AABB box = null;
        for (BlockPos cell : cells) box = box == null ? new AABB(cell) : box.minmax(new AABB(cell));
        return box.expandTowards(0, -1, 0).expandTowards(0, 1.5, 0);
    }

    /** The farm animals inside. */
    List<Animal> animals(ServerLevel level) {
        return level.getEntitiesOfClass(Animal.class, box(), animal -> animal.isAlive() && CompanionGame.Kind.of(animal) != null && contains(animal.position()));
    }
}
