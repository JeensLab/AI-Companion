package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The way out of a lit fuse, over the floor as it is: a breadth-first walk over the cells he can stand on (four neighbours, a rise of one
 * block, a drop of up to three, which hurts nothing; in his mine no drop off his own way, {@link #deeper}) to a dozen steps, that never goes towards a creeper nor past the one he runs from or one that is lit. The cell it ends at is the one the
 * fuse cannot see (a fuse goes out without a line of sight, and a blast does not reach round a corner), then the farthest from the nearest
 * creeper up to the gap beyond which the fuse goes out anyway, then the nearest to walk to. No cell of it is on the brink of a deep fall ({@link #brink}).
 */
final class CompanionFuseEscape {
    /** {@link #brink}: open cells under the feet level past the end before a fall counts; a fall of four or five costs a heart at most. */
    private static final int DEPTH = 12, REPLAN_TICKS = 5, MAX_DROP = 3, BRINK_FALL = 6;
    private static final long NEVER = Long.MIN_VALUE / 2;
    /** How much nearer to a creeper than he is now a cell may be (a corner is rounded on a cell not much farther), and how near to one never. */
    private static final double TOLERANCE = 1, MIN_CLEAR = 1, REACHED = .6, DERAILED = 2.5;
    /** A creeper less than this off him on the plan, right over or under him, has no far side ({@link #past}). */
    private static final double ABREAST = .5;
    private static final Direction[] SIDES = {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};
    private static final int[] LEVELS = {0, 1, -1, -2, -MAX_DROP};

    private final CompanionEntity owner;
    private List<BlockPos> path = List.of();
    private int index;
    private long builtAt = NEVER;
    private boolean holding, clears;

    CompanionFuseEscape(CompanionEntity owner) { this.owner = owner; }

    /** Forgets the way, so the next step builds it afresh. */
    void reset() {
        path = List.of();
        index = 0;
        builtAt = NEVER;
        holding = clears = false;
    }

    BlockPos goal() { return path.isEmpty() ? null : path.get(path.size() - 1); }

    boolean holding() { return holding; }

    /** The way built last ends out of the blast: out of the fuse's sight, or beyond the gap at which the fuse goes out. */
    boolean clears() { return clears; }

    int length() { return path.size() - index; }

    /** Builds the way now, out of this creeper's blast; its length, or -1 where he has none. */
    int plan(ServerLevel level, List<Creeper> threats, Creeper judged, List<BlockPos> way) {
        build(level, threats, judged, way);
        builtAt = level.getGameTime();
        return holding ? 0 : path.isEmpty() ? -1 : path.size();
    }

    /**
     * The point to push him to now: the next cell of the way, built again every few ticks and where he has left it; where he stands when he is
     * out of the fuse's sight already; null when there is no way.
     */
    Vec3 step(ServerLevel level, List<Creeper> threats, Creeper judged, Supplier<List<BlockPos>> way) {
        long now = level.getGameTime();
        if (now - builtAt >= REPLAN_TICKS || derailed() || arrived()) { build(level, threats, judged, way.get()); builtAt = now; }
        if (holding) return owner.position();
        if (path.isEmpty()) return null;
        while (index < path.size() - 1 && reached(path.get(index))) index++;
        return Vec3.atBottomCenterOf(path.get(index));
    }

    private boolean reached(BlockPos cell) {
        Vec3 centre = Vec3.atBottomCenterOf(cell);
        return Math.hypot(owner.getX() - centre.x, owner.getZ() - centre.z) < REACHED && Math.abs(owner.getY() - centre.y) < 1.1;
    }

    private boolean derailed() {
        return !path.isEmpty() && owner.position().distanceTo(Vec3.atBottomCenterOf(path.get(index))) > DERAILED;
    }

    private boolean arrived() { return !path.isEmpty() && index == path.size() - 1 && reached(path.get(index)); }

    private record Score(boolean exposed, double gap, int steps) {
        boolean beats(Score other) {
            if (exposed != other.exposed) return !exposed;
            if (gap != other.gap) return gap > other.gap;
            return steps < other.steps;
        }
    }

    private void build(ServerLevel level, List<Creeper> threats, Creeper judged, List<BlockPos> way) {
        BlockPos start = owner.blockPosition();
        Set<BlockPos> own = new HashSet<>(way);
        // The level he stands at: in a jump his feet are a cell over it, and every cell of a flat floor would be deeper. On the ground it is
        // his own cell, whatever the footing of its centre (a ledge's edge, a slab, water); in the air with no floor found below, his own too.
        BlockPos floor = start;
        // On top of his own column the floor is the one it was raised from: the drop off it is no run deeper (ticket 171).
        if (owner.temporaryPillar.onTop()) floor = owner.temporaryPillar.foot();
        for (int i = 1; i <= MAX_DROP && !owner.onGround(); i++) {
            BlockPos below = start.below(i);
            if (CompanionExpeditionLedge.stands(owner, level, below.getX() + .5, below.getY(), below.getZ() + .5)) { floor = below; break; }
        }
        double[] floors = new double[threats.size()];
        for (int i = 0; i < floors.length; i++) {
            floors[i] = Math.max(MIN_CLEAR, Math.min(owner.position().distanceTo(threats.get(i).position()), CompanionCreeperGuard.SAFE_GAP) - TOLERANCE);
        }
        List<Creeper> sided = threats.stream().filter(creeper -> creeper == judged || CompanionCreeperGuard.lit(creeper)).toList();
        Map<BlockPos, BlockPos> from = new HashMap<>();
        Map<BlockPos, Integer> steps = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        from.put(start, start);
        steps.put(start, 0);
        queue.add(start);
        BlockPos best = start;
        Score bestScore = score(level, start, 0, threats);
        while (!queue.isEmpty()) {
            BlockPos cell = queue.poll();
            int taken = steps.get(cell);
            if (taken == DEPTH) continue;
            for (int i = cell == start ? -1 : 0; i < SIDES.length; i++) {
                BlockPos next = i < 0 ? under(level, start) : move(level, cell, SIDES[i]);
                Vec3 foot = next == null ? null : Vec3.atBottomCenterOf(next);
                // Of two ways as short to a cell, the one through the cell farther from the creepers: the first step of a way to the side
                // need not close on one behind him that the end of it is far from.
                if (next != null && steps.containsKey(next) && steps.get(next) == taken + 1 && nearest(cell, threats) > nearest(from.get(next), threats)) from.put(next, cell);
                if (next == null || steps.containsKey(next) || !keepsOff(foot, threats, floors) || past(owner.position(), foot, sided) || deeper(own, floor, next)) continue;
                from.put(next, cell);
                steps.put(next, taken + 1);
                queue.add(next);
                Score score = score(level, next, taken + 1, threats);
                if (score.beats(bestScore)) { best = next; bestScore = score; }
            }
        }
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos cell = best; !cell.equals(start); cell = from.get(cell)) cells.add(cell);
        Collections.reverse(cells);
        path = List.copyOf(cells);
        index = 0;
        holding = cells.isEmpty() && !bestScore.exposed();
        clears = !bestScore.exposed() || bestScore.gap() >= CompanionCreeperGuard.SAFE_GAP;
    }

    /**
     * On the edge of a hole, with his middle over it, the first step is straight down into it. By the steps to the side alone the way led back
     * on to the edge and in again, a tick each, until the blast (run h2c-s314159 lava: over the open top of his own stairs, dead at full health).
     * Not where something in his own cell holds him (a slab over a room), and not on to a ledge with a deep fall past it on any side.
     */
    private BlockPos under(ServerLevel level, BlockPos start) {
        if (!owner.onGround() || !CompanionShaftPlan.open(level, start) || CompanionExpeditionLedge.stands(owner, level, start.getX() + .5, start.getY(), start.getZ() + .5)) return null;
        for (int down = 1; down <= MAX_DROP; down++) {
            BlockPos to = start.below(down);
            if (!CompanionShaftPlan.open(level, to)) return null;
            if (!CompanionExpeditionLedge.stands(owner, level, to.getX() + .5, to.getY(), to.getZ() + .5)) continue;
            if (CompanionLavaExit.beside(level, to)) return null;
            for (Direction side : SIDES) if (brink(level, to, side)) return null;
            return to;
        }
        return null;
    }

    /**
     * The cell one step to the side that he can stand on: level, a block up, or a drop of up to three with room for the fall. Not one with lava
     * round it: the way ends at a rush, and a rush that stops at a lava edge or slips on it is a death (a mine death, a way through a big cave).
     */
    private BlockPos move(ServerLevel level, BlockPos cell, Direction side) {
        for (int rise : LEVELS) {
            BlockPos to = cell.relative(side).above(rise);
            if (!CompanionExpeditionLedge.stands(owner, level, to.getX() + .5, to.getY(), to.getZ() + .5) || CompanionLavaExit.beside(level, to) || brink(level, to, side)) continue;
            if (rise > 0 && !CompanionShaftPlan.open(level, cell.above(2))) continue;
            boolean room = true;
            for (int y = to.getY() + 2; y <= cell.getY() + 1 && room; y++) room = CompanionShaftPlan.open(level, new BlockPos(to.getX(), y, to.getZ()));
            if (room) return to;
        }
        return null;
    }

    /**
     * Past this cell, the way he runs into it, a fall of {@link #BRINK_FALL} or more, or lava: the rush does not stop on the cell's edge
     * (run void-5 of seed 20261031, series t129a: down a spit a ledge at a time, over its tip and thirty-five blocks into the pit). Any cell of
     * the way, not the end alone: run down ledges, the rush carries him a cell or two past the end (the end alone failed the test 0/4). A corner
     * over such a drop is lost with it; the wall or the blow stays, a fall is worse. Water ends the fall; a column out of the loaded world is
     * taken for a fall.
     */
    private static boolean brink(ServerLevel level, BlockPos to, Direction side) {
        BlockPos beyond = to.relative(side);
        for (int down = 0; down <= BRINK_FALL; down++) {
            BlockPos cell = beyond.below(down);
            if (!level.hasChunkAt(cell) || level.getFluidState(cell).is(FluidTags.LAVA)) return true;
            if (!CompanionShaftPlan.open(level, cell)) return false;
        }
        return true;
    }

    /**
     * On his way in the mine a cell lower than he stands, off that way, is not run to: each run from a fuse that drops him a ledge leads him
     * deeper into the cave, where more creepers are (series t120g 20261031 mobs: six of them, a ledge lower each run, five fuses round him at
     * once). Level and up he goes anywhere; down only along his own stairs. Off the mine (no way) a drop is a way like any other.
     */
    private static boolean deeper(Set<BlockPos> own, BlockPos floor, BlockPos next) { return !own.isEmpty() && next.getY() < floor.getY() && !own.contains(next); }

    private static double nearest(BlockPos cell, List<Creeper> threats) {
        double nearest = Double.MAX_VALUE;
        for (Creeper creeper : threats) nearest = Math.min(nearest, Vec3.atBottomCenterOf(cell).distanceTo(creeper.position()));
        return nearest;
    }

    private static boolean keepsOff(Vec3 point, List<Creeper> threats, double[] floors) {
        for (int i = 0; i < floors.length; i++) if (point.distanceTo(threats.get(i).position()) < floors[i]) return false;
        return true;
    }

    /**
     * The point lies beyond one of these creepers from where he stands, within the gap of its fuse: the way never leads past one. A blow of
     * his throws it that way, a drop there keeps them abreast, and a fall burns its fuse faster (run ta20261031-d2 void-4: he struck one a
     * ledge below him and ran on down the same slope, 18 ticks within two blocks of it, dead at full health). The creepers with a far side
     * are the one the way is built for (the one the guard judges before its fuse, and runs from after: the two must agree, or he would go
     * to fight one with no way out of its blast) and any whose fuse is lit. Another one, seen or not, has none: under his stairs or on a
     * shelf across a gap it would take the stairs from him, and the way keeps off it by the distance as it is.
     */
    private static boolean past(Vec3 from, Vec3 point, List<Creeper> sided) {
        for (Creeper creeper : sided) {
            Vec3 at = creeper.position();
            double dx = at.x - from.x, dz = at.z - from.z;
            if (Math.hypot(dx, dz) >= ABREAST && (point.x - at.x) * dx + (point.z - at.z) * dz > 0 && point.distanceTo(at) < CompanionCreeperGuard.SAFE_GAP) return true;
        }
        return false;
    }

    private Score score(ServerLevel level, BlockPos cell, int steps, List<Creeper> threats) {
        Vec3 foot = Vec3.atBottomCenterOf(cell), eye = foot.add(0, owner.getEyeHeight(), 0);
        double gap = CompanionCreeperGuard.SAFE_GAP;
        boolean exposed = false;
        for (Creeper creeper : threats) {
            double distance = foot.distanceTo(creeper.position());
            gap = Math.min(gap, distance);
            if (distance < CompanionCreeperGuard.SAFE_GAP && !exposed) {
                exposed = level.clip(new ClipContext(creeper.getEyePosition(), eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
            }
        }
        return new Score(exposed, gap, steps);
    }
}
