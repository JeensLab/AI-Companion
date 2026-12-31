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

    private final CompanionCourse course;
    /** The place before the portal while a rescue is asked for or runs; null: he walks. */
    private BlockPos to;
    private boolean over, last;
    private int rescues, waited, idle;
    private long began;
    /** Where the last climb was broken off; not saved: after a load the steps are gone round from first. */
    private BlockPos brokenOff;
    private double from, top, nearest;

    CompanionPortalClimb(CompanionCourse course) { this.course = course; }

    void reset() {
        if (began != 0 && !over) brokenOff = course.w.owner.blockPosition();
        to = null; over = last = false; began = 0;
    }
    boolean on() { return to != null; }
    /** A rescue towards this place is this climb: he may bridge and tunnel for it. */
    boolean leadsTo(BlockPos place) { return to != null && to.equals(place); }
    /** It ended short of the portal and nothing is left to try: he went up, and from there no way round is looked for, or the way round was tried before it. */
    boolean ended() { return over && (last || top - from >= 2); }

    /** No way on foot was found from here, {@code last}: nor one round; true when it is climbed for. Once begun, it goes on at the portal's height too: a bridge may be what is left. */
    boolean begin(ServerLevel level, BlockPos portal, boolean last) {
        var c = course.w.owner;
        if (over || began == 0 && portal.getY() - c.getY() < (last || c.recovery.raised(c.blockPosition().below()) || brokenOff != null && brokenOff.closerThan(c.blockPosition(), 2) ? LOW : HIGH)) return false;
        this.last |= last;
        to = c.portals.entry(level, portal);
        double apart = Math.sqrt(c.distanceToSqr(to.getCenter()));
        if (began == 0) { began = level.getGameTime(); from = top = c.getY(); nearest = apart; idle = 0; }
        rescues = c.recovery.begun(); waited = 0;
        return true;
    }

    /** Between two rescues, he has his legs: the next one is waited for, or after one that brought him on he looks for the way on foot anew. */
    void tick(ServerLevel level) {
        var c = course.w.owner;
        if (level.getGameTime() - began > LIMIT) { stop(); return; }
        if (c.recovery.begun() == rescues) {
            if (++waited > WAIT) stop(); else c.movementIntent(to);
            return;
        }
        double apart = Math.sqrt(c.distanceToSqr(to.getCenter()));
        boolean gained = c.getY() >= top + 1 || apart <= nearest - 1;
        top = Math.max(top, c.getY()); nearest = Math.min(nearest, apart);
        if (gained) { idle = 0; to = null; c.movementIntent(null); }
        else if (++idle >= IDLE) stop();
        else { rescues = c.recovery.begun(); waited = 0; }
    }

    private void stop() { over = true; to = null; course.w.owner.movementIntent(null); }
}
