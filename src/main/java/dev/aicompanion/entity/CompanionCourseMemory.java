package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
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
    /** The work number of the walk remembered. */
    private long task;
    private BlockPos place;
    private boolean sunk;
    /** One eye's flight: thrown from here towards that place, in this world. */
    private BlockPos flewFrom, flewTo;
    private ResourceKey<Level> flewWorld;

    CompanionCourseMemory(CompanionWork w) { this.w = w; }

    /** A walk is over: kept unless it came to its end. {@code left}: blocks still to walk, 0 for no count. */
    void over(String item, int left) {
        var result = w.results.lastId() == w.taskId ? w.results.last() : null;
        if (result != null && result.success()) { this.item = null; return; } // a save on the way had noted it
        this.item = item; this.left = left; task = w.taskId; world = w.owner.level().dimension(); at = w.owner.level().getGameTime();
    }

    void begun() { item = null; w.course.water.walking(w.taskId); }

    /** Other work was begun that is no order with a number (a guard's post): the walk is not gone on with after it. */
    void forget() { item = null; }

    /** The walk just over was closed by wide water: «плывём» may answer it. */
    void askedToSwim(double dirX, double dirZ, int side) { if (item != null) w.course.water.asked(item, left, dirX, dirZ, side); }

    /** «Продолжай»: the walk broken off, as ordered; null when there is none here. */
    CompanionActionResult resume() {
        CompanionActionResult leg = w.owner.portals.leg.resume(); if (leg != null) return leg;
        CompanionActionResult crossing = w.course.water.resume(true);
        if (crossing != null) return crossing;
        if (item == null || world != w.owner.level().dimension() || w.owner.level().getGameTime() - at > KEPT) return null;
        if (w.owner.hasActiveWorkOrder()) return CompanionActionResult.blocked(CompanionActionResult.BUSY);
        // «Продолжай» after «в другую» goes on to that other one, not back to the nearest.
        w.course.sites.resuming = true;
        try {
            CompanionActionResult on = w.owner.startWork("walk_heading", item, left);
            // The queue is done with «продолжай» as the walk begins: how it ends, «плывём?» at the sea among it, is his own to say.
            w.course.water.mine(on);
            return on;
        } finally { w.course.sites.resuming = false; }
    }

    /**
     * The walk broken off with no other work since: «продолжай» means it, before a long goal (his own line promises «пойдём дальше»).
     * Null otherwise.
     */
    CompanionActionResult resumeLatest() {
        if (w.owner.hasActiveWorkOrder()) return null;
        // A crossing broken off is that road too: its boat work has a number of its own, and any other work drops it.
        CompanionActionResult crossing = w.course.water.resume(true);
        if (crossing != null) return crossing;
        return item != null && task == w.taskId && w.brewing.brokenAt() <= brokenAt() && world == w.owner.level().dimension() && w.owner.level().getGameTime() - at <= KEPT ? resume() : null;
    }

    /** A long goal taken up by «продолжай»: a later word means the goal, not the walk or the crossing broken off before it. */
    void passedOver() {
        if (w.owner.hasActiveWorkOrder()) return;
        task = -1;
        w.course.water.drop();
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
        long before = w.taskId;
        CompanionActionResult rowed = owner.startWork(CompanionBoatCrossing.ACTION, aim, count, location, cell);
        if (task == before) task = w.taskId; // a ride is part of the road: «продолжай» still means the walk (resumeLatest)
        return rowed;
    }

    /** Two eyes have shown the place; {@code sunk}: one went into the ground over it. */
    void found(ServerLevel level, BlockPos place, boolean sunk) {
        this.sunk = sunk || this.sunk && knows(level, place);
        this.place = place; placeWorld = level.dimension();
        share();
    }

    void flew(ServerLevel level, BlockPos from, BlockPos to) { flewFrom = from; flewTo = to; flewWorld = level.dimension(); share(); }

    /** The stronghold's place in this world as he knows it; null when he does not. */
    BlockPos place(ServerLevel level) { return level.dimension() == placeWorld ? place : null; }

    /** The way to the stronghold is kept for the player too: after a death it is another companion who is ordered there. */
    private void share() {
        var server = w.owner.getServer();
        if (server != null && w.owner.getOwnerId() != null) CompanionBonds.get(server).way(w.owner.getOwnerId(), way(new CompoundTag()));
    }

    /**
     * One who knows nothing of it takes what the one before him knew; one flight is nothing to walk with no eye (the map leads then). What he
     * knows from a save older than the player's record is kept there now.
     */
    void recover() {
        var server = w.owner.getServer();
        if (server == null || w.owner.getOwnerId() == null) return;
        CompoundTag kept = CompanionBonds.get(server).way(w.owner.getOwnerId());
        if (place != null || flewTo != null) { if (kept.isEmpty()) share(); }
        else if (kept.contains("Place") || w.items.countCarried(Items.ENDER_EYE) > 0) readWay(kept);
    }

    private CompoundTag way(CompoundTag kept) {
        if (flewTo != null) { kept.putLong("FlewFrom", flewFrom.asLong()); kept.putLong("FlewTo", flewTo.asLong()); kept.putString("FlewWorld", flewWorld.location().toString()); }
        if (place != null) { kept.putLong("Place", place.asLong()); kept.putString("PlaceWorld", placeWorld.location().toString()); kept.putBoolean("Sunk", sunk); }
        return kept;
    }

    private void readWay(CompoundTag kept) {
        flewFrom = kept.contains("FlewTo") ? BlockPos.of(kept.getLong("FlewFrom")) : null;
        flewTo = flewFrom == null ? null : BlockPos.of(kept.getLong("FlewTo"));
        flewWorld = flewFrom == null ? null : world(kept.getString("FlewWorld"));
        if (flewWorld == null) flewFrom = flewTo = null;
        place = kept.contains("Place") ? BlockPos.of(kept.getLong("Place")) : null;
        placeWorld = place == null ? null : world(kept.getString("PlaceWorld"));
        if (placeWorld == null) place = null;
        sunk = kept.getBoolean("Sunk");
    }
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
        CompoundTag kept = way(new CompoundTag());
        if (item != null) { kept.putString("Item", item); kept.putInt("Left", left); kept.putString("World", world.location().toString()); kept.putLong("At", at); kept.putLong("Task", task); }
        w.course.water.save(kept);
        if (!kept.isEmpty()) tag.put(KEY, kept);
    }

    void load(CompoundTag tag) {
        CompoundTag kept = tag.getCompound(KEY);
        readWay(kept);
        item = kept.contains("Item") ? kept.getString("Item") : null;
        left = kept.getInt("Left"); at = kept.getLong("At"); task = kept.getLong("Task"); world = item == null ? null : dimension(kept.getString("World"));
        w.course.water.load(kept);
    }

    /** The world a kept way names; null for a broken name. */
    private static ResourceKey<Level> world(String id) { return ResourceLocation.tryParse(id) == null ? null : dimension(id); }

    private static ResourceKey<Level> dimension(String id) { return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)); }
}
