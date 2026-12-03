package dev.aicompanion.mixin;

import com.google.common.collect.ImmutableList;
import dev.aicompanion.entity.CompanionBoatSeats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla puts a boarding player in front of a mob. The invited rider takes the rear seat on a guided trip. */
@Mixin(Entity.class)
public abstract class EntityBoatSeatMixin {
    @Shadow private ImmutableList<Entity> passengers;

    @Inject(method = "addPassenger", at = @At("TAIL"))
    private void aicompanion$keepGuidedBoatDriver(Entity passenger, CallbackInfo callback) {
        if ((Object) this instanceof Boat boat && !boat.level().isClientSide && passengers.size() == 2
                && passengers.getFirst() == passenger
                && CompanionBoatSeats.isInvitedPassenger(boat, passengers.getLast(), passenger)) {
            passengers = ImmutableList.of(passengers.getLast(), passenger);
        }
    }

    @Inject(method = "removePassenger", at = @At("TAIL"))
    private void aicompanion$clearGuidedBoatSeat(Entity passenger, CallbackInfo callback) {
        if ((Object) this instanceof Boat boat && !boat.level().isClientSide) {
            CompanionBoatSeats.dismounted(boat, passenger);
        }
    }
}
