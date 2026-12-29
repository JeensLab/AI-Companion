package dev.aicompanion.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The guard order («охраняй меня»): he watches the blocks around the player, not around himself, and goes for the hostile
 * mob nearest to the PLAYER, so that it is met on its way and does not reach him. A creeper stays the business of
 * CompanionCreeperGuard: it is a target only while the guard-order rule of CompanionCombat.isThreateningOwner takes it.
 * With a post ({@link CompanionPost}) the middle of the watch is that place, not the player, and the watch is narrower.
 */
final class CompanionGuardWatch extends Goal {
    /** How far from the player a mob is still watched, and how far a fight may take him from the player. */
    static final int GUARD_WATCH = 50;
    /** A new look at the mobs around the player every so many ticks, never every tick. */
    private static final int SCAN_INTERVAL = 10;
    /** A mob takes the target over from the current one only when it is this much nearer to the player: no flapping between two. */
    private static final double SWITCH_MARGIN = 2.0D;
    /** The target is let go after this long unseen by him and by the player, like the game's own target goals do. */
    private static final int UNSEEN_TICKS = 60;
    /** Outside a guard order a fight lets him go when he and the mob are both this far from the player. */
    private static final int STRAY_SELF = 16, STRAY_ENEMY = 14;

    /** A mob he could not get any closer to (or hurt) for CompanionWork.CHASE_TICKS is not taken again for this long, like an animal of a hunt. */
    static final int GIVE_UP_TICKS = 20 * 30;

    private final CompanionEntity c;
    private Mob chosen;
    private int nextScan;
    private int lastSeen;
    private final Map<UUID, Long> givenUp = new HashMap<>();
    private double bestDistance;
    private float bestHealth;
    private long progressSince;

    CompanionGuardWatch(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.TARGET)); }

    /** The disengage rule of a fight for the player; a guard order widens it to the watch (a hunt keeps its own range). */
    static boolean strayed(CompanionEntity c, ServerPlayer owner, LivingEntity target) {
        if (c.combat.post.arrived()) return c.combat.post.strayed(target);
        boolean watching = watching(c);
        double self = watching ? GUARD_WATCH : STRAY_SELF, enemy = watching ? GUARD_WATCH : STRAY_ENEMY;
        return c.distanceToSqr(owner) > self * self && target.distanceToSqr(owner) > enemy * enemy;
    }

    /** The target is the guard order's own pick (the monster nearest to the player), not one met for another reason. */
    boolean holds(LivingEntity target) { return chosen != null && chosen == target; }

    /** The guard order picks his target: the monster nearest to the player. */
    static boolean watching(CompanionEntity c) { return (c.guardByPlayer() && c.protecting || c.combat.post.active()) && !c.work.isHunting(); }

    @Override public boolean canUse() {
        if (!watching(c) || c.inventoryViewers != 0 || c.tickCount < nextScan) return false;
        nextScan = c.tickCount + SCAN_INTERVAL;
        chosen = nearestToMiddle();
        return chosen != null;
    }

    @Override public void start() {
        lastSeen = c.tickCount;
        trackProgress();
        c.setTarget(chosen);
    }

    @Override public boolean canContinueToUse() {
        Vec3 middle = middle();
        if (!watching(c) || middle == null || chosen == null || c.getTarget() != chosen || !eligible(middle, chosen)) return false;
        if (sees(chosen)) lastSeen = c.tickCount;
        return c.tickCount - lastSeen <= UNSEEN_TICKS && !unreachable();
    }

    /** Every tick: no step nearer and no wound for CHASE_TICKS means no way to it (a lone block, a ledge, a pit); it is let go and left for a while. */
    private boolean unreachable() {
        if (c.inventoryViewers != 0) { progressSince = c.level().getGameTime(); return false; }
        double distance = c.distanceToSqr(chosen);
        if (distance + .5 < bestDistance || chosen.getHealth() < bestHealth) {
            bestDistance = distance;
            bestHealth = chosen.getHealth();
            progressSince = c.level().getGameTime();
        }
        if (c.level().getGameTime() - progressSince <= CompanionWork.CHASE_TICKS) return false;
        givenUp.put(chosen.getUUID(), c.level().getGameTime() + GIVE_UP_TICKS);
        c.getNavigation().stop();
        return true;
    }

    private void trackProgress() {
        bestDistance = c.distanceToSqr(chosen);
        bestHealth = chosen.getHealth();
        progressSince = c.level().getGameTime();
    }

    @Override public void tick() {
        Vec3 middle = middle();
        if (middle == null || c.tickCount < nextScan) return;
        nextScan = c.tickCount + SCAN_INTERVAL;
        Mob nearest = nearestToMiddle();
        if (nearest == null || nearest == chosen || Math.sqrt(nearest.distanceToSqr(middle)) + SWITCH_MARGIN >= Math.sqrt(chosen.distanceToSqr(middle))) return;
        chosen = nearest;
        lastSeen = c.tickCount;
        trackProgress();
        c.setTarget(nearest);
    }

    @Override public void stop() {
        if (c.getTarget() == chosen) c.setTarget(null);
        chosen = null;
        nextScan = 0;
    }

    /** The post, or else the player he guards; null with neither here. */
    private Vec3 middle() {
        Vec3 post = c.combat.post.center();
        if (post != null) return post;
        ServerPlayer owner = c.getOwnerPlayer();
        return owner == null || owner.isSpectator() ? null : owner.position();
    }

    private Mob nearestToMiddle() {
        Vec3 middle = middle();
        if (middle == null) return null;
        long now = c.level().getGameTime();
        givenUp.values().removeIf(until -> until < now);
        double reach = c.combat.post.active() ? CompanionPost.WATCH : GUARD_WATCH;
        return c.level().getEntitiesOfClass(Mob.class, new AABB(middle, middle).inflate(reach), mob -> !givenUp.containsKey(mob.getUUID()) && eligible(middle, mob))
                .stream().sorted(Comparator.comparingDouble(mob -> mob.distanceToSqr(middle))).filter(this::sees).findFirst().orElse(null);
    }

    /** Who may be the target, at the start and all through the fight; a creeper only while the guard-order threat rule takes it. */
    private boolean eligible(Vec3 middle, Mob mob) {
        boolean posted = c.combat.post.active();
        // A new target only from within the post's watch; the one taken is kept as far as the leash.
        double reach = !posted ? GUARD_WATCH : mob == c.getTarget() ? CompanionPost.LEASH : CompanionPost.WATCH;
        if (!CompanionCombat.hostile(mob) || mob.distanceToSqr(middle) > reach * reach || !c.canAttack(mob) || c.combat.shutOutBelow(mob)
                || c.waterBucket.shooters.keptFrom(mob) || c.combat.givenUp(mob)) return false;
        // At a post a spider in the dark is a monster: with the player away it is set on nobody.
        if (!(mob instanceof Creeper)) return c.combat.fairTarget(mob, c.combat.provokes(mob)
                || posted && mob instanceof Spider && mob.getLightLevelDependentMagicValue() < .5F);
        return posted ? c.combat.fightsCreeper(mob) && c.combat.fairTarget(mob, false) : c.combat.isThreateningOwner(mob);
    }

    /** By the player's eyes too, but not at a post: what the player sees there he may not. */
    private boolean sees(LivingEntity mob) {
        ServerPlayer owner = c.combat.post.active() ? null : c.getOwnerPlayer();
        return c.hasLineOfSight(mob) || owner != null && owner.hasLineOfSight(mob);
    }
}
