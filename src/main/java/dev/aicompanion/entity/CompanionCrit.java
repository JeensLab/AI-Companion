package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;

/**
 * A player's critical hit (Oleg 01.12–02.12, task 25): with the blade ready and one or two foes on him he jumps and strikes in the fall, and a
 * blow dealt falling is the player's crit — the weapon's damage ×1.5 before its enchantments, the crit sparks and sound ({@link CompanionEntity#doHurtTarget}).
 * No jump at a crowd of three, with a creeper about, by a drop or lava, in water or under a low ceiling. Checked once a blow, not every tick.
 */
final class CompanionCrit {
    /** A jump lands in about twelve ticks: the blow waits for its fall that long and no more. */
    private static final int FALL_TICKS = 14;
    /** The ticks from the jump to the start of its fall: he leaves the ground this long before the blade is ready, so the blow waits for nothing. */
    private static final int RISE = 6;
    /** How near a foe counts towards the crowd, how many make one, how far a drop round him may go before it is an edge, the room his head needs. */
    private static final double CROWD_RANGE = 5, HEADROOM = 1.3;
    private static final int CROWD = 3, DROP = 2;
    /** The crit's half again on the weapon's damage, for the one blow ({@link CompanionEntity#doHurtTarget}): Player.attack multiplies before the enchantments. */
    static final AttributeModifier DAMAGE = new AttributeModifier(ResourceLocation.fromNamespaceAndPath("aicompanion", "crit"), .5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private final CompanionEntity c;
    /** «Олег бьёт критами (прыжок)» in «Поведение»: the player's switch, not saved. */
    boolean on = true;
    private int jumpedAt = Integer.MIN_VALUE / 2;

    CompanionCrit(CompanionEntity c) { this.c = c; }

    /**
     * The blow he is about to deal waits: he jumps for it now, the blade ready in {@code wait} ticks or fewer, or he is still rising from the jump.
     * A jump that has not lifted him (he is on the ground again within its time) is not tried again for this blow: it goes from the ground.
     */
    boolean holds(Entity target, int wait) {
        boolean jumping = c.tickCount - jumpedAt <= FALL_TICKS;
        if (!c.onGround()) return jumping && c.fallDistance <= 0 && !c.isInWater();
        if (jumping || wait > RISE || !on || !(c.level() instanceof ServerLevel level) || !fits(level, target)) return false;
        c.getJumpControl().jump();
        jumpedAt = c.tickCount;
        return true;
    }

    /** Whether he is in the fall of a jump of his own for a crit (the journal tells it from a fall off a step). */
    boolean jumped() { return c.tickCount - jumpedAt <= FALL_TICKS; }

    /** The foes about him that count towards a crowd, a creeper as many as make one (the journal's count of what he jumped at). */
    int foes(ServerLevel level) {
        int foes = 0;
        for (Monster foe : level.getEntitiesOfClass(Monster.class, c.getBoundingBox().inflate(CROWD_RANGE), Entity::isAlive)) foes += foe instanceof Creeper ? CROWD : 1;
        return foes;
    }

    /** {@code Player.attack}'s crit: falling, not on a ladder or vine, not in water, not blind, not riding, not sprinting, at a living foe. */
    boolean lands(Entity target) {
        return c.fallDistance > 0 && !c.onGround() && !c.onClimbable() && !c.isInWater() && !c.hasEffect(MobEffects.BLINDNESS)
                && !c.isPassenger() && target instanceof LivingEntity && !c.isSprinting();
    }

    private boolean fits(ServerLevel level, Entity target) {
        if (!(target instanceof LivingEntity) || target instanceof Creeper || c.isInWater() || c.isInLava() || c.onClimbable() || c.isPassenger()) return false;
        if (foes(level) >= CROWD) return false;
        if (!level.noCollision(c, c.getBoundingBox().expandTowards(0, HEADROOM, 0))) return false;
        BlockPos feet = c.blockPosition();
        if (!CompanionFootwork.harmless(level, feet)) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (edge(level, feet.offset(dx, -1, dz))) return false;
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
