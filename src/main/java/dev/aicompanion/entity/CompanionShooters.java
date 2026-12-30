package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The mobs whose projectiles hit him lately, noted at the moment of the hit: the game keeps only the last damage source, and a fire tick or a
 * burning floor (a blaze's fireball sets both) replaces it ten ticks after the shot (CompanionCover looks for a shooter later than that).
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID)
public final class CompanionShooters {
    /** No more shooters than these are kept (a spawner has a few blazes); the oldest goes. */
    static final int MAX = 4;
    /** A shooter that has not hit him for this long is forgotten. */
    private static final int KEEP = 200;

    private record Shot(LivingEntity by, int at) {}

    private final CompanionEntity c;
    /** The newest first. */
    private final List<Shot> shots = new ArrayList<>(MAX + 1);
    private int last = -1000;
    /** Till which tick of his he does not walk at a shooter, where it was when no way to it was found, and when that was asked. */
    private record Kept(int till, BlockPos at, int asked) {}
    private final java.util.Map<LivingEntity, Kept> outOfReach = new java.util.WeakHashMap<>();
    /** A shooter this far (blocks squared) from there is not the one found beyond reach; a bobbing blaze is. */
    private static final int MOVED = 4;
    /** A way to a marked shooter is asked no sooner than this after the last answer; none found, the mark holds for this long (ticks). */
    private static final int ASK = 40, RENEW = 200;
    /** Asks for a way to a shooter anew (CompanionCover, which sets this): null when it cannot be told in this tick. */
    java.util.function.Function<LivingEntity, Boolean> way;
    /** His tick of the last such question: one a tick, a way search costs too much to ask several in one. */
    private int askedAt = -1;

    CompanionShooters(CompanionEntity c) { this.c = c; }

    /** Every hit that hurt him, as his own hurt() saw it, without a line in CompanionEntity (its size is budgeted). */
    @SubscribeEvent
    public static void hurt(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof CompanionEntity c) c.waterBucket.shooters.hit(event.getSource());
    }

    /** A shot his shield took is a shot at him all the same: else he stands behind it, unhurt by it, in whatever burns under him. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void blocked(LivingShieldBlockEvent event) {
        if (event.getEntity() instanceof CompanionEntity c && event.getBlocked()) c.waterBucket.shooters.hit(event.getDamageSource());
    }

    /** A hit of his: a mob's projectile is noted. The player's stray arrow is forgiven (CompanionFairFightTests), a mob's blow is no shot. */
    void hit(DamageSource source) {
        if (c.level().isClientSide || !(source.getDirectEntity() instanceof Projectile) || !(source.getEntity() instanceof LivingEntity from)
                || from == c || from instanceof net.minecraft.world.entity.player.Player) return;
        shots.removeIf(shot -> shot.by == from);
        shots.add(0, new Shot(from, c.tickCount));
        if (shots.size() > MAX) shots.remove(MAX);
        last = c.tickCount;
    }

    void outOfReach(LivingEntity from, int ticks) { outOfReach.put(from, new Kept(c.tickCount + ticks, from.blockPosition(), c.tickCount)); }

    /** Held back like one beyond reach till asked about, which the next {@link #keptFrom} does; a mark it has already stays. */
    void suspect(LivingEntity from) { outOfReach.putIfAbsent(from, new Kept(c.tickCount, from.blockPosition(), c.tickCount - ASK)); }

    /** The same from now, if it is still so: the wait in the cover is over, and he does not walk straight back at it. */
    void stillOutOfReach(LivingEntity from, int ticks) { outOfReach.computeIfPresent(from, (who, kept) -> new Kept(c.tickCount + ticks, kept.at, kept.asked)); }

    /** Marked so; no way is asked for. */
    boolean beyondReach(LivingEntity from) { return outOfReach.containsKey(from); }

    /** The way to it, or an arrow of his, has been found since. */
    void inReach(LivingEntity from) { outOfReach.remove(from); }

    /**
     * A shooter there is no way to: a walk at it only goes further under its fire. Once in the blade's reach it is a foe as any other.
     * The time out, or gone from where it was (jumped down, moved on), a way is asked for once: none, and the mark holds on, else the
     * next hit would find him walking back under its fire.
     */
    boolean keptFrom(LivingEntity target) {
        Kept kept = target == null ? null : outOfReach.get(target);
        if (kept == null) return false;
        if (target.isAlive() && !c.isWithinMeleeAttackRange(target)) {
            if (c.tickCount < kept.till && target.blockPosition().distSqr(kept.at) <= MOVED || c.tickCount - kept.asked < ASK) return true;
            if (askedAt == c.tickCount) return true;
            askedAt = c.tickCount;
            Boolean found = way.apply(target);
            if (found == null) return true;
            if (!found) {
                outOfReach(target, RENEW);
                return true;
            }
        }
        outOfReach.remove(target);
        return false;
    }

    /**
     * The hunt's target is such a shooter: he does not walk at it, steps out of a fire under him, and the time counts towards giving
     * the hunt up, shot at again or not.
     */
    void holdBack(ServerLevel level) {
        c.movementIntent(null);
        c.getNavigation().stop();
        BlockPos at = c.blockPosition();
        if (level.getBlockState(at).is(BlockTags.FIRE)) for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = at.relative(side);
            if (!CompanionExtinguish.standable(level, next)) continue;
            c.getMoveControl().setWantedPosition(next.getX() + .5, next.getY(), next.getZ() + .5, 1);
            break;
        }
        c.work.hunting.underFire();
    }

    /** The tick of the last projectile of a mob that hit him. */
    int tick() { return last; }

    /** The shooter of the last such hit, alive or not. */
    LivingEntity latest() { return shots.isEmpty() ? null : shots.get(0).by; }

    /** The living shooters that hit him within {@code window} ticks, the newest first. */
    List<LivingEntity> within(int window) {
        shots.removeIf(shot -> !shot.by.isAlive() || c.tickCount - shot.at > KEEP);
        List<LivingEntity> found = new ArrayList<>(shots.size());
        for (Shot shot : shots) if (c.tickCount - shot.at <= window) found.add(shot.by);
        return found;
    }
}
