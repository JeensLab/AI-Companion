package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * «Плывём» to his own «Плывём или обходим?» (CompanionCourse.closedWay): a boat, one of his own making if need be, across on the course
 * of the road, and the road goes on from the far shore. The question holds till another order of the player's; «стоп» on the way
 * stops the step under way, and «продолжай» takes it up again.
 */
final class CompanionWaterAnswer {
    /** MAKE, ROW: the work of that step is on. ASHORE: he is over, the road is still to be taken up. */
    private enum Stage { NONE, ASKED, MAKE, ROW, ASHORE }

    /** As long as the walk broken off is remembered (CompanionCourseMemory). */
    private static final long KEPT = 20L * 60 * 30;
    /** He or his player this near where he asked: still the same shore. */
    private static final double NEAR = 12;
    private static final String KEY = "Water";

    private final CompanionWork w;
    private Stage stage = Stage.NONE;
    private boolean paused;
    private String item;
    private int left;
    /** The course of the road, and where it was closed. */
    private double dirX, dirZ, x, z;
    private ResourceKey<Level> world;
    private long at, job;
    /** A row_boat order being given is the ferry (CompanionBoatCrossing). */
    boolean starting;

    CompanionWaterAnswer(CompanionWork w) { this.w = w; }

    /** Wide water has closed the way: {@code item} and {@code left} are what goes on past it. */
    void asked(String item, int left, double dirX, double dirZ) {
        stage = Stage.ASKED; paused = false;
        this.item = item; this.left = left; this.dirX = dirX; this.dirZ = dirZ;
        x = w.owner.getX(); z = w.owner.getZ(); world = w.owner.level().dimension(); at = w.owner.level().getGameTime();
    }

    void drop() { stage = Stage.NONE; paused = false; }

    /** An order of the player's: the question is off; «стоп» and «жди» only halt a crossing under way. */
    void order(String action) {
        if (stage == Stage.ASKED || !"stop".equals(action) && !"wait".equals(action)) drop();
    }

    /** «Плывём»: null when there is no such question here, or nothing to cross on can be had. */
    CompanionActionResult answer() {
        var owner = w.owner;
        ServerPlayer player = owner.getOwnerPlayer();
        if (stage != Stage.ASKED || !here() || !owner.boatCrossing() || player == null || player.getVehicle() instanceof Boat
                || !(near(owner.getX(), owner.getZ()) || near(player.getX(), player.getZ()))) return null;
        return boatAbout(player) ? row() : craftable() != null ? make() : null;
    }

    /** «Продолжай»: the step «стоп» broke off; null when there is none. */
    CompanionActionResult resume() {
        ServerPlayer player = w.owner.getOwnerPlayer();
        if (!paused || !here() || player == null) return null;
        if (w.owner.hasActiveWorkOrder()) return CompanionActionResult.blocked("Сначала закончу текущую работу.");
        return switch (stage) {
            case MAKE -> boatAbout(player) ? row() : craftable() != null ? make() : walk();
            case ROW -> across() ? walk() : row();
            case ASHORE -> walk();
            case NONE, ASKED -> null;
        };
    }

    /** Ashore past the water already («стоп» as he waited there for the player to get out): water is asked about only past 32 blocks. */
    private boolean across() {
        var owner = w.owner;
        return !owner.isPassenger() && !owner.isInWater() && owner.onGround() && (owner.getX() - x) * dirX + (owner.getZ() - z) * dirZ > 32;
    }

    /** He has stepped out on the far shore. */
    void ashore() { if (stage == Stage.ROW) stage = Stage.ASHORE; }

    /** Every tick (CompanionBoatRide): the step's work over, the next one begins. */
    void tick() {
        if (stage == Stage.NONE || stage == Stage.ASKED || paused) return;
        if (w.isActive()) {
            if (w.activeTaskId() != job) drop();
            return;
        }
        var result = w.results.lastId() == job ? w.results.last() : null;
        if (result == null || !here()) { drop(); return; }
        if (result.status() == CompanionActionResult.Status.CANCELLED) { paused = true; return; }
        switch (stage) {
            case MAKE -> { if (result.success()) row(); else walk(); }
            case ASHORE -> walk();
            case ROW, NONE, ASKED -> drop();
        }
    }

    private CompanionActionResult make() { return begun(Stage.MAKE, w.owner.startWork("bench_craft", craftable(), 1)); }

    private CompanionActionResult row() {
        float yaw = (float) Math.toDegrees(Math.atan2(-dirX, dirZ));
        starting = true;
        CompanionActionResult result = w.owner.startWork(CompanionBoatCrossing.ACTION, "ride:sight:" + yaw, 1);
        starting = false;
        return begun(Stage.ROW, result);
    }

    /** The road again from where he stands; a count of blocks less what the water took of it. */
    private CompanionActionResult walk() {
        drop();
        w.owner.setFollowing(false);
        int rest = left == 0 ? 0 : (int) Math.max(1, Math.round(left - (w.owner.getX() - x) * dirX - (w.owner.getZ() - z) * dirZ));
        return w.owner.startWork("walk_heading", item, rest);
    }

    private CompanionActionResult begun(Stage next, CompanionActionResult result) {
        if (result.success() && w.isActive()) { stage = next; paused = false; job = w.activeTaskId(); }
        return result;
    }

    /** A boat in his bag, by the water near by, or the player's to hand over (CompanionBoatCrossing says so). */
    private boolean boatAbout(ServerPlayer player) {
        var owner = w.owner;
        return CompanionBoatClutch.boatSlot(owner, false) >= 0 || player.getInventory().contains(stack -> stack.getItem() instanceof BoatItem)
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
        kept.put(KEY, tag);
    }

    /** A work under way does not come back with a save: a crossing begun waits for «продолжай». */
    void load(CompoundTag kept) {
        drop();
        if (!kept.contains(KEY)) return;
        CompoundTag tag = kept.getCompound(KEY);
        stage = Stage.valueOf(tag.getString("Stage")); paused = stage != Stage.ASKED;
        item = tag.getString("Item"); left = tag.getInt("Left");
        dirX = tag.getDouble("DirX"); dirZ = tag.getDouble("DirZ"); x = tag.getDouble("X"); z = tag.getDouble("Z");
        world = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("World"))); at = tag.getLong("At");
    }
}
