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
 * them and no way round. As a player does it, a bridge of his own blocks, laid as where he leads (CompanionCrossing), and left for a ghast as there. In game 30.12, under a Nether
 * fortress: up twenty blocks by himself, and then he stood on top of his column eight blocks from the player. And before the climb: from under the
 * very floor the player stands on, where a column ends at the ceiling, aside to where the way up is open. And across to a player farther off than a
 * bridge is long, with the near bank of his land not that far (the End's arrival platform and the island): over to that bank, on from it on foot.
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
    /** The player this far from where the bridge led has gone elsewhere. */
    private static final int GONE = 8;
    /** How far aside he goes for an open way up, and how high such a way is at most. */
    private static final int ASIDE = 10, HIGH = 32;
    /** How long a look for a bank that gave no bridge holds, from the same place with the same blocks: that search is a dear one. */
    private static final int LOOK_AGAIN = 20 * 60;

    private final CompanionEntity c;
    private boolean tried, triedAside, outside, walking;
    private int still, left, height;
    private BlockPos at;
    /** The last cell of the walk over a bridge that is none of it; null: the walk is aside, under a ceiling. */
    private BlockPos shore;
    /** Where the player was when a ghast drove him off the bridge to him; null on the way to a portal. Once he has gone elsewhere there is nothing to wait for. */
    private BlockPos toPlayer;
    /** Since when a ghast holds him off the bridge (0: none does, kept past the rescue it ended: {@link #heldOff}), and when one was last about. */
    private long driven, seen;
    /** When a ghast, and a walk to a player who has gone elsewhere, were looked for last: each is a search, and the rule is asked by several goals a tick. */
    private long looked, asked;
    /** A ghast that has shot him, not only been seen. */
    private Ghast foe;
    /** Waited a ghast out: the bridge begun goes on, whether or not there is still a drop beside him. */
    private boolean resume;
    /** Said of this ghast that it does not let him go on. */
    private boolean told;

    /** The player he laid a bridge to a bank for: on that bridge again («стоп», «продолжай») it goes on, however near the player by then. */
    private BlockPos bridged;
    /** The last look for a bank with no bridge laid after it: from where, to whom, with how many blocks, when, and whether only those were short. */
    private BlockPos noneFrom, noneTo;
    private int noneCarried;
    private long noneAt;
    private boolean noneShort;
    /** Where the player was when the blocks short for a bridge were last told: once for that place. */
    private BlockPos shortSaid;

    CompanionSpan(CompanionEntity c) { this.c = c; }

    /** Farther off than a bridge to him is long: what may be bridged is the gap to the near bank of his land. */
    private boolean far(ServerLevel level, BlockPos to) {
        BlockPos feet = c.blockPosition();
        return !c.work.course.sites.climb.leadsTo(to) && (Math.max(Math.abs(to.getX() - feet.getX()), Math.abs(to.getZ() - feet.getZ())) > FAR
                || bridged != null && to.closerThan(bridged, FAR) && CompanionCrossing.overSea(level, feet));
    }

    /** Before any climb towards a player far off: the bridge to the near bank, if there is one; false when that has nothing to do with his legs. */
    boolean ashore(ServerLevel level, BlockPos to) { return far(level, to) && tick(level, to); }

    void begin(BlockPos to) {
        // The rescue that a ghast ended goes on with the same bridge; till it is laid again the ghast is not forgotten (driven).
        long off = c.level().getGameTime() - driven;
        resume = driven != 0 && off <= 2 * CompanionCrossing.BESIEGED && shore != null && c.blockPosition().closerThan(shore, FAR);
        if (resume && off > CompanionCrossing.BESIEGED && !told) besieged(to);
        tried = triedAside = outside = walking = false; foe = null;
    }

    /**
     * Back from his bridge, a ghast about: no rescue takes his legs till none has been for a while, or it stays too long, and neither the follow nor
     * the bow walks him out on what he has laid. Till then he shoots it or hides from it, as where he leads (there the walk is below the fight, a rescue is above it).
     */
    boolean heldOff(ServerLevel level) {
        long now = level.getGameTime();
        if (driven == 0 || now - driven > CompanionCrossing.BESIEGED || shore == null || !c.blockPosition().closerThan(shore, 4)) return false;
        var player = c.getOwnerPlayer();
        // Gone elsewhere, and a way there on foot: nothing to wait for. With none he would be led out on the unfinished bridge, under the ghast.
        if (toPlayer != null && player != null && !player.blockPosition().closerThan(toPlayer, GONE) && now - asked >= 20) {
            asked = now;
            if (c.work.route.toCells(Set.of(player.blockPosition()), 1) != null) { driven = 0; return false; }
        }
        if (now - seen >= 10 && now - looked >= 10) { looked = now; if (about(level)) seen = now; }
        return now - seen < CompanionCrossing.QUIET;
    }

    /** A ghast in sight, or the one that has shot him, heard from behind what he hides behind. */
    private boolean about(ServerLevel level) {
        if (c.waterBucket.shooters.latest() instanceof Ghast by) foe = by;
        return foe != null && foe.isAlive() && foe.level() == level && foe.distanceToSqr(c) <= CompanionCrossing.GHAST * CompanionCrossing.GHAST || CompanionCrossing.ghast(level, c);
    }

    private void besieged(BlockPos to) {
        told = true;
        boolean portal = c.work.course.sites.climb.leadsTo(to);
        c.work.course.say("Гаст не улетает и не даёт достелить мост " + (portal ? "к порталу." : "к товарищу."), "Гаст не даёт положить мост.");
    }

    boolean walking() { return walking; }

    /** Come out from under the ceiling for the climb: up from here, not a step towards the player, back under it. */
    boolean outside() { return outside; }

    /** This tick's share of the search or of the walk over the bridge; false when it has nothing to do with his legs. */
    boolean tick(ServerLevel level, BlockPos to) {
        var nav = (CompanionNavigation) c.getNavigation();
        if (walking) {
            if (shore != null && driven(level, to)) return true;
            if (!walking) return false;
            int carried = CompanionLava.plugsCarried(c);
            if (!c.blockPosition().equals(at) || carried != left) { at = c.blockPosition(); left = carried; still = 0; }
            walking = !nav.isDone() && ++still < STILL;
            if (!walking) nav.stop();
            return walking;
        }
        // To a portal from each of the last blocks of the column, through the rock too: the column came up into the roof beside it, where no bridge is laid.
        boolean portal = c.work.course.sites.climb.leadsTo(to);
        if (portal && c.getBlockY() != height) tried = false;
        boolean far = far(level, to);
        if (tried || !wanted(level, to, portal, far)) return false;
        int carried = CompanionLava.plugsCarried(c);
        if (far && noneFrom != null && level.getGameTime() - noneAt < LOOK_AGAIN && carried == noneCarried
                && c.blockPosition().closerThan(noneFrom, 4) && to.closerThan(noneTo, GONE)) return noneShort && waits();
        CompanionSearch search = nav.cross(Set.of(to), portal);
        if (search != null && search.state() == CompanionSearch.State.RUNNING) return true;
        tried = true; height = c.getBlockY();
        Path way = search == null || !search.reached() ? null : search.from(c.position());
        int takes = way == null ? 0 : CompanionCrossing.take(level, way);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "span_bridge", "entity", c.getUUID(), "from", c.blockPosition().toShortString(), "player", to.toShortString(), "blocks", takes, "carried", carried);
        if (takes == 0 || takes > Math.min(FAR, carried)) {
            if (!far) return false;
            noneFrom = c.blockPosition(); noneTo = to.immutable(); noneCarried = carried; noneAt = level.getGameTime();
            noneShort = takes > carried && takes <= FAR;
            if (!noneShort) return false;
            if (shortSaid == null || !to.closerThan(shortSaid, GONE)) c.autonomySay("На мост к тебе не хватает блоков: нужно ещё " + (takes - carried) + ".");
            shortSaid = to.immutable();
            return waits();
        }
        noneFrom = shortSaid = null;
        if (far) bridged = to.immutable();
        c.workStatus(portal ? "Кладу мост к порталу." : "Кладу к тебе мост.");
        nav.moveTo(way, 1);
        // Gone on after a ghast from wherever he was: back is still where the bridge began.
        if (!resume || shore == null) shore = c.blockPosition();
        driven = 0;
        return set();
    }

    /** As CompanionCrossing.driven: a ghast in sight while he is on the bridge, back along it, and there the rescue ends ({@link #heldOff}); gone before that, on with it. True while he is driven off. */
    private boolean driven(ServerLevel level, BlockPos to) {
        var nav = (CompanionNavigation) c.getNavigation();
        long now = level.getGameTime();
        boolean bridge = CompanionCrossing.overSea(level, c.blockPosition());
        if (driven == 0) {
            if (!bridge && c.onGround()) shore = c.blockPosition();
            if (!bridge || now % 10 != 0 || !CompanionCrossing.ghast(level, c)) return false;
            driven = seen = now; told = false;
            toPlayer = c.work.course.sites.climb.leadsTo(to) ? null : to.immutable();
            nav.stop();
            c.work.course.say("Гаст, а я на мосту " + (c.work.course.sites.climb.leadsTo(to) ? "к порталу" : "к товарищу") + ", тут как в тире. Отхожу назад, пережду и потом дострою.", "Гаст! Отхожу с моста назад, пережду.");
        }
        if (now % 10 == 0 && about(level)) seen = now;
        if (c.onGround() && c.getBlockX() == shore.getX() && c.getBlockZ() == shore.getZ()) {
            walking = false;
            c.recovery.cancel();
            return true;
        }
        if (c.getTarget() instanceof Ghast) c.setTarget(null);
        if (now - seen >= CompanionCrossing.QUIET) {
            walking = tried = false; resume = true; driven = 0;
            nav.forget();
        } else if (now - driven > CompanionCrossing.BESIEGED) {
            walking = false; driven = 0;
            besieged(to);
            return false;
        } else if (nav.isDone()) {
            Path back = nav.search(Set.of(shore), 0);
            if (back != CompanionNavigation.BUSY && back != null) nav.moveTo(back, 1);
        }
        return true;
    }

    /** Short of blocks for the bridge found: no column and no digging that would take what he has, he waits where he is. */
    private boolean waits() {
        c.recovery.cancel();
        return true;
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
        shore = null;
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

    private boolean wanted(ServerLevel level, BlockPos to, boolean portal, boolean far) {
        BlockPos feet = c.blockPosition();
        int up = to.getY() - feet.getY(), across = Math.max(Math.abs(to.getX() - feet.getX()), Math.abs(to.getZ() - feet.getZ()));
        // The player has a floor under him: one who flies gets no bridge into the air.
        // To a bank the player's height and distance say nothing: the search lays level and walks the rest, and no drop need be right beside him.
        return c.lavaBridgeOn && c.buildWay() && c.getTarget() == null && !CompanionBridge.missing(level, to.below())
                && (far || up <= (portal ? LAST : 1) && up >= -BELOW && across >= NEAR && across <= FAR && (portal || resume || edge(level, feet)))
                && !CompanionCrossing.ghast(level, c);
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
