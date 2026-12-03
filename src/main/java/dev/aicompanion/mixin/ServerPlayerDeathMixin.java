package dev.aicompanion.mixin;

import dev.aicompanion.entity.CompanionPlayerDeaths;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerDeathMixin {
    // The normal exit follows vanilla storing the position. The earlier return for a cancelled death skips this hook.
    @Inject(method = "die", at = @At("TAIL"))
    private void aicompanion$rememberDeath(DamageSource source, CallbackInfo callback) {
        CompanionPlayerDeaths.recordDeath((ServerPlayer) (Object) this);
    }
}
