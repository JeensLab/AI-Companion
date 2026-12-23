package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Back to his way up from where a crowd he cannot take has come on him off it ({@link CompanionExpeditionRetreat}): a real way on foot, not the straight push of a wounded man, which a
 * wall between him and the stairs stops. One search when the retreat begins and one more each time a fight or a fuse has led him off it, {@link #SEARCHES} in all; where he gets nowhere on it
 * the way is given up, as a search from the same place finds the same one.
 */
final class CompanionExpeditionWayBack {
    enum Result { WALKING, THERE, NONE }

    private static final int SEARCHES = 4, IDLE_TICKS = 30, TURN_LOST = 5;
    private static final double SPEED = 1.3, THERE_SQR = 1.5;

    private final CompanionWork w;
    private final CompanionEntity owner;
    private Path path;
    /** The fewest cells left of the way so far; his tick count when it last grew less, and at the last turn. */
    private int fewest, gainedAt, turnAt, searches;
    /** Ticks waited in the air for the ground to search from. */
    private int inAir;

    CompanionExpeditionWayBack(CompanionWork w) {
        this.w = w;
        this.owner = w.owner;
    }

    void reset() {
        path = null;
        searches = inAir = 0;
    }

    /** The cells left of the way, or -1 when he is not on it: what he gains on it is counted by them, as round a corner the straight distance grows (CompanionExpeditionFight.gettingAway). */
    int left() { return path == null ? -1 : path.getNodeCount() - path.getNextNodeIndex(); }

    /** Looks for the way on foot to the nearest cell of {@code way}; false when there is none, or the foes who stand between him and it are themselves too many for him. */
    private boolean seek(List<BlockPos> way) {
        path = null;
        if (++searches > SEARCHES) return false;
        // A path still walked to one of these cells would be the answer, wherever the fight has led him since.
        owner.getNavigation().stop();
        BlockPos here = owner.blockPosition();
        Set<BlockPos> cells = new HashSet<>();
        for (BlockPos cell : way) if (cell.distSqr(here) < CompanionExpeditionRetreat.FLEE_REACH * CompanionExpeditionRetreat.FLEE_REACH) cells.add(cell);
        Path found = cells.isEmpty() ? null : ((CompanionNavigation) owner.getNavigation()).search(cells, 0, (float) CompanionExpeditionRetreat.FLEE_REACH, true);
        if (found == null || !found.canReach() || owner.combat.danger.cutOff(Vec3.atBottomCenterOf(found.getTarget()))) return false;
        path = found;
        fewest = Integer.MAX_VALUE;
        gainedAt = owner.tickCount;
        inAir = 0;
        w.expedition.fight.wayAnew();
        return true;
    }

    /** Whether such a way is there at all; nothing is walked. */
    boolean leads(List<BlockPos> way) {
        boolean found = seek(way);
        reset();
        return found;
    }

    Result tick(List<BlockPos> way) {
        if (path != null) {
            BlockPos end = path.getEndNode().asBlockPos();
            if (owner.distanceToSqr(end.getX() + .5, end.getY(), end.getZ() + .5) < THERE_SQR) {
                owner.getNavigation().stop();
                path = null;
                return Result.THERE;
            }
            if (left() < fewest) { fewest = left(); gainedAt = owner.tickCount; }
        }
        boolean lost = path == null || owner.tickCount - turnAt > TURN_LOST;
        turnAt = owner.tickCount;
        if (lost) {
            // Thrown up by a blow he has no cell to search from: that is no evidence of no way.
            if (!owner.onGround() && !owner.isInWater() && ++inAir < IDLE_TICKS) { path = null; return Result.WALKING; }
            if (!seek(way)) return Result.NONE;
        } else if (owner.tickCount - gainedAt > IDLE_TICKS) return Result.NONE;
        CompanionMiningNavigation.walk(owner, path, SPEED);
        return Result.WALKING;
    }
}
