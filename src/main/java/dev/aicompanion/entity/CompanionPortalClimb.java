package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The last piece of the way to a portal high over him (CompanionSites, ticket 417): no way on foot, so the self-rescue (CompanionRecovery: steps cut
 * up the rock, a column, a bridge) is given the place before the portal as its goal, as it has the player's when he follows. In game 31.12 he
 * stood right under the portal, thirty-six blocks below it, gave the order up, and then went up after the player by himself.
 */
final class CompanionPortalClimb {
    /**
     * Begun at once for a portal this much higher. One less high is gone round to first, as before, and climbed to where that fails too; from the top of his
     * own column, or where a climb was broken off («стоп» on his steps, the order again), at once.
     */
    private static final int HIGH = 6, LOW = 2;
    /** All of it takes no longer; the wait for one rescue to start (its own pause after a failed one is ten seconds); rescues that brought him no nearer. */
    private static final int LIMIT = 20 * 180, WAIT = 20 * 20, IDLE = 2;

    /** Ended with nothing gained, it is tried anew from another place only: this far off. Parts of a way are walked near the portal no longer than this. */
    private static final int ELSEWHERE = 8, PARTS = 20 * 10;

    private final CompanionCourse course;
    /** The place before the portal, from the first rescue asked for to the end of the climb; null: he walks. */
    private BlockPos to;
    /** Where it ended with nothing gained. */
    private BlockPos failedAt;
    private boolean over, last;
    private int rescues, waited, idle, parts;
    private long began;
    /** Where the last climb was broken off; not saved: after a load the steps are gone round from first. */
    private BlockPos brokenOff;
    /** His height at its start and the highest since; his height and the distance to the place when the last rescue was asked for. */
    private double from, top, height, apart;

    CompanionPortalClimb(CompanionCourse course) { this.course = course; }

    void reset() {
        if (began != 0 && !over) brokenOff = course.w.owner.blockPosition();
        to = failedAt = null; over = last = false; began = 0; parts = 0;
    }
    boolean on() { return to != null; }
    /** A rescue towards this place is this climb: he may bridge and tunnel for it. */
    boolean leadsTo(BlockPos place) { return to != null && to.equals(place); }
    /** By the portal at its height: as near as he leads to it, or by the place before it, where his way to it counts as walked. */
    boolean arrived() {
        var c = course.w.owner;
        BlockPos portal = course.sites.portal();
        return portal != null && c.onGround() && c.getY() >= portal.getY() - 1
                && (c.position().distanceTo(portal.getCenter()) <= CompanionSites.SHORT_OF || to != null && c.blockPosition().distManhattan(to) <= 1);
    }
    /** It ended short of the portal and nothing is left to try: he went up, and from there no way round is looked for, or the way round was tried before it. */
    boolean ended() { return over && (last || top - from >= 2); }

    /**
     * Under a portal high over him the walk goes on by parts that end nearer and lead nowhere: in the Nether 31.12 to and fro between two hollows for a
     * minute. True when that has lasted long enough to be no way; a whole way is walked to its end.
     */
    boolean wanders(BlockPos portal) {
        var c = course.w.owner;
        parts = portal.getY() - c.getY() < HIGH || c.travel().wholeWay() ? 0 : parts + 1;
        return parts > PARTS;
    }

    /** No way on foot was found from here, {@code last}: nor one round; true when it is climbed for. */
    boolean begin(ServerLevel level, BlockPos portal, boolean last) {
        var c = course.w.owner;
        parts = 0;
        if (over && (ended() || failedAt == null || failedAt.closerThan(c.blockPosition(), ELSEWHERE) || level.getGameTime() - began > LIMIT)) return false;
        if (portal.getY() - c.getY() < (last || c.recovery.raised(c.blockPosition().below()) || brokenOff != null && brokenOff.closerThan(c.blockPosition(), 2) ? LOW : HIGH)) return false;
        over = false; this.last = last; idle = 0;
        to = before(level, portal);
        if (began == 0) began = level.getGameTime();
        from = top = c.getY();
        asked();
        return true;
    }

    /** Two cells before the portal's plane where he can stand there, not one: a bridge laid to the very next cell carried him on into the portal. */
    private BlockPos before(ServerLevel level, BlockPos portal) {
        var c = course.w.owner;
        // A floor of a fortress (CompanionFortressFoot) is gone up to itself.
        if (!level.getBlockState(portal).is(net.minecraft.world.level.block.Blocks.NETHER_PORTAL)) return portal;
        BlockPos next = c.portals.entry(level, portal), out = next.offset(next.getX() - portal.getX(), 0, next.getZ() - portal.getZ());
        return CompanionMiningNavigation.standable(c, out) ? out : next;
    }

    /** The next rescue is waited for from here. */
    private void asked() {
        var c = course.w.owner;
        rescues = c.recovery.begun(); waited = 0; height = c.getY(); apart = Math.sqrt(c.distanceToSqr(to.getCenter()));
    }

    /**
     * Between two rescues, he has his legs: a whole way to the place, if there is one by now, is walked; else the next rescue is waited for where he
     * stands. Not by parts of a way that end nearer: they led him off his column and back down to where he came from.
     */
    void tick(ServerLevel level) {
        var c = course.w.owner;
        if (level.getGameTime() - began > LIMIT) { stop(); return; }
        top = Math.max(top, c.getY());
        if (!c.getNavigation().isDone()) return;
        if (c.recovery.begun() == rescues) {
            // On a long stair the search gives the way in parts, and he may stand half up it with the rest of it in reach: no rescue starts there.
            if (++waited % 20 == 0 && c.onGround()) {
                var way = c.work.route.toCells(java.util.Set.of(to), 1);
                if (way != null) { waited = 0; CompanionMiningNavigation.walk(c, way); return; }
            }
            if (c.recovery.heldOff()) waited = 0;
            if (waited > WAIT) stop(); else c.movementIntent(to);
            return;
        }
        if (!c.onGround()) return;
        int busy = c.work.route.busyAnswers();
        var way = c.work.route.toCells(java.util.Set.of(to), 1);
        if (way == null && c.work.route.busyAnswers() != busy) return;
        boolean gained = c.getY() >= height + 1 || Math.sqrt(c.distanceToSqr(to.getCenter())) <= apart - 1;
        idle = gained ? 0 : idle + 1;
        if (idle >= IDLE) { stop(); return; }
        asked();
        if (way != null) CompanionMiningNavigation.walk(c, way);
    }

    void stop() {
        over = true; to = null;
        failedAt = course.w.owner.blockPosition();
        course.w.owner.movementIntent(null);
    }
}
