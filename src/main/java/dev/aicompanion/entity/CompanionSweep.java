package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.neoforge.common.ItemAbilities;

/**
 * The sweep of his sword (Oleg 01.12–02.12, task 26), by {@code Player.attack}'s rules: a blow from the ground, not sprinting, with a sword
 * also takes 1 + {@code SWEEPING_DAMAGE_RATIO} × the weapon's damage, with its enchantments, from those beside the target and within his
 * reach, knocks them back 0.4, and plays the sweep's sound and sparks. A crit is dealt in a fall, so it never sweeps. Unlike a player's, it
 * spares all but foes he may fight (Oleg 02.12): the player, villagers, pets, animals, a neutral mob not after them; and a creeper, which a
 * hit wakes beside the player. Looked for only when a blow lands; a foe it kills counts for an order like one his blow kills.
 * The sweep goes towards the target, not along his body's turn, which may lag his look by 75°.
 * ponytail: no walking-pace check — Player.attack's walkDist step is always 0 at his blow (dealt in serverAiStep, before
 * this tick's move), and his speed attribute is three times a player's; a charging blow sweeps too. Upgrade: compare
 * the last tick's horizontal movement with a walking step if a sweep on the run looks wrong in game.
 */
final class CompanionSweep {
    /** {@code Player.entityInteractionRange}: the sweep takes nobody farther from him, centre to centre as the game measures it. */
    private static final double REACH = 3;

    private CompanionSweep() { }

    /** After his blow at the target landed. */
    static void after(CompanionEntity c, LivingEntity target) {
        ItemStack sword = c.getMainHandItem();
        if (!c.onGround() || c.isSprinting() || !sword.canPerformAction(ItemAbilities.SWORD_SWEEP) || !(c.level() instanceof ServerLevel level)) return;
        float blow = 1 + (float) (c.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO) * c.getAttributeValue(Attributes.ATTACK_DAMAGE));
        DamageSource source = c.damageSources().mobAttack(c);
        double dx = target.getX() - c.getX(), dz = target.getZ() - c.getZ(), length = Math.max(1e-4, Math.sqrt(dx * dx + dz * dz));
        dx /= length;
        dz /= length;
        int swept = 0;
        for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(1, .25, 1), foe -> foe != c && foe != target
                && foe instanceof Enemy && !(foe instanceof Creeper) && !c.isAlliedTo(foe) && c.distanceToSqr(foe) < REACH * REACH
                && c.combat.fairTarget(foe, c.combat.provokes(foe)))) {
            foe.knockback(.4, -dx, -dz);
            if (foe.hurt(source, EnchantmentHelper.modifyDamage(level, sword, foe, source, blow))) c.work.hitEnemy(foe);
            EnchantmentHelper.doPostAttackEffects(level, foe, source);
            swept++;
        }
        level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, c.getSoundSource(), 1F, 1F);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, c.getX() + dx, c.getY(.5), c.getZ() + dz, 0, dx, 0, dz, 0);
        if (swept > 0) CompanionDiagnostics.event(c.diagnosticTrace(), "melee_sweep", "target", target.getUUID(), "swept", swept);
    }
}
