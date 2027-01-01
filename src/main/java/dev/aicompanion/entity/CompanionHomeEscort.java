package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * «Проводишь до дома?», «веди к даче»: the walk of go_to_place with the player beside him. Asked from afar he first comes to them, then waits for
 * one left behind. No guard order is given: a monster far off that does not care is passed by, and what goes for the two of them or
 * stands at the way is met as on any walk (CompanionCombat.comesForOwner, the blows returned, the player's defence).
 */
final class CompanionHomeEscort {
    /** Farther than FETCH from the player he does not set out to bring them home. */
    private static final int LAG = 16, REJOIN = 8, FETCH = 128, WAIT_TICKS = 20 * 60;
    private final CompanionWork work;
    private boolean leading, fetching;
    private long waitingSince = -1, seen;
    /** A blow from nearer than this is one from a foe in reach. */
    private static final int CLOSE = 3;
    /** A foe left where it is: till when, and its last blow on each of the two by then. */
    private record Left(long until, int onPlayer, int onHim) { }
    private final Map<UUID, Left> leftAlone = new HashMap<>();
    /** Taken up again after a blow from afar: once, or a shooter out of reach would hold the walk for ever. */
    private final Set<UUID> takenBack = new HashSet<>();
    private UUID chased;
    private double nearest;
    private float health;
    private long since;

    CompanionHomeEscort(CompanionWork work) { this.work = work; }

    void reset() { leading = false; fetching = false; waitingSince = -1; chased = null; leftAlone.clear(); takenBack.clear(); }

    void begin() {
        var player = work.owner.getOwnerPlayer();
        leading = true;
        fetching = player != null && work.owner.distanceToSqr(player) > LAG * LAG;
        seen = work.owner.level().getGameTime();
    }

    /** The walk goes on led, the player met behind a portal: one who has run ahead is not gone after. */
    void follow() { begin(); fetching = false; waitingSince = -1; }

    private boolean active() { return leading && work.job == CompanionWork.Job.PLACE; }

    /** A walk he leads of any kind: a foe out of reach is left where it is on it. */
    private boolean leads() { return active() || work.isActive() && (work.job == CompanionWork.Job.COURSE || work.job == CompanionWork.Job.GUIDE); }

    /** Each tick of the order, before its time is judged: what held the work off (a fight on the way) is not the order's time. */
    void keepTime(ServerLevel level) {
        if (!active()) return;
        long now = level.getGameTime(), away = now - seen - 1;
        seen = now;
        if (away <= 0) return;
        work.credit(away);
        // The seconds of a fight are no seconds without coming closer: the walk is measured anew after it.
        if (away > 20) work.owner.travel().reset();
    }

    /**
     * A foe of this walk he got no nearer to, nor hurt, for CompanionWork.CHASE_TICKS: out of reach, left where it is, for as long as
     * the guard order leaves one (CompanionGuardWatch.GIVE_UP_TICKS) or till it strikes the player or him again.
     */
    boolean passes(LivingEntity foe) {
        if (foe == null || !leads()) return false;
        var c = work.owner;
        var player = c.getOwnerPlayer();
        long now = c.level().getGameTime();
        Left left = leftAlone.get(foe.getUUID());
        if (left != null) {
            if (now < left.until() && !struckAgain(foe, player, left.onPlayer()) && !struckAgain(foe, c, left.onHim())) return true;
            leftAlone.remove(foe.getUUID());
            // Measured anew: the old count of seconds without coming closer would leave it again at once.
            if (foe.getUUID().equals(chased)) chased = null;
        }
        if (foe != c.getTarget()) return false;
        double distance = c.distanceToSqr(foe);
        if (!foe.getUUID().equals(chased) || distance + .5 < nearest || foe.getHealth() < health) {
            chased = foe.getUUID();
            nearest = distance;
            health = foe.getHealth();
            since = now;
            return false;
        }
        if (now - since <= CompanionWork.CHASE_TICKS) return false;
        leftAlone.put(chased, new Left(now + CompanionGuardWatch.GIVE_UP_TICKS, blow(player, foe), blow(c, foe)));
        return true;
    }

    /** When the foe last struck this one, by the struck one's own clock. */
    private static int blow(LivingEntity struck, LivingEntity foe) {
        return struck != null && struck.getLastHurtByMob() == foe ? struck.getLastHurtByMobTimestamp() : Integer.MIN_VALUE;
    }

    private boolean struckAgain(LivingEntity foe, LivingEntity struck, int before) {
        int at = blow(struck, foe);
        return at != Integer.MIN_VALUE && at != before && (foe.distanceToSqr(struck) <= CLOSE * CLOSE || takenBack.add(foe.getUUID()));
    }

    /** True while this tick of the walk is not to be walked: the player to fetch or to wait for, or the walk just ended. */
    boolean holds(ServerLevel level, BlockPos goal) {
        if (!leading) return false;
        var c = work.owner;
        var player = c.getOwnerPlayer();
        if (player == null || player.level() != level || !player.isAlive()) {
            work.finish(false, CompanionTravelText.APART);
            return true;
        }
        double apart = Math.sqrt(c.distanceToSqr(player));
        if (fetching) {
            if (apart > FETCH) {
                work.finish(false, "Ты слишком далеко. Подойди ко мне, тогда провожу.");
                return true;
            }
            if (apart > REJOIN) {
                c.workStatus(work.placeHome || "дом".equalsIgnoreCase(work.placeName) ? "Иду к тебе, потом домой." : "Иду к тебе, потом поведу.");
                if (work.route.follow(player.blockPosition(), 4) == CompanionTravel.Step.FAILED)
                    work.finish(false, "Не могу до тебя дойти. Подойди ко мне, тогда провожу.");
                return true;
            }
            fetching = false;
            work.route.stop();
            c.travel().reset();
        }
        // One who has run ahead is not waited for, nor one past the place: that one has the place nearer than him.
        double playersWay = player.distanceToSqr(goal.getCenter());
        boolean behind = apart > (waitingSince < 0 ? LAG : REJOIN)
                && playersWay > c.distanceToSqr(goal.getCenter()) && playersWay > apart * apart;
        if (!behind) {
            waitingSince = -1;
            return false;
        }
        if (waitingSince < 0) {
            waitingSince = level.getGameTime();
            work.route.stop();
            c.travel().reset();
            c.workStatus(CompanionTravelText.KEEP_UP);
        }
        work.credit(1);
        work.progress.waiting();
        c.getLookControl().setLookAt(player, 30, 30);
        if (level.getGameTime() - waitingSince > WAIT_TICKS) work.finish(false, CompanionTravelText.LEFT_BEHIND);
        return true;
    }
}
