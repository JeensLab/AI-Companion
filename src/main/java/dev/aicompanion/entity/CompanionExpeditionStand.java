package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Where he stands to plug a cave cell: a cell of his own mine from which the cell can be reached and seen. */
final class CompanionExpeditionStand {
    private static final double EYE = 1.62;
    /** From the middle of the cell to where his shoulder touches a wall of it. */
    private static final double[] LEAN = {0, -.2, .2};

    private CompanionExpeditionStand() { }

    /** An open cell of {@code mine} from which the target can be reached and seen; away from a creeper in {@code air} if there is one. Null when there is none yet. */
    static BlockPos standFor(CompanionEntity owner, ServerLevel level, Set<BlockPos> mine, Set<BlockPos> air, BlockPos target) {
        Vec3 creeper = creeperAt(owner, level, air);
        BlockPos best = null;
        double bestKey = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-3, -3, -3), target.offset(3, 3, 3))) {
            if (!mine.contains(p) || !CompanionShaftPlan.open(level, p) || !CompanionShaftPlan.open(level, p.above())) continue;
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
            // The highest block of a step half dug is still in: he cannot go down there yet, however well the target is seen from it.
            if (p.getY() < owner.blockPosition().getY() && !CompanionShaftPlan.open(level, p.above(2))) continue;
            if (spot(level, p, target) == null) continue;
            double key = creeper == null ? owner.distanceToSqr(Vec3.atBottomCenterOf(p)) : -creeper.distanceToSqr(Vec3.atBottomCenterOf(p));
            if (key < bestKey) { best = p.immutable(); bestKey = key; }
        }
        return best;
    }

    /**
     * Where in the open cell {@code p} the middle of the target is in sight: the middle of the cell, else with a shoulder to a wall of it, as a
     * hole at his feet is seen from the far wall only (the line from the middle passes six hundredths of a block into the wall over it). Null: nowhere.
     */
    static Vec3 spot(ServerLevel level, BlockPos p, BlockPos target) {
        for (double dx : LEAN) for (double dz : LEAN) {
            Vec3 at = new Vec3(p.getX() + .5 + dx, p.getY(), p.getZ() + .5 + dz);
            if (CompanionShaftPlan.clearTo(level, at.add(0, EYE, 0), target)) return at;
        }
        return null;
    }

    private static Vec3 creeperAt(CompanionEntity owner, ServerLevel level, Set<BlockPos> air) {
        for (Creeper creeper : level.getEntitiesOfClass(Creeper.class, owner.getBoundingBox().inflate(CompanionCaveSense.WATCH_RADIUS))) {
            if (creeper.isAlive() && air.contains(creeper.blockPosition())) return creeper.position();
        }
        return null;
    }
}
