package dev.aicompanion.entity;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * One look for air (CompanionBreath's swim, CompanionArrival by a diving player): the cells a body passes and the ones it can breathe
 * in, and the nearest way to one. Each block is read once a look and cells are plain longs: a flooded cavern of twelve thousand cells
 * took eight milliseconds of the server thread when every neighbour was asked anew (ticket 456).
 */
final class CompanionAirSearch {
    /** No column is followed up farther than any breath reaches (as CompanionSwimming.waterOverhead). */
    private static final int COLUMN = 32;
    /** What one block is to a swimmer. OPEN: no block, no lava, no column that drags down. HOT: lava or magma. */
    private static final int KNOWN = 1, OPEN = 2, WATER = 4, BUBBLES = 8, SOLID = 16, HOT = 32;
    private static final Direction[] SIDES = Direction.values();
    private final ServerLevel level;
    private final Long2ByteOpenHashMap blocks = new Long2ByteOpenHashMap();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private LevelChunk chunk;

    CompanionAirSearch(ServerLevel level) { this.level = level; }

    private int at(long cell) {
        int known = blocks.get(cell);
        if (known == 0) {
            known = judge(cursor.set(cell));
            blocks.put(cell, (byte) known);
        }
        return known;
    }

    private int judge(BlockPos p) {
        int x = p.getX() >> 4, z = p.getZ() >> 4;
        if (chunk == null || chunk.getPos().x != x || chunk.getPos().z != z) chunk = level.getChunkSource().getChunkNow(x, z);
        // A chunk not loaded is a wall.
        if (chunk == null) return KNOWN;
        BlockState state = chunk.getBlockState(p);
        if (state.isAir()) return KNOWN | OPEN;
        if (state.is(Blocks.WATER)) return KNOWN | OPEN | WATER;
        var fluid = state.getFluidState();
        int water = fluid.is(FluidTags.WATER) ? WATER : 0;
        if (state.is(Blocks.BUBBLE_COLUMN)) return KNOWN | water | (state.getValue(BubbleColumnBlock.DRAG_DOWN) ? 0 : OPEN | BUBBLES);
        boolean solid = !state.getCollisionShape(level, p).isEmpty(), lava = fluid.is(FluidTags.LAVA);
        return KNOWN | water | (solid ? SOLID : lava ? 0 : OPEN) | (lava || state.is(Blocks.MAGMA_BLOCK) ? HOT : 0);
    }

    private static long up(long cell) { return BlockPos.offset(cell, Direction.UP); }

    /** He fits in a cell if it and the cell over it are open. */
    private boolean fits(long cell) { return (at(cell) & OPEN) != 0 && (at(up(cell)) & OPEN) != 0; }

    boolean fits(BlockPos p) { return fits(p.asLong()); }

    /** His eyes, 1.62 over his feet, are out of the water, or in a column of bubbles, where nobody drowns. */
    private boolean eyesOut(long cell) {
        int eyes = at(up(cell));
        if ((eyes & BUBBLES) != 0 || (eyes & WATER) == 0) return true;
        // With water over it too the block of the eyes is full to the top; else flowing water may stand under them.
        if ((at(up(up(cell))) & WATER) != 0) return false;
        cursor.set(up(cell));
        return level.getFluidState(cursor).getHeight(level, cursor) <= .62F;
    }

    /** He stays there: in water or on something, and no lava or magma under him. Air over a drop is no place to swim to. */
    private boolean rests(long cell) {
        int below = at(BlockPos.offset(cell, Direction.DOWN));
        return (below & HOT) == 0 && ((at(cell) & WATER) != 0 || (below & SOLID) != 0);
    }

    private boolean breathing(long cell) { return eyesOut(cell) && fits(cell) && rests(cell); }

    /** A cell to breathe in. */
    boolean breathing(BlockPos p) { return breathing(p.asLong()); }

    /**
     * The shortest way from {@code start} to a cell to breathe in that {@code goal} takes, {@code start} first, within {@code radius}
     * across and {@code down} and {@code up} in height; empty if none. From the top of that box a column of water is followed on to its
     * surface, its length counted: open water a few cells aside and far up is a way too.
     */
    List<BlockPos> way(BlockPos start, int radius, int down, int up, int visited, Predicate<BlockPos> goal) {
        return way(List.of(start), radius, down, up, visited, goal);
    }

    /** As above from any of {@code starts} (the box is round the first of them). */
    List<BlockPos> way(List<BlockPos> starts, int radius, int down, int up, int visited, Predicate<BlockPos> goal) {
        if (starts.isEmpty()) return List.of();
        BlockPos start = starts.getFirst();
        Long2LongOpenHashMap from = new Long2LongOpenHashMap();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        for (BlockPos p : starts) { from.put(p.asLong(), p.asLong()); queue.enqueue(p.asLong()); }
        long best = start.asLong(), top = best;
        int cost = Integer.MAX_VALUE;
        for (int steps = 0; !queue.isEmpty() && steps < cost && from.size() < visited; steps++) {
            for (int left = queue.size(); left > 0; left--) {
                long p = queue.dequeueLong();
                if (breathing(p) && goal.test(BlockPos.of(p))) return path(from, p, p);
                // Mid-air (or over magma) nobody goes on from: he cannot climb the air.
                if (from.get(p) != p && !rests(p)) continue;
                int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
                if (y == start.getY() + up) {
                    long q = up(p);
                    for (int height = 1; height <= COLUMN && steps + height < cost && fits(q) && (at(BlockPos.offset(q, Direction.DOWN)) & WATER) != 0; height++, q = up(q)) {
                        if (!breathing(q) || !goal.test(BlockPos.of(q))) continue;
                        best = p; top = q; cost = steps + height;
                        break;
                    }
                }
                for (Direction d : SIDES) {
                    if (Math.abs(x + d.getStepX() - start.getX()) > radius || Math.abs(z + d.getStepZ() - start.getZ()) > radius
                            || y + d.getStepY() < start.getY() - down || y + d.getStepY() > start.getY() + up) continue;
                    long next = BlockPos.offset(p, d);
                    if (from.containsKey(next) || !fits(next)) continue;
                    from.put(next, p);
                    queue.enqueue(next);
                }
            }
        }
        return cost == Integer.MAX_VALUE ? List.of() : path(from, best, top);
    }

    /** The cells from the start it grew from to {@code end}, then up the column to {@code top}. */
    private static List<BlockPos> path(Long2LongOpenHashMap from, long end, long top) {
        List<BlockPos> way = new ArrayList<>();
        long step = end;
        for (; from.get(step) != step; step = from.get(step)) way.add(BlockPos.of(step));
        way.add(BlockPos.of(step));
        Collections.reverse(way);
        BlockPos last = BlockPos.of(end);
        for (int y = last.getY() + 1; y <= BlockPos.getY(top); y++) way.add(last.atY(y));
        return way;
    }
}
