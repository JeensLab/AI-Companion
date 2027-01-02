package dev.aicompanion.entity;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.level.pathfinder.Path;

/**
 * The last piece of the way to the player: he is as high as the player (often on a column of his own, CompanionRecovery) with a drop or lava between
 * them and no way round. As a player does it, a bridge of his own blocks, laid as where he leads (CompanionCrossing). In game 30.12, under a Nether
 * fortress: up twenty blocks by himself, and then he stood on top of his column eight blocks from the player. And before the climb: from under the
 * very floor the player stands on, where a column ends at the ceiling, aside to where the way up is open.
 */
final class CompanionSpan {
    /** Cells between them: nearer is a step or a jump, farther a journey of its own. */
    private static final int NEAR = 2, FAR = 24;
    /** The player's floor lies this far below his at most, and one block above. */
    private static final int BELOW = 3;
    /** To a portal the bridge is asked for from this far below it on. */
    private static final int LAST = 3;
    /** A side of his cell with no floor this deep is the edge of a drop. */
    private static final int DROP = 4;
    /** Ticks on the way without a step or a block laid. */
    private static final int STILL = 100;
    private static final int GHAST = 48;
    /** How far aside he goes for an open way up, and how high such a way is at most. */
    private static final int ASIDE = 10, HIGH = 32;

    private final CompanionEntity c;
    private boolean tried, triedAside, outside, walking;
    private int still, left, height;
    private BlockPos at;

    CompanionSpan(CompanionEntity c) { this.c = c; }

    void begin() { tried = triedAside = outside = walking = false; }

    boolean walking() { return walking; }

    /** Come out from under the ceiling for the climb: up from here, not a step towards the player, back under it. */
    boolean outside() { return outside; }

    /** This tick's share of the search or of the walk over the bridge; false when it has nothing to do with his legs. */
    boolean tick(ServerLevel level, BlockPos to) {
        var nav = (CompanionNavigation) c.getNavigation();
        if (walking) {
            int carried = CompanionLava.plugsCarried(c);
            if (!c.blockPosition().equals(at) || carried != left) { at = c.blockPosition(); left = carried; still = 0; }
            walking = !nav.isDone() && ++still < STILL;
            if (!walking) nav.stop();
            return walking;
        }
        // To a portal from each of the last blocks of the column, through the rock too: the column came up into the roof beside it, where no bridge is laid.
        boolean portal = c.work.course.sites.climb.leadsTo(to);
        if (portal && c.getBlockY() != height) tried = false;
        if (tried || !wanted(level, to, portal)) return false;
        CompanionSearch search = nav.cross(Set.of(to), portal);
        if (search != null && search.state() == CompanionSearch.State.RUNNING) return true;
        tried = true; height = c.getBlockY();
        Path way = search == null || !search.reached() ? null : search.from(c.position());
        int takes = way == null ? 0 : CompanionCrossing.take(level, way);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "span_bridge", "entity", c.getUUID(), "from", c.blockPosition().toShortString(), "player", to.toShortString(), "blocks", takes, "carried", CompanionLava.plugsCarried(c));
        if (takes == 0 || takes > Math.min(FAR, CompanionLava.plugsCarried(c))) return false;
        c.workStatus(!portal ? "Кладу к тебе мост." : c.work.course.sites.portal() != null ? "Кладу мост к порталу." : "Кладу мост к крепости.");
        nav.moveTo(way, 1);
        return set();
    }

    private boolean set() {
        walking = true; still = 0; at = c.blockPosition(); left = CompanionLava.plugsCarried(c);
        return true;
    }

    /** Before he climbs to the player: under a ceiling, to the nearest place with nothing over it up to the player's height; false when there is none or none is needed. */
    boolean aside(ServerLevel level, BlockPos to) {
        BlockPos feet = c.blockPosition();
        int high = to.getY() - feet.getY();
        if (triedAside || !c.buildWay() || high < 2 || high > HIGH || column(level, feet, to.getY() + 1) || CompanionLava.plugsCarried(c) < high) return false;
        Set<BlockPos> cells = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(feet.offset(-ASIDE, -1, -ASIDE), feet.offset(ASIDE, 1, ASIDE)))
            // Not the very next cell: the walk of one step counted as done before he had left the floor over him.
            if (Math.max(Math.abs(cell.getX() - feet.getX()), Math.abs(cell.getZ() - feet.getZ())) >= 2
                    && !CompanionBridge.missing(level, cell.below()) && column(level, cell, to.getY() + 1)) cells.add(cell.immutable());
        int busy = c.work.route.busyAnswers();
        Path way = cells.isEmpty() ? null : c.work.route.toCells(cells);
        if (way == null && c.work.route.busyAnswers() != busy) return true;
        triedAside = true;
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "span_aside", "entity", c.getUUID(), "from", feet.toShortString(), "player", to.toShortString(), "places", cells.size(), "way", way == null ? "none" : way.getTarget().toShortString());
        if (way == null) return false;
        c.work.route.walk(way);
        outside = true;
        return set();
    }

    /**
     * A step from under the open sky to under the very floor the player stands on, where a column would end at the ceiling: he builds it
     * here instead. Only with the way from here his to make (the switches, blocks a bridge takes); any other overhang is walked under as before.
     */
    boolean shuts(ServerLevel level, BlockPos feet, BlockPos aside, BlockPos to) {
        int high = to.getY() - feet.getY();
        if (high < 2 || high > HIGH || Math.max(Math.abs(to.getX() - aside.getX()), Math.abs(to.getZ() - aside.getZ())) > FAR
                || !c.buildWay() || !c.lavaBridgeOn || !column(level, feet, to.getY() + 1)
                // Both kinds: andesite or tuff goes into a bridge and into no column, planks into a column and into no bridge.
                || CompanionLava.plugsCarried(c) < high || c.recovery.blocksCarried() < high) return false;
        // The player's floor, unbroken from over that step to under his feet: a tree's crown or a ledge of the rock beside is not it.
        for (BlockPos cell = aside.atY(to.getY() - 1); ; cell = cell.offset(Integer.signum(to.getX() - cell.getX()), 0, Integer.signum(to.getZ() - cell.getZ()))) {
            if (hollow(level, cell)) return false;
            if (cell.getX() == to.getX() && cell.getZ() == to.getZ()) return true;
        }
    }

    /** A column of his can go up from this cell to that height: no liquid and nothing to bump into; grass gives way to his block, a flower, a torch or a hanging vine takes none. */
    private static boolean column(ServerLevel level, BlockPos feet, int top) {
        for (BlockPos cell = feet; cell.getY() <= top; cell = cell.above())
            if (!hollow(level, cell) || !level.getBlockState(cell).canBeReplaced() || !level.getFluidState(cell).isEmpty()) return false;
        return true;
    }

    private static boolean hollow(ServerLevel level, BlockPos cell) { return level.getBlockState(cell).getCollisionShape(level, cell).isEmpty(); }

    private boolean wanted(ServerLevel level, BlockPos to, boolean portal) {
        BlockPos feet = c.blockPosition();
        int up = to.getY() - feet.getY(), across = Math.max(Math.abs(to.getX() - feet.getX()), Math.abs(to.getZ() - feet.getZ()));
        // The player has a floor under him: one who flies gets no bridge into the air.
        return c.lavaBridgeOn && c.buildWay() && c.getTarget() == null && up <= (portal ? LAST : 1) && up >= -BELOW && across >= NEAR && across <= FAR
                && !CompanionBridge.missing(level, to.below()) && (portal || edge(level, feet))
                && level.getEntitiesOfClass(Ghast.class, c.getBoundingBox().inflate(GHAST), ghast -> ghast.isAlive() && c.hasLineOfSight(ghast)).isEmpty();
    }

    /** A drop or lava right beside him: no wall to dig through and no ledge to step off. */
    private static boolean edge(ServerLevel level, BlockPos feet) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos cell = feet.relative(side);
            if (!CompanionBridge.missing(level, cell) || !CompanionBridge.missing(level, cell.above())) continue;
            int deep = 0;
            while (deep < DROP && CompanionBridge.missing(level, cell.below(deep + 1)) && level.getFluidState(cell.below(deep + 1)).isEmpty()) deep++;
            if (deep == DROP || level.getFluidState(cell.below(deep + 1)).is(net.minecraft.tags.FluidTags.LAVA)) return true;
        }
        return false;
    }
}
