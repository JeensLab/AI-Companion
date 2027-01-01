package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Evoker fangs about to snap under him or where his path leads: he steps aside, out of the row or the ring, waits there till the fangs
 * about him are gone, and the fight goes on (the goal only holds the turn). No world scan: fangs are remembered as they join the level
 * near him ({@link CompanionTntFlee#joined}), and only those in his sight count, a moment after they appear. A step is a straight walk over
 * plain ground about level with him; with no such spot (a ledge, a narrow passage) he stays. A foe in his reach is struck meanwhile.
 * Like the TNT run it needs no switch: self-preservation.
 */
final class CompanionFangStep {
    /** Ticks a fang has been about before he reacts: the first of a spell rises on its first tick, the bite comes eight ticks later. */
    private static final int SEEN_AFTER = 2;
    /** The bite reaches .75 along each axis (fang half-width .25, .2 more, his own .3); the rest is room for his stop. */
    private static final double BITE = .95;
    /** A fang this near, though not under him, keeps him waiting: the melee walk would take him back into it. */
    private static final double HOLD = 2.5;
    // The push of a player's sprint: a pace goes by its square (CompanionTravel), 1.14 is 5.6 blocks a second.
    private static final double SPEED = 1.14, SAMPLE = .25, ARRIVED = .15, UNDER = 1.5;
    /** The rise or fall of a step: a dirt path beside grass, a carpet. A slab or a block is not one. */
    private static final double RISE = .13;
    /** A fang bites when its warmup has run down to this, and is harmless for the rest of its stay. */
    private static final int BITE_AT = -8;
    /** The longest hold, past the last bite of one spell (a row: 23 ticks); spells of several evokers do not chain it. Ticks to a new search after none found. */
    private static final int EPISODE_TICKS = 40, RETRY = 5;
    private static final double[] RADII = {.75, 1, 1.5, 2, 2.5, 3};
    private static final int HEADINGS = 16, PATH_AHEAD = 2;

    private final CompanionEntity owner;
    final List<EvokerFangs> fangs = new ArrayList<>();
    private Vec3 spot;
    private long begun, retryAt;
    private BlockPos noSpotAt;
    private int noSpotFangs;

    CompanionFangStep(CompanionEntity owner) { this.owner = owner; }

    private boolean seen(EvokerFangs fang) { return fang.tickCount >= SEEN_AFTER && owner.hasLineOfSight(fang); }

    /** A seen fang would reach him standing there. */
    private boolean bitten(Vec3 at) {
        for (EvokerFangs fang : fangs)
            if (Math.abs(fang.getX() - at.x) < BITE && Math.abs(fang.getZ() - at.z) < BITE && Math.abs(fang.getY() - at.y) < 1.5 && seen(fang)) return true;
        return false;
    }

    /** The floor under him: he jumps for a blow and is knocked up, and the bite does not wait for him to land. Null over a drop. */
    private Vec3 feet() {
        Vec3 at = owner.position();
        if (owner.onGround()) return at;
        var hit = owner.level().clip(new ClipContext(at, at.add(0, -UNDER, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, owner));
        return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
    }

    /** Under him, or on the next steps of the path he walks. */
    private boolean threatened(Vec3 here) {
        if (bitten(here)) return true;
        var path = owner.getNavigation().getPath();
        if (path == null || path.isDone()) return false;
        for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + PATH_AHEAD); i++)
            if (bitten(Vec3.atBottomCenterOf(path.getNodePos(i)))) return true;
        return false;
    }

    private boolean prune() {
        // Gone, snapped, or never let into the level (the join event can be refused after him).
        fangs.removeIf(fang -> !fang.isAlive() || fang.level() != owner.level() || fang.warmupDelayTicks <= BITE_AT
                || ((ServerLevel) fang.level()).getEntity(fang.getId()) != fang);
        return !fangs.isEmpty();
    }

    boolean canStart() {
        if (fangs.isEmpty() || !prune() || !owner.isAlive() || owner.isPassenger()) return false;
        Vec3 here = feet();
        if (here == null || !threatened(here)) return false;
        // No spot was found for these fangs from this block: the same search again only after a while.
        long now = owner.level().getGameTime();
        BlockPos block = BlockPos.containing(here);
        if (now < retryAt && block.equals(noSpotAt) && fangs.size() == noSpotFangs) return false;
        spot = choose(here);
        if (spot != null) return true;
        retryAt = now + RETRY;
        noSpotAt = block;
        noSpotFangs = fangs.size();
        return false;
    }

    boolean canContinue() {
        return spot != null && owner.isAlive() && !owner.isPassenger() && owner.level().getGameTime() - begun < EPISODE_TICKS && prune()
                && fangs.stream().anyMatch(fang -> fang.distanceToSqr(owner) < HOLD * HOLD);
    }

    /** Where he is, if only his path is bitten; else the nearest clear spot with a safe straight step to it, of equals the one nearest his foe. */
    private Vec3 choose(Vec3 here) {
        if (!bitten(here)) return here;
        Vec3 foe = owner.getTarget() == null ? here : owner.getTarget().position();
        for (double radius : RADII) {
            Vec3 best = null;
            for (int heading = 0; heading < HEADINGS; heading++) {
                double angle = heading * 2 * Math.PI / HEADINGS;
                Vec3 at = here.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
                if ((best == null || at.distanceToSqr(foe) < best.distanceToSqr(foe)) && !bitten(at) && steps(here, at)) best = at;
            }
            if (best != null) return best;
        }
        return null;
    }

    /** Plain ground all the way (no drop, fluid, fire or what burns beside it) with room for his body; a little past the end too, for the overshoot. */
    private boolean steps(Vec3 from, Vec3 to) {
        Vec3 line = to.subtract(from);
        double length = line.length();
        for (double along = SAMPLE; along <= length + 2 * SAMPLE; along += SAMPLE) {
            Vec3 at = from.add(line.scale(along / length));
            var body = owner.getDimensions(owner.getPose()).makeBoundingBox(at);
            if (WalkNodeEvaluator.getPathTypeStatic(owner, BlockPos.containing(at.x, at.y + RISE, at.z)) != PathType.WALKABLE
                    || !owner.level().noCollision(owner, body.setMinY(body.minY + RISE))
                    || owner.level().clip(new ClipContext(at.add(0, RISE, 0), at.add(0, -RISE, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }

    void start() {
        begun = owner.level().getGameTime();
        owner.getNavigation().stop();
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "fang_step", "entity", owner.getUUID(), "action", "start", "health", owner.getHealth());
    }

    void stop() {
        spot = null;
        owner.getMoveControl().setWantedPosition(owner.getX(), owner.getY(), owner.getZ(), 0);
        owner.work.credit(owner.level().getGameTime() - begun);
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "fang_step", "entity", owner.getUUID(), "action", "stop", "health", owner.getHealth());
    }

    void tick() {
        // A later spell may cover the spot he chose.
        Vec3 here = bitten(spot) ? feet() : null;
        Vec3 next = here == null ? null : choose(here);
        if (next != null) spot = next;
        owner.getNavigation().stop();
        strikeInReach();
        if (Math.hypot(spot.x - owner.getX(), spot.z - owner.getZ()) > ARRIVED) owner.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, SPEED);
    }

    /**
     * The goal holds the melee one off: the foe that struck him, else his target, gets the ready blow if it is in reach (no jump).
     * With the bow out for a far foe the blow is the blade's all the same, and the bow is back after it.
     */
    private void strikeInReach() {
        var hurt = owner.getLastHurtByMob();
        var foe = hurt != null && owner.isWithinMeleeAttackRange(hurt) ? hurt : owner.getTarget();
        if (!(foe instanceof Monster monster) || monster instanceof Creeper || !monster.isAlive() || !owner.combat.swingReady() || !owner.isWithinMeleeAttackRange(monster)
                || owner.combat.unarmedOnTask() || !owner.combat.fairTarget(monster, owner.combat.provokes(monster))) return;
        owner.selectWeaponForCombat();
        owner.equipment.blowWithWeapon(() -> owner.combat.strike(monster, owner.getSensing().hasLineOfSight(monster), false));
    }

    /** Priority 1, below the creeper guard, the TNT run and the breath: they end it at once; the melee walk waits. */
    static final class StepGoal extends Goal {
        private final CompanionFangStep step;

        StepGoal(CompanionFangStep step) {
            this.step = step;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() { return step.canStart(); }
        @Override public boolean canContinueToUse() { return step.canContinue(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { step.start(); }
        @Override public void tick() { step.tick(); }
        @Override public void stop() { step.stop(); }
    }
}
