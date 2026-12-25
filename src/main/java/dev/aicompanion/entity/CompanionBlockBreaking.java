package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** A continuous survival-mode swing. Moving away, changing tools/blocks or cancelling resets cracks. */
final class CompanionBlockBreaking {
    // He looks at what he breaks, as a player does: the head is on the block from the first swing and stays on it. A mob's
    // head turns 10° a tick and its pitch is set back to level every tick, then raised at most 40°: late on a new block and
    // too flat for a log above him or a crop at his feet (#105, «взгляд при копании»). Here it turns in one tick.
    private static final float TURN = 180F, PITCH = 90F;
    private final CompanionEntity owner;
    private BlockPos target;
    private BlockState state;
    private ItemStack tool = ItemStack.EMPTY;
    private int ticks;
    private long lastTick = Long.MIN_VALUE;
    private int abandoned;
    /** The block over his head broken for air (CompanionBreath). */
    private final boolean forAir;
    CompanionBlockBreaking(CompanionEntity owner) { this(owner, false); }
    CompanionBlockBreaking(CompanionEntity owner, boolean forAir) { this.owner = owner; this.forAir = forAir; }

    /**
     * Like a player (Player#getDigSpeed): eyes under water, the attribute's fifth (Aqua Affinity makes it whole), afloat a fifth again.
     * ponytail: afloat with the eyes out is not slowed: the float bobs him at a bank a player would stand at. Nor is the cut for air:
     * afloat under a ceiling it would outlast his breath and drown him where he got out before.
     */
    private float water() {
        if (forAir || !owner.isEyeInFluid(FluidTags.WATER)) return 1;
        float speed = (float) owner.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
        // Bobbed a little off a floor by the float is standing: a player there does not rise.
        return owner.onGround() || !owner.level().noCollision(owner, owner.getBoundingBox().move(0, -.5, 0)) ? speed : speed / 5;
    }
    String diagnosticState() { return "target=" + target + ",ticks=" + ticks + ",block=" + state; }

    boolean tick(ServerLevel level, BlockPos pos) {
        BlockState current = level.getBlockState(pos);
        ItemStack hand = owner.getMainHandItem();
        if (!pos.equals(target) || current != state || !ItemStack.isSameItemSameComponents(tool, hand)) {
            reset(target == null ? "begin" : !pos.equals(target) ? "target_changed" : current != state ? "block_changed" : "tool_changed");
            target = pos.immutable(); state = current; tool = hand.copy();
            dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "mining_started", "entity", owner.getUUID(),
                    "target", target, "block", current, "tool", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(hand.getItem()));
        }
        float hardness = current.getDestroySpeed(level, pos);
        if (hardness < 0 || current.isAir()) { reset(); return false; }
        // Straight above or below him the heading is a few centimetres' noise: he only tilts the head, never spins it.
        double dx = pos.getX() + .5 - owner.getX(), dz = pos.getZ() + .5 - owner.getZ();
        owner.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, dx * dx + dz * dz < .25 ? 0 : TURN, PITCH);
        if (lastTick == level.getGameTime()) return false;
        lastTick = level.getGameTime();
        float speed = Math.max(1, CompanionTools.breakSpeed(owner, hand, current, pos)) * water();
        float divisor = !current.requiresCorrectToolForDrops() || hand.isCorrectToolForDrops(current) ? 30 : 100;
        int duration = Math.max(1, (int)Math.ceil(hardness * divisor / speed));
        ticks++;
        if (ticks == duration) dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "mining_duration_reached",
                "entity", owner.getUUID(), "target", target, "ticks", ticks);
        owner.miningAnimation(true);
        if (ticks % 5 == 1) owner.swing(InteractionHand.MAIN_HAND);
        if (ticks % 4 == 1) {
            var sound = current.getSoundType(level, pos, owner);
            level.playSound(null, pos, sound.getHitSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 8, sound.getPitch() * .5F);
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, current),
                    pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 2, .25, .25, .25, .01);
        }
        level.destroyBlockProgress(owner.getId(), pos, Math.min(9, ticks * 10 / duration));
        return ticks >= duration;
    }

    /** A swing that already left cracks on a still-unchanged block and was continued on the last tick or two. */
    boolean swinging() {
        return target != null && ticks > 0 && owner.level() instanceof ServerLevel level
                && level.getGameTime() - lastTick <= 2 && level.getBlockState(target) == state;
    }

    /** The swings that landed on the block in hand. */
    int swings() { return ticks; }

    /** A block is being broken (cracks may be on it). */
    boolean busy() { return target != null; }

    void reset() {
        reset("stage_pause_or_target_release");
    }
    /** Swings stopped with cracks on a block that is still there: that work was thrown away. */
    int abandoned() { return abandoned; }

    private void reset(String reason) {
        if (target != null && ticks > 0 && owner.level() instanceof ServerLevel level && level.getBlockState(target) == state) abandoned++;
        if (target != null && ticks > 0) dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "mining_reset",
                "entity", owner.getUUID(), "target", target, "ticks", ticks, "reason", reason);
        owner.miningAnimation(false);
        if (target != null && owner.level() instanceof ServerLevel level) level.destroyBlockProgress(owner.getId(), target, -1);
        target = null; state = null; tool = ItemStack.EMPTY; ticks = 0; lastTick = Long.MIN_VALUE;
    }
}
