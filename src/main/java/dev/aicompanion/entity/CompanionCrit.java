package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;

/**
 * A player's critical hit (Oleg 01.12–02.12, task 25): with the blade ready and one or two foes on him he jumps and strikes in the fall, and a
 * blow dealt falling is the player's crit — the weapon's damage ×1.5 before its enchantments, the crit sparks and sound ({@link #strike}).
 * No jump at a crowd of three (two when he is wounded), with a creeper about, by a drop or lava, in water or under a low ceiling. Checked once a blow, not every tick.
 */
final class CompanionCrit {
    /** A jump lands in about twelve ticks: the blow waits for its fall that long and no more. */
    private static final int FALL_TICKS = 14;
    /** The ticks from the jump to the start of its fall: he leaves the ground this long before the blade is ready, so the blow waits for nothing. */
    private static final int RISE = 6;
    /** How near a foe counts towards the crowd, how many make one, how far a drop round him may go before it is an edge, the room his head needs. */
    private static final double CROWD_RANGE = 5, HEADROOM = 1.3;
    /** How far off the foe may be when he leaves the ground: about where the step back between blows leaves him, a stride out of its reach. */
    private static final double APPROACH = 3.5;
    private static final int CROWD = 3, DROP = 2, AROUND = 2;
    /** The crit's half again on the weapon's damage, for the one blow ({@link #strike}): Player.attack multiplies before the enchantments. */
    private static final AttributeModifier DAMAGE = new AttributeModifier(ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "crit"), .5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private final CompanionEntity c;
    /** «Олег бьёт критами (прыжок)» in «Поведение»: the player's switch, not saved. */
    boolean on = true;
    private int jumpedAt = Integer.MIN_VALUE / 2;
    /** Till this tick the blow coming is dealt from the ground: the jump for it was refused, and the place is not looked over again every tick. */
    private int refusedUntil = Integer.MIN_VALUE / 2;

    CompanionCrit(CompanionEntity c) { this.c = c; }


    /**
     * The blow he is about to deal waits: he jumps for it now, the blade ready in {@code wait} ticks or fewer, or he is still rising from the jump.
     * A jump that has not lifted him (he is on the ground again within its time) is not tried again for this blow: it goes from the ground.
     */
    boolean holds(Entity target, int wait) {
        boolean jumping = c.tickCount - jumpedAt <= FALL_TICKS;
        if (!c.onGround()) return jumping && c.fallDistance <= 0 && !c.isInWater();
        if (jumping || !on || wait > RISE || c.tickCount <= refusedUntil || c.distanceToSqr(target) > APPROACH * APPROACH || !(c.level() instanceof ServerLevel level)) return false;
        if (!fits(level, target)) { refusedUntil = c.tickCount + wait; return false; }
        c.getJumpControl().jump();
        jumpedAt = c.tickCount;
        return true;
    }

    /** His blow at the foe; dealt in a fall, it is a player's crit: the weapon's damage ×1.5, its enchantments added on top as Player.attack does. */
    boolean strike(Entity target) {
        var damage = c.getAttribute(Attributes.ATTACK_DAMAGE);
        boolean crit = lands(target) && !damage.hasModifier(DAMAGE.id()), hit;
        if (crit) damage.addTransientModifier(DAMAGE);
        try { hit = c.doHurtTarget(target); } finally { if (crit) damage.removeModifier(DAMAGE); }
        if (hit && crit && c.level() instanceof ServerLevel server) {
            server.getChunkSource().broadcast(c, new ClientboundAnimatePacket(target, ClientboundAnimatePacket.CRITICAL_HIT));
            server.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, c.getSoundSource(), 1F, 1F);
            CompanionDiagnostics.event(c.diagnosticTrace(), "melee_crit", "target", target.getUUID(), "jumped", jumped(), "foes", foes(server));
        }
        return hit;
    }

    /** Whether he is in the fall of a jump of his own for a crit (the journal tells it from a fall off a step). */
    boolean jumped() { return c.tickCount - jumpedAt <= FALL_TICKS; }

    /**
     * The foes about him that count towards a crowd — any enemy mob: slimes, hoglins, phantoms too — a creeper as many as make one; and one
     * coming for him from as far as his column looks ({@link CompanionHighGround}): jumping at two while two more come on, he is off the
     * ground when the column should go up, and they are on him first.
     */
    int foes(ServerLevel level) {
        int foes = 0;
        for (Mob foe : level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(CompanionHighGround.LOOKOUT), foe -> foe.isAlive() && foe instanceof Enemy
                && (foe.getTarget() == c || c.distanceToSqr(foe) <= CROWD_RANGE * CROWD_RANGE))) foes += foe instanceof Creeper ? CROWD : 1;
        return foes;
    }

    /** {@code Player.attack}'s crit: falling, not on a ladder or vine, not in water, not blind, not riding, not sprinting, at a living foe. */
    boolean lands(Entity target) {
        return c.fallDistance > 0 && !c.onGround() && !c.onClimbable() && !c.isInWater() && !c.hasEffect(MobEffects.BLINDNESS)
                && !c.isPassenger() && target instanceof LivingEntity && !c.isSprinting();
    }

    /**
     * A jump here can end in a crit and costs him nothing: what would keep the blow from being one is not so, and nothing in the
     * {@link #AROUND} blocks a blow or an arrow may carry him in the air is a drop or lava.
     */
    private boolean fits(ServerLevel level, Entity target) {
        if (!(target instanceof LivingEntity) || target instanceof Creeper || c.isInWater() || c.isInLava() || c.onClimbable() || c.isPassenger()
                || c.isSprinting() || c.hasEffect(MobEffects.BLINDNESS)) return false;
        // Wounded, two are a crowd, as for his column (CompanionHighGround): it is looked for only while he stands, and the jumps would put it off.
        if (foes(level) >= (c.getHealth() <= CompanionHighGround.WARY_HEALTH ? CROWD - 1 : CROWD)) return false;
        if (!level.noCollision(c, c.getBoundingBox().expandTowards(0, HEADROOM, 0))) return false;
        BlockPos feet = c.blockPosition();
        if (!CompanionFootwork.harmless(level, feet)) return false;
        for (int dx = -AROUND; dx <= AROUND; dx++) for (int dz = -AROUND; dz <= AROUND; dz++) {
            for (int dy = -1; dy <= 1; dy++) if (level.getFluidState(feet.offset(dx, dy, dz)).is(FluidTags.LAVA)) return false;
            if (edge(level, feet.offset(dx, -1, dz))) return false;
        }
        return true;
    }

    /** Nothing to stand on here or in the {@link #DROP} blocks below it. */
    private static boolean edge(ServerLevel level, BlockPos below) {
        for (int dy = 0; dy <= DROP; dy++) {
            BlockPos at = below.below(dy);
            if (!level.hasChunkAt(at) || level.getBlockState(at).isFaceSturdy(level, at, Direction.UP)) return false;
        }
        return true;
    }
}
