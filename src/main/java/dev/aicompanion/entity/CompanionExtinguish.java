package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * On fire where his water bucket cannot put it out, he goes where it can (decided 02.12): into water, out under the rain, or with a
 * bucket a step off a lava bank (CompanionWaterBucket.douse pours there). Only if he gets there before the fire is out of itself; the
 * work waits meanwhile (WorkGoal ranks below).
 */
final class CompanionExtinguish extends Goal {
    /** How far about him a way out of the fire is looked for (blocks across, blocks up and down). */
    private static final int ACROSS = 8, UPDOWN = 3;
    /** Ticks a step of the way is counted at: four blocks a second, a little under his walk, so a near thing is not missed. */
    private static final int STEP = 5;
    /** The nearest cells out of the fire the way is searched to: all of them about him would cost a failed search dearly. */
    private static final int CELLS = 24;
    /** How often a way is looked for again (ticks). */
    private static final int AGAIN = 10;

    private final CompanionEntity c;
    private long lookedAt = Long.MIN_VALUE / 2;
    private Path path;
    /** The cell he runs to, and the tick he gives the run up at: twice the time the way is counted at. */
    private BlockPos end;
    private long until;

    CompanionExtinguish(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

    @Override public boolean canUse() {
        if (!c.waterBucket.extinguishOn || !(c.level() instanceof ServerLevel level) || !CompanionWaterBucket.burning(c) || c.waterBucket.canDouseHere(level)) return false;
        long now = level.getGameTime();
        if (now - lookedAt < AGAIN) return false;
        lookedAt = now;
        path = plan(level);
        return path != null;
    }

    /** Whether a run to the water would be taken now, for the goal of equal rank that waits in a cover (CompanionCover yields to it). */
    boolean wouldRun(ServerLevel level) {
        return c.waterBucket.extinguishOn && CompanionWaterBucket.burning(c) && !c.waterBucket.canDouseHere(level) && plan(level) != null;
    }

    /** The way out of the fire, if he gets there before the fire is out of itself. */
    private Path plan(ServerLevel level) {
        Set<BlockPos> cells = cellsOut(level);
        if (cells.isEmpty()) return null;
        Path way = c.work.route.toCells(cells);
        return way != null && way.getNodeCount() * STEP < c.getRemainingFireTicks() ? way : null;
    }

    @Override public boolean canContinueToUse() {
        return c.waterBucket.extinguishOn && c.level() instanceof ServerLevel level && CompanionWaterBucket.burning(c) && !c.waterBucket.canDouseHere(level)
                && level.getGameTime() < until;
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void start() {
        end = path.getTarget();
        until = c.level().getGameTime() + 2L * STEP * path.getNodeCount() + AGAIN;
        c.work.route.walk(path);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "fire_run", "at", c.blockPosition().toShortString(),
                "to", path.getTarget().toShortString(), "fire", c.getRemainingFireTicks());
    }

    /** The last steps, and a cell a step off, are walked by the move control alone, which wants telling each tick (CompanionMiningNavigation.walk). */
    @Override public void tick() {
        if (c.work.route.legOver()) c.getMoveControl().setWantedPosition(end.getX() + .5, end.getY(), end.getZ() + .5, 1);
        c.combat.strikeWhileHeld();
    }

    @Override public void stop() {
        c.getNavigation().stop();
        path = null;
        if (!c.isOnFire()) c.waterBucket.putOut();
    }

    /**
     * The cells about him where the fire goes out: water at his feet, open sky in the rain, and with a bucket of his a dry cell clear
     * of lava to pour it in. Lava itself never.
     */
    private Set<BlockPos> cellsOut(ServerLevel level) {
        boolean bucket = c.waterBucket.hasBucketFor(level), rain = level.isRaining();
        List<BlockPos> cells = new ArrayList<>();
        BlockPos at = c.blockPosition();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-ACROSS, -UPDOWN, -ACROSS), at.offset(ACROSS, UPDOWN, ACROSS))) {
            if (cell.equals(at) || level.getFluidState(cell).is(FluidTags.LAVA)) continue;
            boolean water = level.getFluidState(cell).is(FluidTags.WATER) && level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty();
            boolean dry = standable(level, cell) && !CompanionWaterBucket.touchesLava(level, cell);
            if (water || dry && (bucket || rain && level.isRainingAt(cell) && level.isRainingAt(cell.above()))) cells.add(cell.immutable());
        }
        cells.sort(Comparator.comparingDouble(cell -> cell.distSqr(at)));
        return new HashSet<>(cells.subList(0, Math.min(CELLS, cells.size())));
    }

    /** Room for his body and a floor under it, nothing there that burns or hurts him (a fire, a campfire, magma). */
    static boolean standable(ServerLevel level, BlockPos cell) {
        if (CompanionFootwork.hurts(level.getBlockState(cell)) || level.getBlockState(cell.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) return false;
        return level.getBlockState(cell).getCollisionShape(level, cell).isEmpty() && level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty()
                && !level.getBlockState(cell.below()).getCollisionShape(level, cell.below()).isEmpty() && level.getFluidState(cell).isEmpty();
    }
}
