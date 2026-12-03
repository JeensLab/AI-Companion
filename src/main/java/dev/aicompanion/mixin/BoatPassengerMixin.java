package dev.aicompanion.mixin;

import dev.aicompanion.entity.CompanionBoatSeats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the free seat for the player during an explicit guided trip. */
@Mixin(Boat.class)
public abstract class BoatPassengerMixin {
    @Inject(method = "canAddPassenger", at = @At("HEAD"), cancellable = true)
    private void aicompanion$reserveGuidedBoatSeat(Entity passenger, CallbackInfoReturnable<Boolean> callback) {
        Boat boat = (Boat) (Object) this;
        Entity pilot = boat.getFirstPassenger();
        if (!boat.level().isClientSide && CompanionBoatSeats.isGuidedPilot(boat, pilot)
                && !CompanionBoatSeats.isInvitedPassenger(boat, pilot, passenger)) callback.setReturnValue(false);
    }
}
