package dev.aicompanion.entity;

import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/**
 * Whose his ready swing is when a zombie has just struck him and a creeper burns beside them ({@link CompanionCreeperGuard}): the creeper takes the
 * last blow that comes in time to throw it off, or a later one; not the ones before, with those the zombies killed him three times as often.
 */
final class CompanionFuseBlow {
    /** A creeper his blow has thrown back needs this many ticks to land well off, some this many blocks from where it stood. */
    private static final int THROW_TICKS = 8;
    private static final double THROW = 1.3;
    /** How far a creeper's blast hurts. */
    private static final double BLAST = 6;

    private CompanionFuseBlow() { }

    /** The creeper to strike instead of the zombie, the one nearest to blowing first; null when the swing is the zombie's. */
    static Creeper target(CompanionEntity c, List<Creeper> creepers) {
        return creepers.stream().filter(creeper -> c.creeperGuard.burns(creeper) && nextComesTooLate(c, creeper)
                        // Struck by another just now it takes no throw from his blow (LivingEntity#hurt).
                        && creeper.invulnerableTime <= CompanionCreeperGuard.HURT_HALF
                        && c.isWithinMeleeAttackRange(creeper) && c.hasLineOfSight(creeper) && !thrownAtPlayer(c, creeper))
                .max(Comparator.comparingDouble((Creeper creeper) -> creeper.getSwelling(0)).thenComparingDouble(creeper -> -c.distanceToSqr(creeper))).orElse(null);
    }

    private static boolean nextComesTooLate(CompanionEntity c, Creeper creeper) {
        return (1 - creeper.getSwelling(0)) * CompanionCreeperGuard.SWELL_TICKS < c.combat.weaponCooldownTicks() + THROW_TICKS;
    }

    /** The blow throws the creeper straight off him: where it lands a player is within its blast, and nearer to it than now. */
    private static boolean thrownAtPlayer(CompanionEntity c, Creeper creeper) {
        Vec3 off = creeper.position().subtract(c.position()).multiply(1, 0, 1).normalize(), lands = creeper.position().add(off.scale(THROW));
        return c.level().players().stream().anyMatch(player -> EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(player)
                && player.position().distanceTo(lands) < Math.min(BLAST, player.distanceTo(creeper)));
    }
}
