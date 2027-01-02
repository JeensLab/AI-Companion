package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The end of «веди к крепости». A piece of it a few blocks off across the ground is not being at it (ticket 448: a pocket of
 * netherrack eight blocks from its bricks, and no blaze to be seen from there for nine minutes). He goes on till he stands on
 * one of its floors, by the legs of the walk. The floors are those of the pieces the map named; nothing else in them is looked for.
 */
final class CompanionFortressFoot {
    /** Floors are looked for so far round him, and so many of them are tried, this far apart; so long in all. */
    private static final int AROUND = 16, TRIES = 3, APART = 6, PATIENCE = 20 * 120;

    private final CompanionCourse course;
    /** A floor to stand on, and the cell past the pieces beside it, or null when there is none: the way in is from there. */
    private record Spot(BlockPos floor, BlockPos out) { }

    /** The floors still to try, ways in first, then the nearest; null: not looked yet. */
    private List<Spot> floors;
    /** When he began, moved on by the ticks of a fight or of waiting for the player; the height of the floor picked first. */
    private long began;
    /** The last tick of this and the ticks of fights counted by then: a fight's goals outrank the walk, and it is not ticked in one. */
    private long seen, fought;
    private int height;
    /** He has climbed for the first floor of the list. */
    private boolean climbed;

    CompanionFortressFoot(CompanionCourse course) { this.course = course; }

    void reset() { floors = null; climbed = false; }

    boolean going() { return floors != null; }

    /**
     * NEAR: on a floor, or no floor of it is seen here: the walk ends as it always did. WALKING: the tick is taken.
     * FAILED: not its tick (a fight, the player left behind).
     */
    CompanionTravel.Step tick(ServerLevel level, List<BoundingBox> pieces) {
        var owner = course.w.owner;
        if (owner.onGround() && floor(level, pieces, owner.blockPosition())) return CompanionTravel.Step.NEAR;
        // The heading of the walk is told by the line: none is laid yet when the order is given right by the fortress.
        course.line(course.sites.nearest());
        var player = owner.getOwnerPlayer();
        began += Math.min(owner.social.foughtTicks - fought, level.getGameTime() - seen);
        fought = owner.social.foughtTicks;
        seen = level.getGameTime();
        if (owner.social.fightHolds() || player != null && player.level() == level && course.lags(player.getX(), player.getZ(), course.along())) {
            if (!owner.social.fightHolds()) {
                owner.movementIntent(null);
                began++;
            }
            return CompanionTravel.Step.FAILED;
        }
        if (course.waitingSince >= 0) course.waitingSince = -1;
        if (floors == null) {
            floors = floors(level, pieces);
            if (floors.isEmpty()) { floors = null; return CompanionTravel.Step.NEAR; }
            began = level.getGameTime();
            height = floors.getFirst().floor().getY();
            owner.workStatus("Крепость рядом, ищу вход.");
        }
        course.lastAdvance = level.getGameTime();
        var climb = course.sites.climb;
        if (floors.isEmpty() || level.getGameTime() - began > PATIENCE) {
            giveUp();
            return CompanionTravel.Step.WALKING;
        }
        Spot spot = floors.getFirst();
        BlockPos up = goal(level, spot);
        if (climb.on()) {
            boolean there = owner.onGround() && owner.blockPosition().getY() >= spot.floor().getY() && owner.blockPosition().closerThan(up, 2.5);
            if (!there) climb.tick(level);
            if (there || climb.ended()) climb.reset();
            return CompanionTravel.Step.WALKING;
        }
        var step = course.w.route.legs(spot.floor(), .45); // under half a block: his feet are in that cell, not hung over its edge
        if (step != CompanionTravel.Step.WALKING) {
            course.w.route.legsEnd(step == CompanionTravel.Step.NEAR);
            // No way on foot, and the walk digs only at its own height: up as he goes up to a portal, once for a floor.
            if (step == CompanionTravel.Step.NEAR || climbed || !climb.begin(level, up, true)) {
                climbed = false;
                floors.removeFirst();
            } else climbed = true;
        }
        return CompanionTravel.Step.WALKING;
    }

    /** No way in: how far up or down the floor is. Under him it is still the place he was asked to lead to. */
    private void giveUp() {
        course.sites.climb.reset();
        course.w.route.stop();
        int up = height - course.w.owner.blockPosition().getY();
        String again = " Подойдём с другой стороны — скажи «веди " + CompanionSites.Site.FORTRESS.to + "».";
        if (up <= -CompanionSites.LEVEL) course.w.finish(true, "Пришли: крепость рядом, только ниже на " + -up + ", а пути вниз я не нашёл." + again);
        else course.w.finish(false, "Крепость рядом" + (up > 0 ? ", выше на " + up : "") + ", но внутрь отсюда не зайти: ни прохода, ни пути не нашёл." + again);
    }

    /**
     * Where the climb goes. Rock past the way in: up the rock beside it, not under the floor, so that its walls and floor are not
     * dug through; two out, for the steps to wind, and one over the floor, as a cell a block off counts as reached and no rescue
     * would start for the last step. Air or lava there (an open deck), or no way in: the floor itself, as no bridge is laid to a
     * cell with nothing under it (CompanionSpan).
     */
    private static BlockPos goal(ServerLevel level, Spot spot) {
        if (spot.out() == null) return spot.floor();
        BlockPos far = spot.out().offset(spot.out().subtract(spot.floor()));
        return CompanionBridge.missing(level, spot.out()) || CompanionBridge.missing(level, far) ? spot.floor() : far.above();
    }

    /** Feet on a brick of the fortress inside one of its pieces; its roof is the top of the box and not a floor. */
    private static boolean floor(ServerLevel level, List<BoundingBox> pieces, BlockPos feet) {
        return (brick(level.getBlockState(feet.below())) || brick(level.getBlockState(feet)))
                && pieces.stream().anyMatch(box -> box.isInside(feet) && feet.getY() < box.maxY());
    }

    private static boolean brick(BlockState state) {
        return state.is(Blocks.NETHER_BRICKS) || state.is(Blocks.NETHER_BRICK_STAIRS) || state.is(Blocks.NETHER_BRICK_SLAB);
    }

    /** The cell past the pieces beside a floor, rock or air; null when their own blocks or each other close it in. */
    private static BlockPos out(ServerLevel level, List<BoundingBox> pieces, BlockPos floor) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos out = floor.relative(side);
            if (pieces.stream().noneMatch(box -> box.isInside(out)) && !brick(level.getBlockState(out)) && !brick(level.getBlockState(out.above()))) return out;
        }
        return null;
    }

    /** Read once, in loaded ground only. */
    private List<Spot> floors(ServerLevel level, List<BoundingBox> all) {
        BlockPos from = course.w.owner.blockPosition();
        // The pieces that reach into the square looked through, and a block past it for the cell beside a floor.
        List<BoundingBox> pieces = all.stream().filter(box -> box.intersects(from.getX() - AROUND - 1, from.getZ() - AROUND - 1,
                from.getX() + AROUND + 1, from.getZ() + AROUND + 1)).toList();
        List<Spot> found = new ArrayList<>();
        for (BoundingBox box : pieces) {
            for (int x = Math.max(box.minX(), from.getX() - AROUND); x <= Math.min(box.maxX(), from.getX() + AROUND); x++) {
                for (int z = Math.max(box.minZ(), from.getZ() - AROUND); z <= Math.min(box.maxZ(), from.getZ() + AROUND); z++) {
                    if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z)) == null) continue;
                    for (int y = box.minY(); y < box.maxY(); y++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        if (brick(level.getBlockState(pos.below())) && CompanionCourse.stands(level, pos) && !CompanionCourse.lavaNear(level, pos))
                            found.add(new Spot(pos, out(level, pieces, pos)));
                    }
                }
            }
        }
        // A way in first: rock or air beside it past the pieces.
        found.sort(Comparator.comparing((Spot spot) -> spot.out() == null).thenComparingDouble(spot -> spot.floor().distSqr(from)));
        List<Spot> tried = new ArrayList<>();
        for (Spot spot : found) {
            if (tried.size() < TRIES && tried.stream().noneMatch(other -> other.floor().closerThan(spot.floor(), APART))) tried.add(spot);
        }
        return tried;
    }
}
