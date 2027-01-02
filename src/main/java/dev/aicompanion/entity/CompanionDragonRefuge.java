package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Caught in the dragon's breath with no way out of it (the End's entry platform over the void, 02.01: the blow at its edge threw
 * him off): he keeps away from the drop, and with blocks in his bag and «Строить себе путь» on he stands up on them, over the
 * cloud, till it is gone. The column is the crowd's one ({@link CompanionPillar#tickUp}), at a foot picked here.
 */
final class CompanionDragonRefuge {
    /** A higher column than this is not raised for a cloud, nor waited on. */
    private static final int TALLEST = 3;
    /** How far the place away from the drop is looked for, and how far round a place the drop is looked for. */
    private static final int SPOT = 3, INLAND = 2;
    /** A floor this far under a place's neighbour is a drop he gets over; none so near is the void, or as good. */
    private static final int DEEP = 4;
    private static final int AGAIN = 10, RETRY = 20;

    private final CompanionEntity c;
    /** The foot of the column raised for the breath. */
    private BlockPos raised;
    /** Where he keeps with no column to stand on, and what he steers back to thrown into the air: his column's foot, with one. */
    private BlockPos spot;
    private long spotAt = Long.MIN_VALUE / 2, retryAt;

    CompanionDragonRefuge(CompanionEntity c) { this.c = c; }

    private boolean mine() { return raised != null && raised.equals(c.temporaryPillar.foot()); }

    /**
     * On top of a column with the breath below: he stays, whatever asked for the column to come down («стой», a reload) — down
     * is into the cloud. Another's column counts only once it is being taken down.
     */
    boolean perched() {
        CompanionPillar pillar = c.temporaryPillar;
        if (!pillar.onTop() || pillar.supportCount() > TALLEST || !mine() && !pillar.isRecovering()) return false;
        for (AreaEffectCloud cloud : around())
            if (cloud.getY() <= c.getY() && CompanionDragonBreath.near(cloud, c.getX(), cloud.getY(), c.getZ(), CompanionDragonBreath.MARGIN + 1.5)) return true;
        return false;
    }

    private List<AreaEffectCloud> around() { return CompanionDragonBreath.clouds(c.level(), c.getBoundingBox().inflate(12, 5, 12)); }

    /** In the air over it: over the cloud for a moment already, and not to be let go of there (the block is yet to be laid, or landed on). */
    boolean climbing() {
        CompanionPillar pillar = c.temporaryPillar;
        return mine() && !pillar.isRecovering() && (pillar.jumpCell != null || pillar.hasSupports() && !c.onGround());
    }

    /** Whether the column for the breath is going up: it is finished before any way is looked for. */
    boolean rising() {
        CompanionPillar pillar = c.temporaryPillar;
        return mine() && pillar.isActive() && !pillar.isRecovering() && c.level().getGameTime() >= retryAt;
    }

    /** No way out, and that is known (or the column is begun): up on a column, else away from the drop. */
    void keep() {
        CompanionPillar pillar = c.temporaryPillar;
        pillar.forgetPlan();
        // Asked down before a block was laid («стой» in the jump): nothing to take down, and the goal that forgets it waits for this one.
        if (pillar.isRecovering() && !pillar.hasSupports() && c.onGround()) pillar.tickCleanup();
        if (perched()) { hold(); return; }
        if (raise()) {
            // A blow in the jump throws him off it: back with the full push.
            if (c.hurtTime > 0) steer();
            return;
        }
        away();
    }

    /**
     * In the air with the floor not over him: a blow threw him, maybe past the edge, and he steers back with the full push of a
     * player's step (the walk pushes a tenth of that in the air).
     */
    void steer() {
        if (spot == null || c.onGround() || spot.getY() > c.getY() + .5) return;
        c.getNavigation().stop();
        c.getMoveControl().setWantedPosition(spot.getX() + .5, spot.getY(), spot.getZ() + .5, 1 / c.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    /** A way out found: nothing to steer back to. */
    void leave() { spot = null; spotAt = Long.MIN_VALUE / 2; }

    private void hold() {
        BlockPos foot = c.temporaryPillar.foot();
        c.getNavigation().stop();
        if (c.distanceToSqr(foot.getX() + .5, c.getY(), foot.getZ() + .5) > CompanionPillar.STAND_OFF_CENTRE_SQR)
            c.getMoveControl().setWantedPosition(foot.getX() + .5, c.getY(), foot.getZ() + .5, .4);
    }

    /** The blocks over the feet that clear every cloud about him; 0 with none. */
    private int height() {
        int height = 0;
        for (AreaEffectCloud cloud : around())
            if (CompanionDragonBreath.near(cloud, c.getX(), c.getY(), c.getZ(), CompanionDragonBreath.MARGIN + 1.5))
                height = Math.max(height, (int)Math.ceil(cloud.getY() + 1 - c.getY() - 1.0E-3));
        return height;
    }

    private boolean raise() {
        if (!(c.level() instanceof ServerLevel level) || c.inventoryViewers != 0) return false;
        CompanionPillar pillar = c.temporaryPillar;
        long now = level.getGameTime();
        if (!pillar.isActive()) {
            if (!c.buildWay() || !c.onGround() || now < retryAt) return false;
            int height = height();
            if (height < 1 || height > TALLEST || CompanionPillarPlan.soilCount(pillar) < height) return false;
            // Where he is, and at once: the first blow is half a second off, the second throws him off from anywhere on a platform.
            BlockPos foot = inland(level, height);
            if (foot == null) return false;
            pillar.base = raised = spot = foot;
            pillar.stand = true;
            pillar.resetWatchdog(foot);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "dragon_breath_pillar", "foot", foot.toShortString(), "height", height, "ticks", now - c.dragonBreath.caughtAt());
        }
        if (!mine() || pillar.isRecovering() || now < retryAt) return false;
        int height = Math.max(pillar.supportCount(), Math.min(height(), TALLEST));
        CompanionPillar.Outcome outcome = pillar.tickUp(Math.max(1, height));
        if (outcome == CompanionPillar.Outcome.FAILED) { retryAt = now + RETRY; return false; }
        // To the foot at a run, not at the column's own unhurried step: the cloud gives a second.
        if (pillar.jumpCell == null && !pillar.hasSupports() && pillar.isActive()
                && CompanionPillarPlan.horizontalDistanceSqr(pillar, pillar.foot()) > CompanionPillar.STAND_OFF_CENTRE_SQR)
            c.getMoveControl().setWantedPosition(pillar.foot().getX() + .5, pillar.foot().getY(), pillar.foot().getZ() + .5, 1);
        // Thrown off it: back up.
        if (outcome == CompanionPillar.Outcome.READY && !pillar.onTop()) {
            BlockPos foot = pillar.foot();
            c.getMoveControl().setWantedPosition(foot.getX() + .5, foot.getY() + pillar.supportCount(), foot.getZ() + .5, 1);
            c.getJumpControl().jump();
        }
        return true;
    }

    /** Off the edge and toward the middle of what he stands on. */
    private void away() {
        if (!(c.level() instanceof ServerLevel level)) return;
        c.getNavigation().stop();
        if (!c.onGround()) { steer(); return; }
        if (level.getGameTime() - spotAt >= AGAIN) { spot = inland(level, 0); spotAt = level.getGameTime(); }
        if (spot == null || c.distanceToSqr(spot.getX() + .5, c.getY(), spot.getZ() + .5) <= CompanionPillar.STAND_OFF_CENTRE_SQR) return;
        c.getMoveControl().setWantedPosition(spot.getX() + .5, spot.getY(), spot.getZ() + .5, 1);
    }

    /**
     * Of the places on his level he walks straight to, the one with the drop farthest off, the nearest of those. With
     * {@code height}, the nearest a column that high can stand in: no walk holds the column up.
     */
    private BlockPos inland(ServerLevel level, int height) {
        BlockPos from = c.blockPosition(), best = null;
        int bestClear = -1;
        double bestFar = Double.MAX_VALUE;
        for (int dx = -SPOT; dx <= SPOT; dx++) for (int dz = -SPOT; dz <= SPOT; dz++) {
            BlockPos cell = from.offset(dx, 0, dz);
            if (!CompanionPillar.safeFoundation(level, cell.below()) || !c.temporaryPillar.cells.roomFor(level, cell, height)
                    || height > 0 && !level.getEntities(c, new AABB(cell).expandTowards(0, height, 0), CompanionPillar::blocksSupport).isEmpty()) continue;
            double far = Math.hypot(cell.getX() + .5 - c.getX(), cell.getZ() + .5 - c.getZ());
            // The cells beside him also with his own over the drop (he stands on its very edge).
            if (far >= 1.5 && !c.temporaryPillar.cells.walksStraightTo(level, cell)) continue;
            int clear = height > 0 ? 0 : clear(level, cell);
            if (clear > bestClear || clear == bestClear && far < bestFar) { best = cell; bestClear = clear; bestFar = far; }
        }
        return best;
    }

    /** How many rings of cells round this one have no drop in them. */
    private static int clear(ServerLevel level, BlockPos cell) {
        for (int ring = 1; ring <= INLAND; ring++)
            for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++)
                if (Math.max(Math.abs(dx), Math.abs(dz)) == ring && drop(level, cell.offset(dx, 0, dz))) return ring - 1;
        return INLAND;
    }

    private static boolean drop(ServerLevel level, BlockPos feet) {
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) return false;
        for (int down = 1; down <= DEEP; down++)
            if (level.getBlockState(feet.below(down)).isFaceSturdy(level, feet.below(down), Direction.UP)) return false;
        return true;
    }

    /** The breath over: the column comes down and its blocks go back to his bag (RecoverSupportsGoal). */
    void end() {
        if (mine() && c.temporaryPillar.isActive() && !c.temporaryPillar.isRecovering()) c.temporaryPillar.requestCleanup();
        raised = spot = null;
        spotAt = Long.MIN_VALUE / 2;
    }
}
