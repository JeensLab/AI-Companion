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
 * work waits meanwhile (WorkGoal ranks below). Standing in a fire (a fireball that missed him lights the floor) he steps out of it first, water
 * about or not and whatever the switch says: by the player he stood four seconds in one and burnt to death of it (in game 31.12).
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
    /** How far a cell clear of the fire is looked for. */
    private static final int CLEAR = 3;

    private final CompanionEntity c;
    private long lookedAt = Long.MIN_VALUE / 2;
    private Path path;
    /** The cell he runs to, and the tick he gives the run up at: twice the time the way is counted at. */
    private BlockPos end;
    private long until;
    /** The run is only a step out of the flames he stands in. */
    private boolean leaving;

    CompanionExtinguish(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

    @Override public boolean canUse() {
        if (!(c.level() instanceof ServerLevel level)) return false;
        boolean burning = c.waterBucket.extinguishOn && CompanionWaterBucket.burning(c);
        leaving = inFlames(level);
        if (!leaving && !burning) return false;
        // The bucket puts out him and the fire under him; it is poured once he is well alight, so with a second of burning left or less he steps out.
        if (c.waterBucket.extinguishOn && (burning || !c.isOnFire()) && c.waterBucket.canDouseHere(level)) return false;
        long now = level.getGameTime();
        if (now - lookedAt < AGAIN) return false;
        lookedAt = now;
        int unanswered = c.work.route.busyAnswers() + c.work.route.notSearchedAnswers();
        path = leaving ? outOfFlames(level) : plan(level);
        // The search was busy, or he is in the air of the blow: in the flames that is asked again at once, half a second more sets him alight.
        if (path == null && leaving && c.work.route.busyAnswers() + c.work.route.notSearchedAnswers() != unanswered) lookedAt = now - AGAIN;
        return path != null;
    }

    /** Whether a run to the water would be taken now, for the goal of equal rank that waits in a cover (CompanionCover yields to it). */
    boolean wouldRun(ServerLevel level) {
        return c.waterBucket.extinguishOn && CompanionWaterBucket.burning(c) && !c.waterBucket.canDouseHere(level) && plan(level) != null;
    }

    /** His body touches a fire: the game sets him alight by that for eight seconds. */
    boolean inFlames(ServerLevel level) {
        return !c.isPassenger() && !c.fireImmune() && !c.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE)
                && level.getBlockStatesIfLoaded(c.getBoundingBox().deflate(1.0E-6)).anyMatch(state -> state.is(net.minecraft.tags.BlockTags.FIRE));
    }

    /** One to stand in with no fire at his head either: a fire is no obstacle, and is not asked about there by {@link #standable}. */
    private static boolean clear(ServerLevel level, BlockPos cell) { return standable(level, cell) && !level.getBlockState(cell.above()).is(net.minecraft.tags.BlockTags.FIRE); }

    /** To the middle of the nearest cell with no fire in it, his own when only his shoulder is in the fire; not one on the edge over lava while there is another. */
    private Path outOfFlames(ServerLevel level) {
        BlockPos at = c.blockPosition();
        if (clear(level, at)) return new Path(List.of(new net.minecraft.world.level.pathfinder.Node(at.getX(), at.getY(), at.getZ())), at, true);
        Set<BlockPos> cells = new HashSet<>(), edge = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(at.offset(-CLEAR, -1, -CLEAR), at.offset(CLEAR, 1, CLEAR)))
            if (clear(level, cell)) (CompanionFootwork.byTheBrink(level, cell.getBottomCenter()) ? edge : cells).add(cell.immutable());
        Path way = cells.isEmpty() ? null : c.work.route.toCells(cells);
        return way != null || edge.isEmpty() ? way : c.work.route.toCells(edge);
    }

    /** The way out of the fire, if he gets there before the fire is out of itself. */
    private Path plan(ServerLevel level) {
        Set<BlockPos> cells = cellsOut(level);
        if (cells.isEmpty()) return null;
        Path way = c.work.route.toCells(cells);
        return way != null && way.getNodeCount() * STEP < c.getRemainingFireTicks() ? way : null;
    }

    @Override public boolean canContinueToUse() {
        if (leaving) return c.level() instanceof ServerLevel level && level.getGameTime() < until && (inFlames(level) || !c.blockPosition().equals(end));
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
