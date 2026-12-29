package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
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
    /** The share of his walking speed he backs at, and how much of that pace a foe may have and still be kept off. */
    static final double BACKWARDS = .25;
    private static final double SLOWER = .9;
    /** The speed the game's goal of a skeleton with no bow drives it at (AbstractSkeleton.meleeGoal). */
    private static final double SKELETON_RUSH = 1.2;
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
    /** The foes a «стоп» was said about are looked for and followed this far. */
    private static final double FIGHT = 24;

    private final CompanionEntity c;
    /** The player's switch «Олег держит врага на расстоянии лука». */
    boolean on = true;
    /** The foes of the fight «стоп» was said in: while one of them lives near, he does not back away. */
    private final List<Mob> stopped = new ArrayList<>();
    /** Backing away this tick. */
    boolean stepping;
    private int asked = -CALM, bladeUntil, looked = -KEEP;
    private LivingEntity lookedAt;
    /** The heading back, null when there is none; the last one taken is tried first. */
    private Vec3 way, last;
    /** Where the foe first came near: he does not back down a stairway or a slope from it, and with no player by, not far from it. */
    private Vec3 anchor;

    CompanionBowDistance(CompanionEntity c) { this.c = c; }

    /** An order of the player: one to stop or to come ends the steps back in this fight, one to fight lets them be again. */
    void ordered(String action) {
        switch (action) {
            case "stop", "wait", "follow", "come", "enter_room" -> halt();
            case "hunt_mobs", "hunt_drop", "protect" -> stopped.clear();
            default -> { }
        }
    }

    /** «Стоп», «стой», «жди», «ко мне», «за мной»: no more steps back from those he is fighting. */
    void halt() {
        stopped.clear();
        stopped.addAll(c.level().getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(FIGHT),
                mob -> mob.isAlive() && (mob.getTarget() == c || mob == c.getTarget())));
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
        // In the air of a step down or up he goes on as he went.
        boolean air = stepping && !c.onGround() && !c.isInWater();
        // Walking up to a far foe (CompanionArchery) he leaves the old start behind. Not taken anew on the way: only for a foe come near.
        if (c.distanceTo(foe) > CompanionArchery.WALK_UP_FROM) anchor = null;
        Vec3 heading = air ? last : c.onGround() && c.distanceTo(foe) < START && keepsOff(foe) ? way(foe) : null;
        if (heading == null || !(c.getMoveControl() instanceof CompanionSwimming.SwimmingMoveControl control)) {
            rest();
            return false;
        }
        c.getNavigation().stop();
        double yaw = Math.toRadians(c.getYRot()), sin = Math.sin(yaw), cos = Math.cos(yaw);
        control.back((float) (heading.z * cos - heading.x * sin), (float) (heading.x * cos + heading.z * sin));
        // The cells ahead were found clear at most a block up: what he runs into is that block.
        if (c.horizontalCollision && c.onGround()) c.getJumpControl().jump();
        stepping = true;
        return true;
    }

    void rest() {
        if (!stepping) return;
        stepping = false;
        if (c.getMoveControl() instanceof CompanionSwimming.SwimmingMoveControl control) control.stand();
    }

    private boolean keepsOff(LivingEntity foe) {
        if (anchor == null || c.tickCount - asked > CALM) {
            anchor = c.position();
            last = null;
        }
        asked = c.tickCount;
        stopped.removeIf(mob -> !mob.isAlive() || mob.distanceTo(c) > FIGHT);
        if (!on || stopped.contains(foe) || c.tickCount < bladeUntil || c.work.expedition.active() || c.isInWater()) return false;
        // Told to stand: neither following, guarding nor at a job.
        if (!c.isFollowing() && !c.isProtecting() && !c.work.isActive() && !c.gatheringLogs && !c.gatheringDirt && !c.isRoaming() && !c.combat.post.active()) return false;
        if (!(foe instanceof Mob mob) || mob.getTarget() != c || !slowMelee(mob) || foe == c.combat.defended) return false;
        var player = c.getOwnerPlayer();
        // Guarding, the foe at the player's side is met there, not drawn off.
        return player == null || !(guarding() && foe.distanceTo(player) <= BY_PLAYER)
                && !(player.getLastHurtByMob() == foe && player.tickCount - player.getLastHurtByMobTimestamp() < CALM);
    }

    /** Under the guard order: a job protects him too (CompanionEntity.enableProtectionForWork), and is not it. */
    private boolean guarding() { return c.isProtecting() && !c.work.isActive() && !c.gatheringLogs && !c.gatheringDirt; }

    /**
     * Hand to hand only, slower than he backs, no creeper (the guard has its own rule) and no boss. A mob walks at the square of its speed,
     * he backs at his speed times {@link #BACKWARDS}.
     */
    private boolean slowMelee(Mob foe) {
        double pace = foe.getAttributeValue(Attributes.MOVEMENT_SPEED) * (foe instanceof AbstractSkeleton ? SKELETON_RUSH : 1);
        return foe instanceof Monster && !(foe instanceof Creeper) && !CompanionCombat.shooter(foe) && CompanionDanger.weight(foe) < CompanionDanger.BOSS
                && pace * pace <= c.getAttributeValue(Attributes.MOVEMENT_SPEED) * BACKWARDS * SLOWER;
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

    /** The cells along the heading have a floor a block up or down at most from the last, nothing that hurts, no water, portal or hostile, and lead off the foes. */
    private boolean safe(ServerLevel level, Vec3 heading, LivingEntity foe, List<Mob> round, List<Mob> hostiles) {
        Vec3 from = c.position(), at = from;
        for (int i = 1; i <= STEPS; i++) {
            double x = from.x + heading.x * i * STEP, z = from.z + heading.z * i * STEP, y = footing(level, x, at.y, z);
            if (Double.isNaN(y)) return false;
            at = new Vec3(x, y, z);
            for (Mob other : hostiles) if (other != foe && !round.contains(other) && other.distanceToSqr(at) < OCCUPIED * OCCUPIED) return false;
        }
        if (at.y < anchor.y - 1.1) return false;
        if (at.distanceTo(foe.position()) < from.distanceTo(foe.position()) + GAIN) return false;
        for (Mob other : round) if (at.distanceTo(other.position()) < from.distanceTo(other.position()) + GAIN) return false;
        var player = c.getOwnerPlayer();
        if (player == null || c.combat.post.active()) return at.distanceTo(anchor) <= FARTHEST;
        double now = from.distanceTo(player.position()), then = at.distanceTo(player.position());
        return (then <= (guarding() ? FARTHEST_GUARDING : FARTHEST) || then < now) && (then >= BY_PLAYER || then > now);
    }

    /**
     * The height he would be at over this point coming from the height {@code y}: level, a block up or a block down; NaN where he cannot.
     * At an edge his body still rests on the higher block while its middle is past it, so either height may be the free one.
     */
    private double footing(ServerLevel level, double x, double y, double z) {
        if (floor(level, x, y, z)) {
            if (CompanionFootwork.stands(c, level, x, y, z)) return y;
            return CompanionFootwork.stands(c, level, x, y + 1, z) ? y + 1 : Double.NaN;
        }
        if (!floor(level, x, y - 1, z) || !CompanionFootwork.stands(c, level, x, y - 1, z) && !CompanionFootwork.stands(c, level, x, y, z)) return Double.NaN;
        BlockPos below = BlockPos.containing(x, y - 1 + .001, z);
        return level.getFluidState(below).isEmpty() && CompanionFootwork.harmless(level, below) ? y - 1 : Double.NaN;
    }

    /** Something to stand on right under the middle of him: at an edge his footprint alone would still rest on the last block. */
    private static boolean floor(ServerLevel level, double x, double y, double z) {
        BlockPos under = BlockPos.containing(x, y - .1, z);
        return level.hasChunkAt(under) && !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
    }
}
