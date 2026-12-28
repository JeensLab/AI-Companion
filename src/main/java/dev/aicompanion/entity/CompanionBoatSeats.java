package dev.aicompanion.entity;

import com.google.common.collect.ImmutableList;
import dev.aicompanion.mixin.EntityBoatPassengersAccessor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.BoatItem;

/** Preserves the chosen seat order across the player's dismount and reboarding. */
public final class CompanionBoatSeats {
    private static final String HELM = "aicompanion:crossing_helm";
    static final String LAUNCHED = "aicompanion:launched_crossing_boat";

    private CompanionBoatSeats() { }

    static boolean assigned(CompanionEntity companion, Boat boat) {
        return CompanionBoatCrossing.owns(companion, boat) && boat.getPersistentData().hasUUID(HELM);
    }

    /** Put on the water from his own bag: the only boat he packs. Any other he rows stays where the ride ends. */
    static boolean launched(CompanionEntity companion, Boat boat) {
        var data = boat.getPersistentData();
        return data.hasUUID(LAUNCHED) && data.getUUID(LAUNCHED).equals(companion.getUUID());
    }

    static boolean playerHasHelm(CompanionEntity companion, Boat boat) {
        return assigned(companion, boat) && !boat.getPersistentData().getUUID(HELM).equals(companion.getUUID());
    }

    public static boolean isGuidedPilot(Boat boat, Entity pilot) {
        return pilot instanceof CompanionEntity companion && companion.getVehicle() == boat && assigned(companion, boat)
                && boat.getPersistentData().getUUID(HELM).equals(companion.getUUID());
    }

    public static boolean isInvitedPassenger(Boat boat, Entity pilot, Entity passenger) {
        return isGuidedPilot(boat, pilot) && passenger instanceof ServerPlayer player
                && player.getUUID().equals(((CompanionEntity) pilot).getOwnerId());
    }

    public static void dismounted(Boat boat, Entity passenger) {
        if (!(passenger instanceof CompanionEntity companion)) return;
        if (assigned(companion, boat)) boat.getPersistentData().remove(HELM);
        // Out of his own boat with no crossing left to pack it (the player walked off, a new order, called back): not left behind.
        if (companion.work.rowing == null && launched(companion, boat)) companion.boatClutch.takeBack(boat);
    }

    static void assign(Boat boat, CompanionEntity companion, Entity pilot) {
        boat.getPersistentData().putUUID(CompanionBoatCrossing.MARK, companion.getUUID());
        boat.getPersistentData().putUUID(HELM, pilot.getUUID());
        companion.boatRide.rememberAssignedSeat(boat);
    }

    static CompanionActionResult swap(CompanionEntity companion, ServerPlayer player) {
        if (!sharesBoat(companion, player) || !(player.getVehicle() instanceof Boat boat) || boat.getPassengers().size() != 2)
            return CompanionActionResult.blocked("Сначала сядем оба в одну лодку.");
        return chooseRole(companion, player, boat.getFirstPassenger() != companion);
    }

    static CompanionActionResult chooseRole(CompanionEntity companion, ServerPlayer player, boolean drives) {
        Boat boat = (Boat) companion.getVehicle();
        Entity pilot = drives ? companion : player;
        String reply = drives ? "Я за вёслами. Куда плывём?" : "Ты за вёслами. Я пассажир.";
        if (boat.getFirstPassenger() == pilot) {
            if (!assigned(companion, boat)) assign(boat, companion, pilot);
            return CompanionActionResult.ok(reply);
        }
        Entity passenger = drives ? player : companion;
        if (companion.work.rowing != null) companion.work.rowing.leaveRide("Меняемся местами.");
        CompanionBoatCrossing.brake(boat);
        assign(boat, companion, pilot);
        ((EntityBoatPassengersAccessor) boat).aicompanion$setPassengers(ImmutableList.of(pilot, passenger));
        boat.positionRider(pilot);
        boat.positionRider(passenger);
        return CompanionActionResult.ok(reply);
    }

    static boolean canBoard(CompanionEntity companion, Boat seat, boolean passenger) {
        if (!seat.isAlive() || seat.isPassenger() || seat.isLeashed() || seat instanceof ChestBoat || companion.boatClutch.ours(seat)
                || seat.getPersistentData().hasUUID(CompanionBoatCrossing.MARK) && !CompanionBoatCrossing.owns(companion, seat)) return false;
        return !seat.isVehicle() || passenger && seat.getFirstPassenger() == companion.getOwnerPlayer() && seat.getPassengers().size() == 1;
    }

    static String noUsableBoat(ServerPlayer player, boolean passenger, boolean nearby, String noBoat) {
        if (!passenger && player.getVehicle() instanceof Boat seat && !(seat instanceof ChestBoat))
            return "Выйди из лодки у берега. Я сяду первым и позову тебя.";
        if (nearby) return "Лодку вижу, но отсюда её не вывести. Подведи её к открытой воде или положи лодку мне в сумку.";
        if (player.getMainHandItem().getItem() instanceof BoatItem || player.getOffhandItem().getItem() instanceof BoatItem)
            return "Вижу лодку у тебя в руке. Поставь её у берега или передай мне.";
        if (player.getInventory().contains(stack -> stack.getItem() instanceof BoatItem))
            return "Лодка у тебя в инвентаре. Поставь её у берега или передай мне.";
        return noBoat;
    }

    static String passengerResult(Boat seat, ServerPlayer player) {
        return seat.getFirstPassenger() == player ? "Сел пассажиром. Ты за вёслами." : "Сел в лодку. Занимай место за вёслами.";
    }

    public static boolean sharesBoat(CompanionEntity companion, Player player) {
        return player != null && player.getVehicle() instanceof Boat boat && companion.getVehicle() == boat;
    }

    /** His «Плывём или обходим?» still waits for an answer, or his way round was stopped (CompanionWaterAnswer). */
    public static boolean asksAboutWater(CompanionEntity companion) { return companion.getEntityData().get(CompanionEntity.DATA_WATER_QUESTION) == 1; }
    /** He is walking round that water now: «плывём» drops that walk rather than waiting behind it. */
    public static boolean onWayRound(CompanionEntity companion) { return companion.getEntityData().get(CompanionEntity.DATA_WATER_QUESTION) == 2; }

    public static boolean waitingForReady(CompanionEntity pilot, Player passenger) {
        return sharesBoat(pilot, passenger) && passenger.getVehicle().getFirstPassenger() == pilot
                && CompanionBoatCrossing.READY_STATUS.equals(pilot.getLastTaskResult());
    }
}
