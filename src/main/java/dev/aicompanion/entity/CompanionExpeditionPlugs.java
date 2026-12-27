package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The block of his own that shuts his way up: a walk over the cells he can stand in, taking his plugs (blocks he laid to close a cave, a bench) as
 * open, to a cell of the way up; the first plug on that walk is the one to take out, and the cells up to it are the way to it. A walk with no plug
 * is taken before any with one, however long, then the one through the fewest: behind a plug of his may be lava, water or a cave.
 */
final class CompanionExpeditionPlugs {
    /** The cells to walk to the stand of the first plug (all of the way when none shuts it: {@code cell} is then null), and the plug cell to take out from that stand. */
    record Way(List<BlockPos> walk, BlockPos cell) { }

    private static final int BUDGET = 40000, MAX_BRIDGE = 12;

    private CompanionExpeditionPlugs() { }

    /** The walk with the fewest plugs from {@code from} to within a block of {@code goal} cut short at the first plug on it, or null when there is no walk. */
    static Way way(ServerLevel level, CompanionMineSite mine, BlockPos from, BlockPos goal) { return way(level, mine, from, goal, false); }

    /** {@link #way} over cells with no floor under them as well (a pit, a shaft of his own): the floor is laid as he goes. Null when more than a dozen floors would be laid. */
    static Way bridge(ServerLevel level, CompanionMineSite mine, BlockPos from, BlockPos goal) { return way(level, mine, from, goal, true); }

    private static Way way(ServerLevel level, CompanionMineSite mine, BlockPos from, BlockPos goal, boolean bridging) {
        Map<BlockPos, BlockPos> before = new HashMap<>();
        // Steps to take, each a cell and the one it is stepped to from: those of as few plugs as the walk so far, and those through one more.
        ArrayDeque<BlockPos[]> queue = new ArrayDeque<>(), throughPlug = new ArrayDeque<>();
        BlockPos start = from.immutable();
        queue.add(new BlockPos[]{start, start});
        BlockPos end = null;
        while (before.size() < BUDGET) {
            if (queue.isEmpty()) {
                if (throughPlug.isEmpty()) break;
                ArrayDeque<BlockPos[]> spent = queue;
                queue = throughPlug;
                throughPlug = spent;
            }
            BlockPos[] step = queue.poll();
            BlockPos at = step[0];
            if (before.putIfAbsent(at, step[1]) != null) continue;
            if (at.distManhattan(goal) <= 1) { end = at; break; }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int rise = 1; rise >= -1; rise--) {
                    BlockPos next = at.relative(side).above(rise);
                    BlockPos head = headroom(at, next);
                    if (!standable(level, mine, next, head, bridging)) continue;
                    if (!before.containsKey(next)) {
                        boolean shut = head != null && plugged(level, mine, head) || plugged(level, mine, next.above()) || plugged(level, mine, next);
                        (shut ? throughPlug : queue).add(new BlockPos[]{next, at});
                    }
                    break;
                }
            }
        }
        if (end == null) return null;
        List<BlockPos> walk = new ArrayList<>();
        for (BlockPos at = end; !at.equals(start); at = before.get(at)) walk.add(at);
        walk.add(start);
        Collections.reverse(walk);
        if (bridging && walk.stream().filter(at -> !firm(level, at.below())).count() > MAX_BRIDGE) return null;
        for (int i = 0; i < walk.size(); i++) {
            BlockPos at = walk.get(i);
            BlockPos head = i == 0 ? null : headroom(walk.get(i - 1), at);
            // The upper plug is the one in sight on a step down: it hides the lower one from where he stands, and is taken out first.
            for (BlockPos cell : new BlockPos[]{head, at.above(), at}) {
                if (cell != null && plugged(level, mine, cell)) {
                    List<BlockPos> toStand = List.copyOf(walk.subList(0, Math.max(1, i)));
                    return new Way(toStand, cell);
                }
            }
        }
        // The search ends beside the goal, so the goal's own cells are not on the walk: a block of his in the cell he steps into, or over it, is the plug he stands before.
        for (BlockPos cell : new BlockPos[]{headroom(walk.get(walk.size() - 1), goal), goal.above(), goal}) {
            if (cell != null && plugged(level, mine, cell)) return new Way(List.copyOf(walk), cell);
        }
        return new Way(List.copyOf(walk), null);
    }

    /** Water or lava against the first plug of the way, or against the other half of it. */
    static boolean wet(ServerLevel level, CompanionMineSite mine, Way way) {
        if (way.cell() == null) return false;
        for (BlockPos cell : new BlockPos[]{way.cell().below(), way.cell(), way.cell().above()}) {
            if (plugged(level, mine, cell) && CompanionExpeditionDig.holdsLiquid(level, cell)) return true;
        }
        return false;
    }

    /** A cell of the way that a block of his own (a seal, a temporary block) or a fall of gravel or sand shuts. */
    private static boolean plugged(ServerLevel level, CompanionMineSite mine, BlockPos cell) {
        if (CompanionShaftPlan.open(level, cell)) return false;
        return mine.seals().contains(cell) || mine.temporary().contains(cell) || level.getBlockState(cell).getBlock() instanceof FallingBlock;
    }

    /** The cell a step between two levels takes beyond the body in either of them: over his head as he steps up, over the lower cell's body as he steps down; null on the level. */
    private static BlockPos headroom(BlockPos from, BlockPos to) {
        if (to.getY() == from.getY()) return null;
        return to.getY() > from.getY() ? from.above(2) : to.above(2);
    }

    /** Room for his body over a firm floor, plugs counting as room; {@code headroom}: see {@link #headroom(BlockPos, BlockPos)}. */
    private static boolean standable(ServerLevel level, CompanionMineSite mine, BlockPos at, BlockPos headroom, boolean bridging) {
        if (!level.hasChunkAt(at) || !level.hasChunkAt(at.below())) return false;
        if (!roomIn(level, mine, at) || !roomIn(level, mine, at.above()) || headroom != null && !roomIn(level, mine, headroom)) return false;
        if (firm(level, at.below())) return true;
        BlockState state = level.getBlockState(at.below());
        return bridging && state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    private static boolean firm(ServerLevel level, BlockPos floor) {
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    private static boolean roomIn(ServerLevel level, CompanionMineSite mine, BlockPos cell) {
        return CompanionShaftPlan.open(level, cell) || mine.seals().contains(cell) || mine.temporary().contains(cell);
    }
}
