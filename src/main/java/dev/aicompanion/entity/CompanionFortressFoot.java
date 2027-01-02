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
    /** The floors still to try, the nearest first; null: not looked yet. */
    private List<BlockPos> floors;
    private long began;

    CompanionFortressFoot(CompanionCourse course) { this.course = course; }

    void reset() { floors = null; }

    boolean going() { return floors != null; }

    /**
     * NEAR: on a floor, or no floor of it is seen here: the walk ends as it always did. WALKING: the tick is taken.
     * FAILED: not its tick (a fight, the player left behind).
     */
    CompanionTravel.Step tick(ServerLevel level, List<BoundingBox> pieces) {
        var owner = course.w.owner;
        if (owner.onGround() && floor(level, pieces, owner.blockPosition())) return CompanionTravel.Step.NEAR;
        if (owner.social.fightHolds()) return CompanionTravel.Step.FAILED;
        var player = owner.getOwnerPlayer();
        if (player != null && player.level() == level && course.lags(player.getX(), player.getZ(), course.along())) {
            owner.movementIntent(null);
            return CompanionTravel.Step.FAILED;
        }
        if (course.waitingSince >= 0) course.waitingSince = -1;
        if (floors == null) {
            floors = floors(level, pieces);
            if (floors.isEmpty()) { floors = null; return CompanionTravel.Step.NEAR; }
            began = level.getGameTime();
            owner.workStatus("Крепость рядом, ищу вход.");
        }
        course.lastAdvance = level.getGameTime();
        var climb = course.sites.climb;
        if (floors.isEmpty() || level.getGameTime() - began > PATIENCE) {
            climb.reset();
            course.w.route.stop();
            int up = course.sites.nearest().getY() - owner.blockPosition().getY();
            course.w.finish(false, "Крепость рядом" + (up > 0 ? ", выше на " + up : "") + ", но внутрь отсюда не зайти: ни прохода, ни пути не нашёл."
                    + " Подойдём с другой стороны — скажи «веди " + CompanionSites.Site.FORTRESS.to + "».");
            return CompanionTravel.Step.WALKING;
        }
        BlockPos floor = floors.getFirst();
        if (climb.on()) {
            climb.tick(level);
            if (climb.ended()) next();
            return CompanionTravel.Step.WALKING;
        }
        var step = course.w.route.legs(floor, 1);
        if (step != CompanionTravel.Step.WALKING) {
            course.w.route.legsEnd(step == CompanionTravel.Step.NEAR);
            // No way on foot, and the walk digs only at its own height: up to the floor as he goes up to a portal.
            if (step == CompanionTravel.Step.NEAR || !climb.begin(level, floor, true)) next();
        }
        return CompanionTravel.Step.WALKING;
    }

    private void next() {
        course.sites.climb.reset();
        floors.removeFirst();
    }

    /** Feet on a brick of the fortress inside one of its pieces; its roof is the top of the box and not a floor. */
    private static boolean floor(ServerLevel level, List<BoundingBox> pieces, BlockPos feet) {
        return (brick(level.getBlockState(feet.below())) || brick(level.getBlockState(feet)))
                && pieces.stream().anyMatch(box -> box.isInside(feet) && feet.getY() < box.maxY());
    }

    private static boolean brick(BlockState state) {
        return state.is(Blocks.NETHER_BRICKS) || state.is(Blocks.NETHER_BRICK_STAIRS) || state.is(Blocks.NETHER_BRICK_SLAB);
    }

    private static boolean mouth(ServerLevel level, List<BoundingBox> pieces, BlockPos floor) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos out = floor.relative(side);
            if (pieces.stream().noneMatch(box -> box.isInside(out)) && !brick(level.getBlockState(out)) && !brick(level.getBlockState(out.above()))) return true;
        }
        return false;
    }

    /** Read once, in loaded ground only. */
    private List<BlockPos> floors(ServerLevel level, List<BoundingBox> pieces) {
        BlockPos from = course.w.owner.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (BoundingBox box : pieces) {
            for (int x = Math.max(box.minX(), from.getX() - AROUND); x <= Math.min(box.maxX(), from.getX() + AROUND); x++) {
                for (int z = Math.max(box.minZ(), from.getZ() - AROUND); z <= Math.min(box.maxZ(), from.getZ() + AROUND); z++) {
                    if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z)) == null) continue;
                    for (int y = box.minY(); y < box.maxY(); y++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        if (brick(level.getBlockState(pos.below())) && CompanionCourse.stands(level, pos) && !CompanionCourse.lavaNear(level, pos)) found.add(pos);
                    }
                }
            }
        }
        // A way in first: rock or air beside it past the pieces. Their own walls are not dug through.
        found.sort(Comparator.comparing((BlockPos pos) -> !mouth(level, pieces, pos)).thenComparingDouble(pos -> pos.distSqr(from)));
        List<BlockPos> tried = new ArrayList<>();
        for (BlockPos pos : found) {
            if (tried.size() < TRIES && tried.stream().noneMatch(other -> other.closerThan(pos, APART))) tried.add(pos);
        }
        return tried;
    }
}
