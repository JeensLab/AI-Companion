package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Edits of the mine record the expedition makes when a move fails: what to refuse, where the tunnels go on from, where the mine starts again. */
public final class CompanionExpeditionRecord {
    /** A tunnel at least this long is worth moving the base to; the last cells stay beyond the new foot, so its first advances are through open cells. */
    private static final int LONG_TUNNEL = 8, KEPT_AHEAD = 2, MAX_RESTARTS = 3, MAX_DROP = 3;
    /** The shore search: how many strokes and steps from where he stands it looks, and how many cells it visits at most. */
    private static final int SHORE_RADIUS = 24, SHORE_BUDGET = 6000;
    /** A house stands no further than this below the mouth of his mine; deeper, a plank roof is a mineshaft's. */
    private static final int HOUSE_BELOW = 16;

    /** Where the tunnels go on from: the way the new base is walked to, and the stairs' direction there. */
    public record Base(Direction direction, List<BlockPos> path) { }

    private CompanionExpeditionRecord() { }

    /** Open sky over the cell, the leaves of trees not counted: a jungle's canopy (leaves and branches) shuts the sky light off the whole surface, and the surface under it is not a pit of the mine. */
    static boolean underSky(LevelReader level, BlockPos pos) {
        // The blocks over the cell are read, not the sky light: the light engine lags behind a block just set (a roof built in a test, a cave-in).
        if (!level.hasChunkAt(pos)) return false;
        BlockPos.MutableBlockPos above = pos.mutable();
        for (int y = pos.getY(); y < level.getMaxBuildHeight(); y++) if (shuts(level, above.setY(y))) return false;
        return true;
    }

    /**
     * Under a roof someone built, not far below where his mine began: home, not down in the mine (a buried record says nothing of the height).
     * Rock, earth and his own plugs are no such roof; a mineshaft's planks lie far deeper.
     */
    static boolean indoors(LevelReader level, BlockPos pos, CompanionMineSite mine) {
        BlockPos top = mine.buried() && mine.origin() != null ? mine.origin() : mine.entrance();
        if (pos.getY() < top.getY() - HOUSE_BELOW || !level.hasChunkAt(pos)) return false;
        BlockPos.MutableBlockPos above = pos.mutable();
        for (int y = pos.getY(); y < level.getMaxBuildHeight(); y++) {
            if (!shuts(level, above.setY(y))) continue;
            BlockState roof = level.getBlockState(above);
            return roof.is(BlockTags.PLANKS) || roof.is(BlockTags.STAIRS) || roof.is(BlockTags.SLABS) || roof.is(BlockTags.WOOL)
                    || roof.is(BlockTags.TRAPDOORS) || roof.getBlock() instanceof net.minecraft.world.level.block.TransparentBlock;
        }
        return false;
    }

    /**
     * {@link #underSky(LevelReader, BlockPos)} for a walk over many cells: the column over each is read once, from the top down to its highest
     * block that shuts the sky ({@code ceilings}, by column), and a cell is under the sky when it is above that block.
     */
    static boolean underSky(LevelReader level, BlockPos pos, java.util.Map<Long, Integer> ceilings) {
        if (!level.hasChunkAt(pos)) return false;
        int ceiling = ceilings.computeIfAbsent(((long) pos.getX() << 32) ^ (pos.getZ() & 0xFFFFFFFFL), column -> {
            BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos(pos.getX(), 0, pos.getZ());
            for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) if (shuts(level, cell.setY(y))) return y;
            return Integer.MIN_VALUE;
        });
        return pos.getY() > ceiling;
    }

    private static boolean shuts(LevelReader level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        boolean tree = state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS);
        // A roof is what a body cannot pass: glass, a slab, a stair, a trapdoor and iron bars shut the sky as well as stone does, though they let the light through.
        return !tree && (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty());
    }

    /** The move under way is refused so that the next order takes another one instead of walking into the same trouble. */
    static void rememberMove(CompanionMineSite mine, Direction tunnel, CompanionExpeditionStep plan, BlockPos stand, Direction dir) {
        if (tunnel != null) mine.refuse(mine.foot(), tunnel);
        else if (plan != null) mine.refuse(plan.from, plan.turn);
        else if (stand != null && dir != null) mine.refuse(stand, dir);
    }

    /**
     * Every tunnel off the foot is done: the base moves along the longest one, up to two cells short of its end, and the tunnels
     * are forgotten. {@code atFoot}: he stands at the foot, not at the end of the last tunnel. Null when no tunnel is long
     * enough, or the new base would be in a cave he fled from or past the record's cap.
     */
    public static Base moveBase(CompanionMineSite mine, boolean atFoot) {
        List<CompanionMineSite.Tunnel> tunnels = mine.tunnels();
        BlockPos foot = mine.foot();
        int best = -1;
        for (int i = 0; i < tunnels.size(); i++) {
            CompanionMineSite.Tunnel t = tunnels.get(i);
            boolean usable = t.length() >= LONG_TUNNEL && !mine.shunned(foot.relative(t.direction(), t.length() - KEPT_AHEAD));
            if (usable && (best < 0 || t.length() > tunnels.get(best).length())) best = i;
        }
        if (best < 0) return null;
        CompanionMineSite.Tunnel longest = tunnels.get(best);
        int last = tunnels.size() - 1, k = longest.length() - KEPT_AHEAD;
        Direction d = longest.direction();
        List<BlockPos> path = new ArrayList<>();
        if (!atFoot) {
            CompanionMineSite.Tunnel end = tunnels.get(last);
            for (int i = end.length(); i >= (best == last ? k : 0); i--) path.add(foot.relative(end.direction(), i));
        }
        if (atFoot || best != last) for (int i = 1; i <= k; i++) path.add(foot.relative(d, i));
        return mine.rebase(k, d) ? new Base(d, path) : null;
    }

    /** A dry cell on the shore of the water he is in, and the side the mine starts again to from it. */
    record Shore(BlockPos cell, Direction side) { }

    /** Water in the cell he stands in: no stairs start from such a cell, since its feet are not open. */
    static boolean inWater(ServerLevel level, BlockPos here) {
        return level.getFluidState(here).is(FluidTags.WATER);
    }

    /**
     * The nearest cell, over the water and the air around him (lava and rock shut), where the mine can start again, or null: he is not in water,
     * the restarts are used up, or no shore is in reach.
     */
    static Shore shore(ServerLevel level, CompanionMineSite mine, BlockPos here) {
        if (!inWater(level, here) || !mine.exists() || mine.restarts() >= MAX_RESTARTS) return null;
        Map<BlockPos, Integer> strokes = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        strokes.put(here.immutable(), 0);
        queue.add(here.immutable());
        while (!queue.isEmpty() && strokes.size() < SHORE_BUDGET) {
            BlockPos at = queue.poll();
            Direction side = sideOf(level, mine, at, MAX_RESTARTS, true);
            if (side != null) return new Shore(at, side);
            int next = strokes.get(at) + 1;
            if (next > SHORE_RADIUS) continue;
            for (Direction step : Direction.values()) {
                BlockPos to = at.relative(step);
                if (strokes.containsKey(to) || !level.hasChunkAt(to) || !swimmable(level, to)) continue;
                strokes.put(to.immutable(), next);
                queue.add(to.immutable());
            }
        }
        return null;
    }

    /** A cell his body passes through: air or water, no lava. */
    private static boolean swimmable(ServerLevel level, BlockPos cell) {
        BlockState state = level.getBlockState(cell);
        return state.getCollisionShape(level, cell).isEmpty() && (state.getFluidState().isEmpty() || state.getFluidState().is(FluidTags.WATER));
    }

    /** The side the mine starts again to from where he stands, or null: restarts are used up, or he is not on firm ground with room to stand. */
    static Direction restartSide(ServerLevel level, CompanionMineSite mine, BlockPos here) {
        Direction side = sideOf(level, mine, here, MAX_RESTARTS, true);
        if (side == null && dev.aicompanion.CompanionDiagnostics.enabled()) {
            StringBuilder sides = new StringBuilder();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                sides.append(d).append('=').append(CompanionShaftPlan.assessStep(level, here, d, mine.seals(), mine.avoid())).append(mine.shunned(here.relative(d).below()) ? "(shunned)" : "").append(mine.refused(here, d) ? "(refused) " : " ");
            }
            dev.aicompanion.CompanionDiagnostics.event("mine", "restart_refused", "here", here.toShortString(), "restarts", mine.restarts(), "floor", level.getBlockState(here.below()), "feet", level.getBlockState(here), "head", level.getBlockState(here.above()), "sides", sides);
        }
        return side;
    }

    /** The side of the last restart, one past the cap, where he stands or after he dug out of a plugged pocket: a fruitless chain stays bounded by it. */
    static Direction digOutSide(ServerLevel level, CompanionMineSite mine, BlockPos here) {
        return sideOf(level, mine, here, MAX_RESTARTS + 1, true);
    }

    /** Whether the cap leaves room for the restart a dig out ends in. */
    static boolean mayDigOut(CompanionMineSite mine) { return mine.exists() && mine.restarts() <= MAX_RESTARTS; }

    private static Direction sideOf(ServerLevel level, CompanionMineSite mine, BlockPos here, int cap, boolean forgiveCaves) {
        BlockPos floor = here.below();
        if (!mine.exists() || mine.restarts() >= cap || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return null;
        if (!CompanionShaftPlan.open(level, here) || !CompanionShaftPlan.open(level, here.above())) return null;
        // A side refused in an earlier try is no side to restart to: the next step would turn off it at once, and the restart would be spent.
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!mine.refused(here, d) && CompanionShaftPlan.assessStep(level, here, d, mine.seals(), mine.avoid()).kind() != CompanionShaftPlan.Kind.BLOCKED) return d;
        }
        if (!forgiveCaves) return null;
        // The caves he fled from may surround him: the restart forgets the ones beside him, so they do not shut a side.
        CompanionShaftPlan.Avoid avoid = mine.avoid();
        CompanionShaftPlan.Avoid ignoringCaves = new CompanionShaftPlan.Avoid(avoid.forbidden(), avoid.refused(), cell -> false);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!mine.refused(here, d) && CompanionShaftPlan.assessStep(level, here, d, mine.seals(), ignoringCaves).kind() != CompanionShaftPlan.Kind.BLOCKED) return d;
        }
        return null;
    }

    /** The index of the cell nearest to {@code here} within {@code cap} (squared), or -1; the first of equally near cells wins. */
    static int nearest(List<BlockPos> cells, BlockPos here, double cap) {
        int nearest = -1;
        double best = cap;
        for (int i = 0; i < cells.size(); i++) {
            double distance = cells.get(i).distSqr(here);
            if (distance < best || nearest < 0 && distance <= best) { nearest = i; best = distance; }
        }
        return nearest;
    }

    /** Under the ground below the entrance on the surface, where the way up is his only one and a stop that comes again calls for a change of way. */
    static boolean deep(ServerLevel level, CompanionMineSite mine, BlockPos here) {
        BlockPos origin = mine.origin();
        return mine.exists() && origin != null && here.getY() < origin.getY() - CompanionMineSite.UNDERGROUND_DEPTH && !underSky(level, here.above());
    }

    /** Under the sky, or as high as the entrance of his mine, which may be under a ledge: the way up for supplies ends there. */
    static boolean up(LevelReader level, CompanionMineSite mine, BlockPos here) {
        return underSky(level, here.above()) || mine.exists() && mine.origin() != null && here.getY() >= mine.origin().getY() - CompanionMineSite.UNDERGROUND_DEPTH;
    }

    /** Under the ground below {@code top}, the mine's entrance on the surface (or its first stand when that is unknown). */
    static boolean belowTop(ServerLevel level, CompanionMineSite mine, BlockPos here, BlockPos top) {
        return mine.exists() && here.getY() < top.getY() - CompanionMineSite.UNDERGROUND_DEPTH && !underSky(level, here.above());
    }

    /** The entrance on the surface is close enough to the pit ({@code far}) for a way to it to be built; from further off the search finds no leg. */
    static boolean originNear(CompanionMineSite mine, int far) {
        BlockPos origin = mine.origin();
        return origin != null && origin.distSqr(mine.entrance()) <= far * far;
    }

    /** The side the stairs start anew to in a change of way, or null: the refusals and restarts are forgotten by then, and a cave he fled from shuts its side here. */
    static Direction cleanSide(ServerLevel level, CompanionMineSite mine, BlockPos here) {
        return sideOf(level, mine, here, MAX_RESTARTS, false);
    }

    /**
     * The side of the entrance on the surface that stairs were not begun to yet, for a mine with no side left under the ground: the
     * mine begins again there, a side that is not refused and whose first step is open, one needing nothing laid first preferred.
     * Of equal sides the one pointing furthest from where his stairs got stuck, as the first step shows nothing of a cave far down;
     * with no such place, or a tie, the compass order.
     * Null when the restarts are used up, the entrance is unknown or unloaded, or every side was tried or is shut.
     */
    public static Direction originSide(ServerLevel level, CompanionMineSite mine) {
        BlockPos origin = mine.origin();
        if (!mine.exists() || origin == null || mine.restarts() >= MAX_RESTARTS || !level.hasChunkAt(origin)) return null;
        // Only the order of the dot products matters, so the sum of the offsets stands for their average.
        int x = 0, z = 0;
        for (BlockPos stuck : mine.deadEnds()) {
            x += stuck.getX() - origin.getX();
            z += stuck.getZ() - origin.getZ();
        }
        Direction best = null;
        boolean bestWhole = false;
        int bestToward = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (mine.originTried(d) || mine.refused(origin, d)) continue;
            CompanionShaftPlan.Kind kind = CompanionShaftPlan.assessStep(level, origin, d, mine.seals(), mine.avoid()).kind();
            if (kind == CompanionShaftPlan.Kind.BLOCKED) continue;
            boolean whole = kind == CompanionShaftPlan.Kind.OK;
            int toward = d.getStepX() * x + d.getStepZ() * z;
            if (best != null && (whole == bestWhole ? toward >= bestToward : bestWhole)) continue;
            best = d;
            bestWhole = whole;
            bestToward = toward;
        }
        return best;
    }

    /**
     * The cell he really stands in: his own, or the first one below it (at most {@code MAX_DROP}) with a firm floor, as mid-jump his feet are in the air above it.
     * A cell that is shut (a fence post of a shaft he broke into stands beside him in it) is no place to stand: the open cell beside it that he is nearest to.
     * On the edge of a ledge, his centre over air and only the body on the block, the cell is the one above the block that holds him.
     */
    static BlockPos standingCell(ServerLevel level, Entity who) {
        BlockPos here = beside(level, who);
        BlockPos ledge = ledgeUnder(level, who, here);
        if (ledge != null) return ledge;
        for (int drop = 0; drop <= MAX_DROP; drop++) {
            BlockPos cell = here.below(drop), floor = cell.below();
            if (level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return cell;
        }
        return here;
    }

    private static BlockPos ledgeUnder(ServerLevel level, Entity who, BlockPos here) {
        BlockPos floor = here.below();
        if (!who.onGround() || level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return null;
        BlockPos on = who.getOnPos(), cell = on.above();
        boolean firm = level.getBlockState(on).isFaceSturdy(level, on, Direction.UP);
        return firm && CompanionShaftPlan.open(level, cell) && CompanionShaftPlan.open(level, cell.above()) ? cell : null;
    }

    private static BlockPos beside(ServerLevel level, Entity who) {
        BlockPos here = who.blockPosition();
        if (CompanionShaftPlan.open(level, here)) return here;
        BlockPos best = here;
        double bestDistance = Double.MAX_VALUE;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos cell = here.relative(d), floor = cell.below();
            if (!CompanionShaftPlan.open(level, cell) || !CompanionShaftPlan.open(level, cell.above()) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
            double distance = Math.pow(cell.getX() + .5 - who.getX(), 2) + Math.pow(cell.getZ() + .5 - who.getZ(), 2);
            if (distance < bestDistance) { best = cell; bestDistance = distance; }
        }
        return best;
    }

    static int nearest(List<BlockPos> route, BlockPos here) {
        int best = -1;
        double bestDistance = CompanionMineSite.NEAR_STAND;
        for (int i = 0; i < route.size(); i++) {
            double distance = route.get(i).distSqr(here);
            if (distance <= bestDistance) { best = i; bestDistance = distance; }
        }
        return best;
    }

    /**
     * Standing in one of the dug tunnels, away from the stairs: the index of {@code route} to go on from, -1 when in none. A tunnel off the foot
     * hangs on the route's last stand. For one left at an older base the route is made to start with the sound walk back along it to that base.
     */
    static int atTunnel(CompanionMineSite mine, ServerLevel level, BlockPos here, List<BlockPos> route) {
        for (CompanionMineSite.Tunnel t : mine.tunnels()) {
            for (int k = 0; k <= t.length(); k++) {
                if (mine.foot().relative(t.direction(), k).distSqr(here) <= CompanionMineSite.NEAR_STAND) return route.size() - 1;
            }
        }
        for (CompanionMineWay.Left one : mine.left) {
            int base = route.indexOf(one.base());
            // With the base cut back to the foot the walk would end the route and turn the way down round: the search brings him to the foot instead.
            if (base < 0 || one.base().equals(mine.foot())) continue;
            List<BlockPos> back = new ArrayList<>();
            for (int k = one.tunnel().length(); k >= 1; k--) back.add(one.base().relative(one.tunnel().direction(), k));
            int at = nearest(back, here);
            if (at < 0) continue;
            back = back.subList(at, back.size());
            if (!back.stream().allMatch(cell -> CompanionMineWay.sound(level, mine, cell, false))) continue;
            route.subList(0, base).clear();
            route.addAll(0, back);
            return 0;
        }
        return -1;
    }
}
