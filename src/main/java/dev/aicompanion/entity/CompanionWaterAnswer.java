package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * «Плывём» to his own «Плывём или обходим?» (CompanionCourse.closedWay): a boat, one of his own making if need be, across on the course
 * of the road, and the road goes on from the far shore. The road is forgotten only when another work of the player's really begins;
 * stopped or broken off any other way, «продолжай» and «плывём» lead back to it. A step begun without a phrase of the player's (the
 * queue speaks only of the work it gave) says its own end.
 */
final class CompanionWaterAnswer {
    /** MAKE, ROW: the work of that step is on. ASHORE: he is over, the road is still to be taken up. */
    private enum Stage { NONE, ASKED, MAKE, ROW, ASHORE }

    /** As long as the walk broken off is remembered (CompanionCourseMemory). */
    private static final long KEPT = 20L * 60 * 30;
    /** He or his player this near where he asked: still the same shore. */
    private static final double NEAR = 48;
    /** Water is asked about only when wider than this: land nearer along the course is no other bank. */
    private static final double FAR_BANK = 32;
    /** In the water this far past where he asked, he is off the shore a boat is put down from. */
    private static final double OFFSHORE = 12;
    private static final String KEY = "Water";

    private final CompanionWork w;
    private Stage stage = Stage.NONE;
    private boolean paused;
    private String item;
    private int left;
    /** The course of the road, and where it was closed. */
    private double dirX, dirZ, x, z;
    private ResourceKey<Level> world;
    /** {@code job}: the work of the step under way; {@code told}: one whose end he says himself; {@code mark}: the last work seen. */
    private long at, job, told, mark;
    /** What the tick has to say: said once, a second line in the same tick would take the place of the first. */
    private String words = "";
    /** The player's order given since the work was last seen under way. */
    private String order;
    /** A row_boat order being given is the ferry (CompanionBoatCrossing). */
    boolean starting;
    /** The height of the shore he asked on, and whether the crossing begins with the walk back there. */
    private double y;
    private boolean back;

    CompanionWaterAnswer(CompanionWork w) { this.w = w; }

    /** Wide water has closed the way: {@code item} and {@code left} are what goes on past it. */
    void asked(String item, int left, double dirX, double dirZ) {
        stage = Stage.ASKED; paused = false; mark = w.taskId;
        this.item = item; this.left = left; this.dirX = dirX; this.dirZ = dirZ;
        x = w.owner.getX(); z = w.owner.getZ(); world = w.owner.level().dimension(); at = w.owner.level().getGameTime();
        y = w.owner.getY();
    }

    void drop() { stage = Stage.NONE; paused = false; }

    /** An order of the player's, before it is taken: whether it takes the road away is seen by what it does. */
    void order(String action) { order = action; }

    /** «Плывём»: null when there is no such question here, or nothing to cross on can be had. */
    CompanionActionResult answer() {
        // The same word again over a crossing broken off is «продолжай».
        if (paused) return resume(false);
        var owner = w.owner;
        ServerPlayer player = owner.getOwnerPlayer();
        if (stage != Stage.ASKED || w.taskId != mark || !here() || !owner.boatCrossing() || player == null
                || !(near(owner.getX(), owner.getZ()) || near(player.getX(), player.getZ()))) return null;
        return boatAbout(player) ? row() : craftable() != null ? make() : null;
    }

    /** «Продолжай»: the step broken off; null when there is none. {@code tell}: no queue waits for it, so he says its end. */
    CompanionActionResult resume(boolean tell) {
        ServerPlayer player = w.owner.getOwnerPlayer();
        if (!paused || !here() || player == null) return null;
        if (w.owner.hasActiveWorkOrder()) return CompanionActionResult.blocked("Сначала закончу текущую работу.");
        // Out of the boat in mid-water a boat cannot be put down from no bank: he swims on, and asks again if it is far.
        boolean swimming = w.owner.isInWater() && !w.owner.isPassenger() && (w.owner.getX() - x) * dirX + (w.owner.getZ() - z) * dirZ > OFFSHORE;
        CompanionActionResult result = stage == Stage.ASHORE || swimming || across() ? walk() : boatAbout(player) ? row() : craftable() != null ? make() : walk();
        if (tell) mine(result);
        return result;
    }

    /** Past the water on the course of the road, not an islet or a spit near the shore he asked at. */
    boolean past(Vec3 point) { return (point.x - x) * dirX + (point.z - z) * dirZ > FAR_BANK; }

    /** Ashore past the water already («стоп» as he waited there for the player to get out). */
    private boolean across() {
        var owner = w.owner;
        return !owner.isPassenger() && !owner.isInWater() && owner.onGround() && past(owner.position());
    }

    /** He has stepped out on the far shore. */
    void ashore() { if (stage == Stage.ROW) stage = Stage.ASHORE; }

    /** Every tick (CompanionBoatRide): a work of his own over is told, a step's work over begins the next. */
    void tick() {
        advance();
        if (words.isEmpty()) return;
        w.owner.autonomySay(words.strip(), false);
        words = "";
    }

    private void advance() {
        if (stage == Stage.NONE && told == 0) return;
        if (w.isActive() && (w.activeTaskId() == job || w.activeTaskId() == told)) { order = null; return; }
        if (told != 0) {
            // What the player broke off himself needs no word.
            if (w.results.lastId() == told && (order == null || w.results.last().status() != CompanionActionResult.Status.CANCELLED))
                say(w.results.last().message());
            told = 0;
        }
        if (stage == Stage.NONE) return;
        if (stage == Stage.ASKED || paused) {
            // Another work has begun since (a deed of his own is no order).
            if (w.owner.autonomy().running()) mark = w.taskId;
            else if (w.taskId != mark) drop();
            return;
        }
        var result = w.results.lastId() == job ? w.results.last() : null;
        if (w.isActive() || result == null || !here()) { drop(); return; }
        mark = w.taskId;
        boolean cancelled = result.status() == CompanionActionResult.Status.CANCELLED;
        if (cancelled && order != null) {
            if ("stop".equals(order) || "wait".equals(order)) paused = true; else drop();
            return;
        }
        switch (stage) {
            case MAKE -> { if (cancelled) halted(); else step(result.success() ? row() : walk()); }
            case ASHORE -> { if (cancelled) halted(); else step(walk()); }
            // Over, and not on the far shore: no way out there, the player not aboard, the boat lost, «причали».
            case ROW -> halted();
            case NONE, ASKED -> { }
        }
    }

    private void halted() {
        paused = true;
        say("Дорогу помню: скажи «продолжай» — поведу дальше.");
    }

    /** A step begun from the tick: its end is his to tell; refused, he says why once and waits for «продолжай». */
    private void step(CompanionActionResult result) {
        if (result.success()) { mine(result); return; }
        paused = true; mark = w.taskId;
        say(result.message());
    }

    private void say(String said) { words += " " + said; }

    private void mine(CompanionActionResult result) { if (result.success() && w.isActive()) told = w.activeTaskId(); }

    private CompanionActionResult make() { return begun(Stage.MAKE, w.owner.startWork("bench_craft", craftable(), 1)); }

    private CompanionActionResult row() {
        float yaw = (float) Math.toDegrees(Math.atan2(-dirX, dirZ));
        back = farFromShore();
        starting = true;
        CompanionActionResult result = w.owner.startWork(CompanionBoatCrossing.ACTION, "ride:sight:" + yaw, 1);
        starting = false;
        return begun(Stage.ROW, result);
    }

    /**
     * near() lets «плывём» be said from 48 blocks, a bank is looked for 24 (ticket 306): no bank in sight from here and no boat by
     * him, on this side of the water.
     */
    private boolean farFromShore() {
        var owner = w.owner;
        var level = (ServerLevel) owner.level();
        return owner.getOwnerPlayer() != null && !owner.isPassenger() && !owner.isInWater() && (owner.getX() - x) * dirX + (owner.getZ() - z) * dirZ <= OFFSHORE
                && CompanionBoatRoute.launches(owner, level, new Vec3(dirX, 0, dirZ)).isEmpty()
                && CompanionBoatRoute.nearbyBoats(owner, level, owner.getOwnerPlayer(), boat -> CompanionBoatSeats.canBoard(owner, boat, false)).isEmpty();
    }

    /** A tick of the crossing before it looks for its bank: true while he walks back. No way there, it looks from where he is. */
    boolean walkingBack() {
        if (!back) return false;
        var step = w.route.legs(BlockPos.containing(x, y, z), 4);
        if (step == CompanionTravel.Step.WALKING) return true;
        back = false;
        w.route.legsEnd(step == CompanionTravel.Step.NEAR);
        return false;
    }

    /** The road again from where he stands; a count of blocks less what the water took of it. Refused, the road is kept. */
    private CompanionActionResult walk() {
        w.owner.setFollowing(false);
        int rest = left == 0 ? 0 : (int) Math.max(1, Math.round(left - (w.owner.getX() - x) * dirX - (w.owner.getZ() - z) * dirZ));
        CompanionActionResult result = w.owner.startWork("walk_heading", item, rest);
        if (result.success()) drop();
        return result;
    }

    private CompanionActionResult begun(Stage next, CompanionActionResult result) {
        if (result.success() && w.isActive()) { stage = next; paused = false; job = w.activeTaskId(); order = null; }
        return result;
    }

    /** A boat in his bag, by the water near by, or the player's to hand over (CompanionBoatCrossing says so). */
    private boolean boatAbout(ServerPlayer player) {
        var owner = w.owner;
        // A boat he or the player sits in will do (the crossing asks the player out of his own); one with a chest never.
        return CompanionBoatClutch.boatSlot(owner, false) >= 0 || player.getInventory().contains(stack -> stack.getItem() instanceof BoatItem && !stack.is(ItemTags.CHEST_BOATS))
                || player.getVehicle() instanceof Boat theirs && !(theirs instanceof ChestBoat) || owner.getVehicle() instanceof Boat
                || !CompanionBoatRoute.nearbyBoats(owner, player.serverLevel(), player, boat -> CompanionBoatSeats.canBoard(owner, boat, false)).isEmpty();
    }

    /** A two-seat boat or raft the planks and logs in his bag make, by the game's own recipes; null when none. */
    private String craftable() {
        if (!(w.owner.level() instanceof ServerLevel level)) return null;
        var bag = new CompanionBag(w.owner).carriedForPlan();
        for (Item boat : BuiltInRegistries.ITEM) {
            if (!(boat instanceof BoatItem) || boat.builtInRegistryHolder().is(ItemTags.CHEST_BOATS)) continue;
            String id = BuiltInRegistries.ITEM.getKey(boat).toString();
            if (CompanionCrafting.plan(level, bag, id, 1, w.owner.hasCraftingTableNearby()).success()) return id;
        }
        return null;
    }

    private boolean here() { return world == w.owner.level().dimension() && w.owner.level().getGameTime() - at <= KEPT; }

    private boolean near(double px, double pz) { return Math.hypot(x - px, z - pz) <= NEAR; }

    void save(CompoundTag kept) {
        if (stage == Stage.NONE) return;
        CompoundTag tag = new CompoundTag();
        tag.putString("Stage", stage.name()); tag.putString("Item", item); tag.putInt("Left", left);
        tag.putDouble("DirX", dirX); tag.putDouble("DirZ", dirZ); tag.putDouble("X", x); tag.putDouble("Z", z);
        tag.putString("World", world.location().toString()); tag.putLong("At", at);
        tag.putDouble("Y", y);
        kept.put(KEY, tag);
    }

    /** A work under way does not come back with a save: a crossing begun waits for «продолжай». */
    void load(CompoundTag kept) {
        drop(); told = 0; order = null; mark = w.taskId;
        if (!kept.contains(KEY)) return;
        CompoundTag tag = kept.getCompound(KEY);
        stage = Stage.valueOf(tag.getString("Stage")); paused = stage != Stage.ASKED;
        item = tag.getString("Item"); left = tag.getInt("Left");
        dirX = tag.getDouble("DirX"); dirZ = tag.getDouble("DirZ"); x = tag.getDouble("X"); z = tag.getDouble("Z");
        world = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("World"))); at = tag.getLong("At");
        y = tag.contains("Y") ? tag.getDouble("Y") : w.owner.getY();
    }
}
