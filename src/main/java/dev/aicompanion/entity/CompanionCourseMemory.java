package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.level.Level;

/**
 * What he remembers past the end of a walk he led (CompanionCourse): the walk «стой» or a trouble on the way broke off, which «продолжай» takes
 * up, and the place of the stronghold once two eyes have shown it, so that ordered there again he goes straight on and spends no eye anew.
 */
final class CompanionCourseMemory {
    /** «Продолжай» is about a walk broken off no longer ago than this. */
    private static final long KEPT = 20L * 60 * 30;

    private static final String KEY = "CourseMemory";

    private final CompanionWork w;
    private String item;
    private int left;
    private ResourceKey<Level> world, placeWorld;
    private long at;
    private BlockPos place;
    private boolean sunk;
    /** One eye's flight: thrown from here towards that place, in this world. */
    private BlockPos flewFrom, flewTo;
    private ResourceKey<Level> flewWorld;

    CompanionCourseMemory(CompanionWork w) { this.w = w; }

    /** A walk is over: kept unless it came to its end. {@code left}: blocks still to walk, 0 for no count. */
    void over(String item, int left) {
        var result = w.results.lastId() == w.taskId ? w.results.last() : null;
        if (result != null && result.success()) return;
        this.item = item; this.left = left; world = w.owner.level().dimension(); at = w.owner.level().getGameTime();
    }

    void begun() { item = null; w.course.water.walking(w.taskId); }

    /** The walk just over was closed by wide water: «плывём» may answer it. */
    void askedToSwim(double dirX, double dirZ, int side) { if (item != null) w.course.water.asked(item, left, dirX, dirZ, side); }

    /** «Продолжай»: the walk broken off, as ordered; null when there is none here. */
    CompanionActionResult resume() {
        CompanionActionResult leg = w.owner.portals.leg.resume(); if (leg != null) return leg;
        CompanionActionResult crossing = w.course.water.resume(true);
        if (crossing != null) return crossing;
        if (item == null || world != w.owner.level().dimension() || w.owner.level().getGameTime() - at > KEPT) return null;
        if (w.owner.hasActiveWorkOrder()) return CompanionActionResult.blocked("Сначала закончу текущую работу.");
        // «Продолжай» after «в другую» goes on to that other one, not back to the nearest.
        w.course.sites.resuming = true;
        try {
            CompanionActionResult on = w.owner.startWork("walk_heading", item, left);
            // The queue is done with «продолжай» as the walk begins: how it ends, «плывём?» at the sea among it, is his own to say.
            w.course.water.mine(on);
            return on;
        } finally { w.course.sites.resuming = false; }
    }

    /** When the walk «продолжай» would take up was broken off; {@code Long.MIN_VALUE} when there is none here. */
    long brokenAt() {
        long leg = w.owner.portals.leg.brokenAt();
        return item == null || world != w.owner.level().dimension() || w.owner.level().getGameTime() - at > KEPT ? leg : Math.max(leg, at);
    }

    /**
     * «Плывём» to his own «Плывём или обходим?» is read as an order for the boat. With none anywhere about (in his bag, the player's, on the
     * water near by) he does not stand waiting for one: the walk the water closed is taken up, swimming.
     */
    CompanionActionResult boatOrSwim(String aim, int count, String location, String cell) {
        CompanionActionResult ferried = "ride:forward".equals(aim) ? w.course.water.answer() : null;
        if (ferried != null) return ferried;
        var owner = w.owner;
        var player = owner.getOwnerPlayer();
        String walk = "ride:forward".equals(aim) && item != null && owner.level() instanceof ServerLevel level ? w.course.waterStop(level) : null;
        if (walk != null && item.equals(walk) && player != null && CompanionBoatClutch.boatSlot(owner) < 0 && !player.getInventory().contains(stack -> stack.getItem() instanceof BoatItem && !stack.is(net.minecraft.tags.ItemTags.CHEST_BOATS))
                && !(player.getVehicle() instanceof Boat) && CompanionBoatRoute.nearbyBoats(owner, player.serverLevel(), player, boat -> true).isEmpty())
            return owner.startWork("walk_heading", walk, left);
        return owner.startWork(CompanionBoatCrossing.ACTION, aim, count, location, cell);
    }

    /** Two eyes have shown the place; {@code sunk}: one went into the ground over it. */
    void found(ServerLevel level, BlockPos place, boolean sunk) {
        this.sunk = sunk || this.sunk && knows(level, place);
        this.place = place; placeWorld = level.dimension();
    }

    void flew(ServerLevel level, BlockPos from, BlockPos to) { flewFrom = from; flewTo = to; flewWorld = level.dimension(); }
    /** Where the eye was thrown from that flew towards this place; null when none did. */
    BlockPos flewFrom(ServerLevel level, BlockPos to) { return to.equals(flewTo) && level.dimension() == flewWorld ? flewFrom : null; }

    /** An eye has flown or shown a place in this world. */
    boolean recalls(ServerLevel level) { return place != null && level.dimension() == placeWorld || flewTo != null && level.dimension() == flewWorld; }

    boolean knows(ServerLevel level, BlockPos found) { return found.equals(place) && level.dimension() == placeWorld; }
    boolean sunk(ServerLevel level, BlockPos found) { return sunk && knows(level, found); }
    /** The place an eye went into the ground over, in this world; null when none has. */
    BlockPos sunkPlace(ServerLevel level) { return sunk && level.dimension() == placeWorld ? place : null; }

    /** Saved with the companion: down on the stairs with his last eye spent, a loaded save must still know where they lead. */
    void save(CompoundTag tag) {
        w.course.keep();
        CompoundTag kept = new CompoundTag();
        if (flewTo != null) { kept.putLong("FlewFrom", flewFrom.asLong()); kept.putLong("FlewTo", flewTo.asLong()); kept.putString("FlewWorld", flewWorld.location().toString()); }
        if (item != null) { kept.putString("Item", item); kept.putInt("Left", left); kept.putString("World", world.location().toString()); kept.putLong("At", at); }
        if (place != null) { kept.putLong("Place", place.asLong()); kept.putString("PlaceWorld", placeWorld.location().toString()); kept.putBoolean("Sunk", sunk); }
        w.course.water.save(kept);
        if (!kept.isEmpty()) tag.put(KEY, kept);
    }

    void load(CompoundTag tag) {
        CompoundTag kept = tag.getCompound(KEY);
        flewFrom = kept.contains("FlewTo") ? BlockPos.of(kept.getLong("FlewFrom")) : null;
        flewTo = flewFrom == null ? null : BlockPos.of(kept.getLong("FlewTo"));
        flewWorld = flewFrom == null ? null : dimension(kept.getString("FlewWorld"));
        item = kept.contains("Item") ? kept.getString("Item") : null;
        left = kept.getInt("Left"); at = kept.getLong("At"); world = item == null ? null : dimension(kept.getString("World"));
        place = kept.contains("Place") ? BlockPos.of(kept.getLong("Place")) : null;
        placeWorld = place == null ? null : dimension(kept.getString("PlaceWorld"));
        sunk = kept.getBoolean("Sunk");
        w.course.water.load(kept);
    }

    private static ResourceKey<Level> dimension(String id) { return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)); }
}
