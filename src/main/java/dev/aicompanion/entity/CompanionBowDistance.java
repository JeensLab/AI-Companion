package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * With the bow he keeps a slow foe of hand to hand off, as a player does: steps back facing it and goes on shooting. Only a foe that is
 * after him and slower than he is, and only while the few cells behind him are safe; else the bow and the blade change hands as before
 * ({@link CompanionArchery}). Never on a mine trip, never leading a foe off the player or onto him.
 */
final class CompanionBowDistance {
    /**
     * A foe nearer than this is backed away from; with the bow out it may come to {@link #CLOSEST} before the blade comes out. Not 7: he holds
     * the foe at this distance, and at 7 a walking zombie steps over the arrow between two of its ticks, shot after shot (the game does not
     * count a hit for an arrow that begins a tick inside the body).
     */
    private static final double START = 8, CLOSEST = 2.5;
    /** A foe this much of his speed or faster cannot be kept off. */
    private static final double SLOWER = .9;
    /** How far from the player a step may take him (guarding: nearer), and how near the player it may bring the foe's quarry. */
    private static final double FARTHEST = 16, FARTHEST_GUARDING = 6, BY_PLAYER = 4;
    /** Foes this near count as round him; two of them more than 120 degrees apart surround him. */
    private static final double ROUND = 12, APART = -.5;
    /** The cells looked at behind him (three blocks: room for a blow or two that knocks him back), how much farther from each foe the end of them must be, and how near another hostile spoils them. */
    private static final double STEP = .5, GAIN = 1, OCCUPIED = 2.5;
    private static final int STEPS = 6;
    private static final double[] TURNS = {0, Math.PI / 4, -Math.PI / 4};
    /** The way back is kept this many ticks; after giving the bow up he stays with the blade this long; this long unasked, a fight is over. */
    private static final int KEEP = 5, BLADE = 40, CALM = 100;

    private final CompanionEntity c;
    /** The player's switch «Олег держит врага на расстоянии лука». */
    boolean on = true;
    private boolean halted;
    /** Backing away this tick. */
    boolean stepping;
    private int asked = -CALM, bladeUntil, looked = -KEEP;
    private LivingEntity lookedAt;
    /** The heading back, null when there is none; the last one taken is tried first. */
    private Vec3 way, last;
    /** Where the fight began: he does not back down a stairway or a slope from it, and with no player by, not far from it. */
    private Vec3 anchor;

    CompanionBowDistance(CompanionEntity c) { this.c = c; }

    /** «Стоп», «стой», «жди», «ко мне», «за мной»: no more steps back in this fight. */
    void halt() {
        halted = true;
        asked = c.tickCount;
        rest();
    }

    /** The bow keeps this foe though it is inside the usual blade distance: there is a way back from it. */
    boolean holdsBow(LivingEntity foe, double distance, boolean aiming) {
        return distance >= (aiming ? CLOSEST : CompanionArchery.BLADE_RANGE) && keepsOff(foe) && way(foe) != null;
    }

    /** The bow was given up for the blade: it stays, or a blow that knocks the foe back would swap them again. */
    void gaveUp() { bladeUntil = c.tickCount + BLADE; }

    /** One tick of backing away; false when he is to stand. */
    boolean step(LivingEntity foe) {
        Vec3 heading = c.onGround() && keepsOff(foe) && c.distanceTo(foe) < START ? way(foe) : null;
        if (heading == null) {
            rest();
            return false;
        }
        c.getNavigation().stop();
        double yaw = Math.toRadians(c.getYRot()), sin = Math.sin(yaw), cos = Math.cos(yaw);
        c.getMoveControl().strafe((float) (heading.z * cos - heading.x * sin), (float) (heading.x * cos + heading.z * sin));
        stepping = true;
        return true;
    }

    /** The move control lets the sideways push die away only slowly. */
    void rest() {
        if (!stepping) return;
        stepping = false;
        c.setXxa(0);
        c.setZza(0);
    }

    private boolean keepsOff(LivingEntity foe) {
        if (anchor == null || c.tickCount - asked > CALM) {
            halted = false;
            anchor = c.position();
            last = null;
        }
        asked = c.tickCount;
        if (!on || halted || c.tickCount < bladeUntil || c.work.expedition.active() || c.isInWater()) return false;
        // Told to stand: neither following, guarding nor at a job.
        if (!c.isFollowing() && !CompanionGuardWatch.watching(c) && !c.work.isActive() && !c.gatheringLogs && !c.gatheringDirt && !c.isRoaming()) return false;
        if (!(foe instanceof Mob mob) || mob.getTarget() != c || !slowMelee(mob) || foe == c.combat.defended) return false;
        var player = c.getOwnerPlayer();
        // Guarding, the foe at the player's side is met there, not drawn off.
        return player == null || !(CompanionGuardWatch.watching(c) && foe.distanceTo(player) <= BY_PLAYER)
                && !(player.getLastHurtByMob() == foe && player.tickCount - player.getLastHurtByMobTimestamp() < CALM);
    }

    /** Hand to hand only, slower than he is, no creeper (the guard has its own rule) and no boss. */
    private boolean slowMelee(Mob foe) {
        return foe instanceof Monster && !(foe instanceof Creeper) && !CompanionCombat.shooter(foe) && CompanionDanger.weight(foe) < CompanionDanger.BOSS
                && foe.getAttributeValue(Attributes.MOVEMENT_SPEED) <= c.getAttributeValue(Attributes.MOVEMENT_SPEED) * SLOWER;
    }

    private Vec3 way(LivingEntity foe) {
        if (foe != lookedAt || c.tickCount - looked >= KEEP) {
            lookedAt = foe;
            looked = c.tickCount;
            way = c.level() instanceof ServerLevel level ? look(level, foe) : null;
            if (way != null) last = way;
        }
        return way;
    }

    private Vec3 look(ServerLevel level, LivingEntity foe) {
        List<Mob> hostiles = level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(ROUND + STEPS * STEP),
                mob -> mob.isAlive() && CompanionCombat.hostile(mob));
        List<Mob> round = hostiles.stream().filter(mob -> mob != foe && c.distanceTo(mob) < ROUND && !CompanionCombat.shooter(mob) && c.hasLineOfSight(mob)).toList();
        for (Mob other : round) {
            // A creeper or a quick one at hand: not the time to walk backwards.
            if (!slowMelee(other) || flat(other).dot(flat(foe)) < APART) return null;
            for (Mob third : round) if (flat(other).dot(flat(third)) < APART) return null;
        }
        Vec3 away = flat(foe).scale(-1);
        if (away.lengthSqr() < .5) return null;
        if (last != null && last.dot(away) > .7 && safe(level, last, foe, round, hostiles)) return last;
        for (double turn : TURNS) {
            Vec3 heading = away.yRot((float) turn);
            if (safe(level, heading, foe, round, hostiles)) return heading;
        }
        return null;
    }

    /** The level direction from him to the mob. */
    private Vec3 flat(LivingEntity mob) { return mob.position().subtract(c.position()).multiply(1, 0, 1).normalize(); }

    /** The cells along the heading have a floor no more than a block down, nothing that hurts, no water and no hostile, and lead off the foes. */
    private boolean safe(ServerLevel level, Vec3 heading, LivingEntity foe, List<Mob> round, List<Mob> hostiles) {
        Vec3 from = c.position(), at = from;
        for (int i = 1; i <= STEPS; i++) {
            double x = from.x + heading.x * i * STEP, z = from.z + heading.z * i * STEP, y = at.y;
            if (!floor(level, x, y, z)) y--;
            if (!floor(level, x, y, z) || !CompanionFootwork.stands(c, level, x, y, z)) return false;
            at = new Vec3(x, y, z);
            for (Mob other : hostiles) if (other != foe && !round.contains(other) && other.distanceToSqr(at) < OCCUPIED * OCCUPIED) return false;
        }
        if (at.y < anchor.y - 1.1) return false;
        if (at.distanceTo(foe.position()) < from.distanceTo(foe.position()) + GAIN) return false;
        for (Mob other : round) if (at.distanceTo(other.position()) < from.distanceTo(other.position()) + GAIN) return false;
        var player = c.getOwnerPlayer();
        if (player == null) return at.distanceTo(anchor) <= FARTHEST;
        double now = from.distanceTo(player.position()), then = at.distanceTo(player.position());
        return (then <= (CompanionGuardWatch.watching(c) ? FARTHEST_GUARDING : FARTHEST) || then < now) && (then >= BY_PLAYER || then > now);
    }

    /** Something to stand on right under the middle of him: at an edge his footprint alone would still rest on the last block. */
    private static boolean floor(ServerLevel level, double x, double y, double z) {
        BlockPos under = BlockPos.containing(x, y - .1, z);
        return level.hasChunkAt(under) && !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
    }
}
