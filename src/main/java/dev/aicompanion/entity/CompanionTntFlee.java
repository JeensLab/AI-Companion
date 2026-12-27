package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A lit TNT near him: he walks away from it, over a real path, to beyond its blast, and stands there until it is gone; the work he had
 * goes on after it (the goal only holds the turn, as the creeper guard does, and the work's deadline is credited with the time).
 * <p>
 * No world scan: a primed TNT is remembered when it joins the level near him ({@link #joined}), and only those few are looked at.
 * The retreat is the navigation's path to a spot of the ring round him that is out of the blast and not past the TNT; with none out of
 * it, the reachable spot farthest from it. Like the creeper's run it needs no switch (the owner's decision, 02.12): it is self-preservation.
 */
public final class CompanionTntFlee {
    /** A lit TNT this near is a reason to go (its blast hurts to about eight blocks), and the gap he wants from it; tracked from this far at ignition. */
    static final double NEAR = 9, SAFE = 9.5, TRACK = 16;
    private static final double SPEED = 1.3, PASSING = 3, REACHED = 1.5;
    /** Once running he stands aside while a lit TNT is within this far (not just beyond the blast: the work would walk him back into it). */
    private static final double HOLD = 20, LEVEL = 6;
    private static final int REPLAN_TICKS = 10, EPISODE_TICKS = 20 * 8, HEADINGS = 8, CLOSEST = 3;
    private static final int[] RADII = {3, 6, 11, 14};
    private static final float REACH_RANGE = 24;

    private final CompanionEntity owner;
    /** The same turn against an evoker's fangs ({@link CompanionFangStep}). */
    final CompanionFangStep fangs;
    private final List<PrimedTnt> lit = new ArrayList<>();
    private boolean active;
    private long begun, nextPlan;
    private Path route;

    CompanionTntFlee(CompanionEntity owner) { this.owner = owner; fangs = new CompanionFangStep(owner); }

    /** Fangs or a TNT lit within sight of a companion's neighbourhood: remembered by every companion within {@link #TRACK}. Any other entity costs one check. */
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof EvokerFangs fang)
            for (var companion : level.getEntitiesOfClass(CompanionEntity.class, fang.getBoundingBox().inflate(TRACK))) companion.creeperGuard.tnt.fangs.fangs.add(fang);
        if (!(event.getEntity() instanceof PrimedTnt tnt)) return;
        for (var companion : level.getEntitiesOfClass(CompanionEntity.class, tnt.getBoundingBox().inflate(TRACK),
                companion -> companion.distanceToSqr(tnt) <= TRACK * TRACK)) companion.creeperGuard.tnt.lit.add(tnt);
    }

    /** The nearest lit TNT within {@link #NEAR}; the ones that blew or went are forgotten. Nothing remembered: nothing to do. */
    private PrimedTnt threat() {
        if (lit.isEmpty()) return null;
        lit.removeIf(tnt -> !tnt.isAlive() || tnt.level() != owner.level() || ((ServerLevel) tnt.level()).getEntity(tnt.getId()) != tnt);
        PrimedTnt nearest = null;
        for (PrimedTnt tnt : lit) if (tnt.distanceTo(owner) < NEAR && (nearest == null || tnt.distanceToSqr(owner) < nearest.distanceToSqr(owner))) nearest = tnt;
        return nearest;
    }

    private boolean anyLit() { return threat() != null || !lit.isEmpty() && lit.stream().anyMatch(tnt -> tnt.distanceTo(owner) < HOLD); }

    boolean canStart() { return owner.isAlive() && threat() != null; }

    boolean canContinue() { return active && owner.isAlive() && owner.level().getGameTime() - begun < EPISODE_TICKS && anyLit(); }

    void start() {
        active = true;
        begun = owner.level().getGameTime();
        nextPlan = begun;
        route = null;
        owner.getNavigation().stop();
        owner.workStatus("Динамит горит, ухожу от взрыва.");
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "tnt_flee", "entity", owner.getUUID(), "action", "start", "health", owner.getHealth());
    }

    void stop() {
        if (!active) return;
        active = false;
        route = null;
        owner.getNavigation().stop();
        owner.work.credit(owner.level().getGameTime() - begun);
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnostics.trace(), "tnt_flee", "entity", owner.getUUID(), "action", "stop", "health", owner.getHealth());
    }

    void tick() {
        long now = owner.level().getGameTime();
        PrimedTnt tnt = threat();
        if (tnt == null) return;
        owner.getLookControl().setLookAt(tnt, 30, 30);
        // Out of the blast already: he stands, and no search is run.
        if (now >= nextPlan && gap(owner.position()) < SAFE) {
            nextPlan = now + REPLAN_TICKS;
            Path found = choose();
            if (found != null && found.getEndNode() != null && (route == null || !found.sameAs(route))) {
                route = found;
                CompanionCreeperGuard.faceTowards(owner, Vec3.atBottomCenterOf(found.getEndNode().asBlockPos()));
                CompanionMiningNavigation.walk(owner, found, SPEED);
            }
        }
    }

    private double gap(Vec3 spot) {
        double nearest = Double.MAX_VALUE;
        for (PrimedTnt tnt : closest()) nearest = Math.min(nearest, spot.distanceTo(tnt.position()));
        return nearest;
    }

    /** The few nearest lit TNTs only: a chain of hundreds must not make the cost of a choice grow with it. */
    private List<PrimedTnt> closest() {
        if (lit.size() <= CLOSEST) return lit;
        return lit.stream().sorted(Comparator.comparingDouble(tnt -> tnt.distanceToSqr(owner))).limit(CLOSEST).toList();
    }

    /**
     * The path to the nearest of the standing cells round him beyond the blast whose straight walk keeps off the TNT, in one search; else to
     * the farthest few that gain on it. At most two searches, each to a set of cells (the ring points dropped to the ground, those not within
     * a few levels of him left out: in rock the ground over it is another floor), so a choice costs two searches, however many TNTs.
     */
    private Path choose() {
        Vec3 here = owner.position();
        var nav = (CompanionNavigation) owner.getNavigation();
        List<BlockPos> beyond = new ArrayList<>(), closer = new ArrayList<>();
        double now = gap(here);
        record Cell(BlockPos pos, double gap) { }
        List<Cell> gaining = new ArrayList<>();
        for (int heading = 0; heading < HEADINGS; heading++) for (int radius : RADII) {
            double angle = heading * 2 * Math.PI / HEADINGS;
            Set<BlockPos> cells = nav.cellsOf(BlockPos.containing(here.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius)));
            if (cells == null) continue;
            for (BlockPos cell : cells) {
                Vec3 spot = Vec3.atBottomCenterOf(cell);
                if (Math.abs(cell.getY() - here.y) > LEVEL || !passesOff(here, spot)) continue;
                double gap = gap(spot);
                if (gap >= SAFE) beyond.add(cell); else if (gap > now + 1) gaining.add(new Cell(cell, gap));
            }
        }
        for (Cell cell : gaining) closer.add(cell.pos());
        for (List<BlockPos> tier : List.of(beyond, closer)) {
            if (tier.isEmpty()) continue;
            Path path = reach(Set.copyOf(tier));
            if (path != null) return path;
        }
        return null;
    }

    private boolean passesOff(Vec3 from, Vec3 to) {
        Vec3 line = to.subtract(from);
        double length = line.lengthSqr();
        for (PrimedTnt tnt : closest()) {
            double along = length == 0 ? 0 : Math.max(0, Math.min(1, tnt.position().subtract(from).dot(line) / length));
            if (from.add(line.scale(along)).distanceTo(tnt.position()) < Math.min(PASSING, from.distanceTo(tnt.position()))) return false;
        }
        return true;
    }

    /** Searched to its end now (the navigation answers null while a search outlasts this tick's share); null with no way there. */
    private Path reach(Set<BlockPos> cells) {
        Path path = ((CompanionNavigation) owner.getNavigation()).search(cells, 0, REACH_RANGE, true);
        return path != null && path.canReach() ? path : null;
    }

    static void addGoals(CompanionEntity c, net.minecraft.world.entity.ai.goal.GoalSelector goals) {
        goals.addGoal(0, new FleeGoal(c));
        goals.addGoal(1, new CompanionFangStep.StepGoal(c.creeperGuard.tnt.fangs));
    }

    /** Priority 0 like the creeper guard, under the lava exit: no goal that moves him keeps him from the run. */
    static final class FleeGoal extends Goal {
        private final CompanionEntity c;

        FleeGoal(CompanionEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() { return c.creeperGuard.tnt.canStart(); }
        @Override public boolean canContinueToUse() { return c.creeperGuard.tnt.canContinue(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.creeperGuard.tnt.start(); }
        @Override public void tick() { c.creeperGuard.tnt.tick(); }
        @Override public void stop() { c.creeperGuard.tnt.stop(); }
    }
}
