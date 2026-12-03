package dev.aicompanion.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** A local order binds the visible block before the plan enters the queue. */
public final class CompanionBlockOrder {
    public static final String ACTION = "break_target";
    public static final String COMMAND = "companion work " + ACTION + " 1";
    public static final double RANGE = 5;
    public static final String NO_TARGET = "Наведи прицел на блок не дальше пяти блоков и повтори команду.";

    private CompanionBlockOrder() { }

    public static PlannedAction capture(Player player, HitResult hit) {
        if (player == null || !(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK
                || player.getEyePosition().distanceToSqr(hit.getLocation()) > RANGE * RANGE) return null;
        var pos = block.getBlockPos();
        if (!player.level().hasChunkAt(pos)) return null;
        var state = player.level().getBlockState(pos);
        if (state.isAir()) return null;
        return new PlannedAction(ACTION, 0, 1, BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                Long.toString(pos.asLong()), player.level().dimension().location().toString());
    }
}
