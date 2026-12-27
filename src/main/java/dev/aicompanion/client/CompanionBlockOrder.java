package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionOrderSight;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** A local order binds the visible block before the plan enters the queue. */
public final class CompanionBlockOrder {
    public static final String ACTION = "break_target";
    public static final String COMMAND = "companion work " + ACTION + " 1";
    public static final double RANGE = 5;

    private CompanionBlockOrder() { }

    /** {@code sight}: CompanionCamera.sight() as the words were said. */
    public static String noTarget(String sight) {
        return CompanionOrderSight.missing(sight, "Наведи прицел на блок не дальше пяти блоков и повтори команду.",
                "Посередине экрана нет блока ближе пяти блоков от меня.");
    }

    /** {@code eyes}: whose view is on the screen; {@code hit}: what the game found in the middle of it. */
    public static PlannedAction aimed(Entity eyes, HitResult hit) {
        // Vanilla may stop at the player's shorter interaction range. Extend a miss, while respecting a hit on an entity.
        return capture(eyes, hit == null || hit.getType() == HitResult.Type.MISS ? eyes.pick(RANGE, 1, false) : hit);
    }

    public static PlannedAction capture(Entity eyes, HitResult hit) {
        if (eyes == null || !(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK
                || eyes.getEyePosition().distanceToSqr(hit.getLocation()) > RANGE * RANGE) return null;
        var pos = block.getBlockPos();
        if (!eyes.level().hasChunkAt(pos)) return null;
        var state = eyes.level().getBlockState(pos);
        if (state.isAir()) return null;
        return new PlannedAction(ACTION, 0, 1, BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                Long.toString(pos.asLong()), eyes.level().dimension().location().toString());
    }
}
