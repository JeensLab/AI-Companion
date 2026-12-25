package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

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
    /** The shooters the cover found no way to, and till which tick of his the melee goal does not walk at them. */
    private final java.util.Map<LivingEntity, Integer> outOfReach = new java.util.WeakHashMap<>();

    CompanionShooters(CompanionEntity c) { this.c = c; }

    /** Every hit that hurt him, as his own hurt() saw it, without a line in CompanionEntity (its size is budgeted). */
    @SubscribeEvent
    public static void hurt(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof CompanionEntity c) c.waterBucket.shooters.hit(event.getSource());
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

    void outOfReach(LivingEntity from, int ticks) { outOfReach.put(from, c.tickCount + ticks); }

    /** The same from now, if it is still so: the wait in the cover is over, and he does not walk straight back at it. */
    void stillOutOfReach(LivingEntity from, int ticks) { outOfReach.computeIfPresent(from, (who, till) -> c.tickCount + ticks); }

    /** The way to it, or an arrow of his, has been found since. */
    void inReach(LivingEntity from) { outOfReach.remove(from); }

    /** A shooter there is no way to, not in the blade's reach: a walk at it only goes further under its fire. */
    boolean keptFrom(LivingEntity target) {
        Integer till = outOfReach.get(target);
        return till != null && c.tickCount < till && !c.isWithinMeleeAttackRange(target);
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
