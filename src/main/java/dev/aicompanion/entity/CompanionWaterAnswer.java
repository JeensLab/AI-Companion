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
 * queue speaks only of the work it gave) says its own end. «Обходим» is the walk itself again, round by the side he named
 * (walk_heading «round», CompanionWayRound).
 */
final class CompanionWaterAnswer {
    /** The walk_heading item of «обходим». */
    static final String ROUND_ITEM = "round";

    /** MAKE, ROW: the work of that step is on. ASHORE: he is over, the road is still to be taken up. ROUND: on the way round. */
    private enum Stage { NONE, ASKED, MAKE, ROW, ASHORE, ROUND }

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
    /** The way round he named: blocks to the side of the course, right positive; 0 when he named none. */
    private int side;
    /** The walk being begun is the way round, or one the player told him to swim (CompanionCourse.begin). */
    boolean rounding, swimming;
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
    void asked(String item, int left, double dirX, double dirZ, int side) {
        stage = Stage.ASKED; paused = false; mark = w.taskId; this.side = side;
        this.item = item; this.left = left; this.dirX = dirX; this.dirZ = dirZ;
        x = w.owner.getX(); z = w.owner.getZ(); world = w.owner.level().dimension(); at = w.owner.level().getGameTime();
        y = w.owner.getY();
    }

    void drop() { stage = Stage.NONE; paused = false; }

    /**
     * The way round led nowhere: the swim is asked about where he stands now, and what is left of the road is counted from here, not
     * from where he first asked.
     */
    void roundFailed() {
        if (stage == Stage.ROUND) asked(item, rest(), dirX, dirZ, 0);
    }

    /** The walk ticks: any but the way round is another road, or this one taken up again. */
    void walking(long work) {
        if (stage == Stage.ROUND && (job == 0 || job == work)) job = work;
        else drop();
    }

    /** He is past the water on his way round: what is left is an ordinary walk. */
    void rounded() { if (stage == Stage.ROUND) drop(); }

    /** An order of the player's, before it is taken: whether it takes the road away is seen by what it does. */
    void order(String action) { order = action; }

    /** «Плывём»: null when there is no such question here, or nothing to cross on can be had. */
    CompanionActionResult answer() {
        // The same word again over a crossing broken off is «продолжай».
        if (paused && stage != Stage.ROUND) return resume(false);
        var owner = w.owner;
        ServerPlayer player = owner.getOwnerPlayer();
        // On the way round, stopped or not, he has changed his mind: the water after all.
        if (!(stage == Stage.ROUND || stage == Stage.ASKED && asking()) || !here() || !owner.boatCrossing() || player == null) return null;
        boolean boat = boatAbout(player), wood = !boat && craftable() != null;
        boolean fromRound = stage == Stage.ROUND;
        // The walk round, if it is still on, gives way: nothing else can begin under it.
        if (fromRound && w.isActive() && w.activeTaskId() == job) owner.stopGathering();
        CompanionActionResult result = boat ? row() : wood ? make() : fromRound ? swim() : null;
        // Refused, the walk is gone: the road waits.
        if (fromRound && !result.success()) { stage = Stage.ROUND; paused = true; mark = w.taskId; }
        return result;
    }

    /** «Обходим»: the walk again, round by the side he named. */
    CompanionActionResult round() {
        if (!(stage == Stage.ROUND || stage == Stage.ASKED && asking() || notCrossed()) || !here()) return CompanionActionResult.failed("Обходить сейчас нечего.");
        if (side == 0) return CompanionActionResult.failed("Тут обойти негде. Могу переплыть — скажи «плывём».");
        rounding = true;
        CompanionActionResult refused = w.course.begin(item, rest());
        rounding = false;
        if (refused == null) { stage = Stage.ROUND; paused = false; job = 0; order = null; }
        return refused;
    }

    /** The crossing came to nothing and he is still on the shore he asked at: the way round he named is as good as it was. */
    private boolean notCrossed() {
        var owner = w.owner;
        return paused && (stage == Stage.ROW || stage == Stage.MAKE) && side != 0 && asking()
                && !owner.isPassenger() && !owner.isInWater() && (owner.getX() - x) * dirX + (owner.getZ() - z) * dirZ <= OFFSHORE;
    }

    /** No boat and nothing to make one of: along the road by swimming. */
    private CompanionActionResult swim() {
        w.owner.setFollowing(false);
        swimming = true;
        CompanionActionResult result = w.owner.startWork("walk_heading", item, rest());
        swimming = false;
        if (result.success()) drop();
        return result;
    }

    /** The closing his question was asked at, wherever he answers from. */
    boolean askedAt(double atX, double atZ) { return Math.hypot(atX - x, atZ - z) < 1; }

    /** Blocks along the line from {@code fromX, fromZ} to where he asked. */
    double askedAlong(double fromX, double fromZ, double lineX, double lineZ) { return (x - fromX) * lineX + (z - fromZ) * lineZ; }

    /** How far to the side of the line from where he stands the way round lies, a few blocks clear of the water's edge. */
    double aside(double lineX, double lineZ) {
        int off = side + 4 * Integer.signum(side);
        return (x - dirZ * off - w.owner.getX()) * -lineZ + (z + dirX * off - w.owner.getZ()) * lineX;
    }

    /** His question is the last thing said, and he or his player still stand on that shore. */
    private boolean asking() {
        var player = w.owner.getOwnerPlayer();
        return w.taskId == mark && (near(w.owner.getX(), w.owner.getZ()) || player != null && near(player.getX(), player.getZ()));
    }

    /** A count of blocks less what the way has taken of it; 0 for none. */
    private int rest() {
        return left == 0 ? 0 : (int) Math.clamp(Math.round(left - (w.owner.getX() - x) * dirX - (w.owner.getZ() - z) * dirZ), 1, CompanionCourse.MAX_BLOCKS);
    }

    /** «Продолжай»: the step broken off; null when there is none. {@code tell}: no queue waits for it, so he says its end. */
    CompanionActionResult resume(boolean tell) {
        ServerPlayer player = w.owner.getOwnerPlayer();
        if (!paused || !here() || player == null) return null;
        if (w.owner.hasActiveWorkOrder()) return CompanionActionResult.blocked("Сначала закончу текущую работу.");
        if (stage == Stage.ROUND) {
            CompanionActionResult again = w.owner.startWork("walk_heading", ROUND_ITEM, 1);
            if (tell) mine(again);
            return again;
        }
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
        // The client reads «обходим» as an order only at 1; at 2, on the way round, «плывём» takes the walk's place.
        boolean on = stage != Stage.NONE && here();
        // A crossing that came to nothing leaves the way round as open as one stopped on it.
        Stage stage = notCrossed() ? Stage.ROUND : this.stage;
        w.owner.getEntityData().set(CompanionEntity.DATA_WATER_QUESTION,
                on && (stage == Stage.ASKED && asking() || stage == Stage.ROUND && paused) ? 1 : on && stage == Stage.ROUND ? 2 : 0);
        // Any walk he leads, a pet trip aside: 2 with a boat about, looked for twice a second (CompanionHeadingCommands.leavesTheRound).
        boolean led = w.isActive() && w.job == CompanionWork.Job.COURSE && w.activePet == null;
        var player = w.owner.getOwnerPlayer();
        w.owner.getEntityData().set(CompanionEntity.DATA_LEADING, !led ? 0 : w.owner.tickCount % 10 != 0
                ? Math.max(1, w.owner.getEntityData().get(CompanionEntity.DATA_LEADING)) : player != null && w.owner.boatCrossing() && boatAbout(player) ? 2 : 1);
        if (words.isEmpty()) return;
        w.owner.autonomySay(words.strip(), false);
        words = "";
    }

    private void advance() {
        if (stage == Stage.NONE && told == 0) return;
        // The way round has its work number once the walk is taken.
        if (stage == Stage.ROUND && !paused && job == 0 && w.isActive()) job = w.activeTaskId();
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
            // Cut off with no order yet: the player's doing (the queue ends the work first), nothing to say of it.
            case ROUND -> { if (result.success()) drop(); else if (cancelled) paused = true; else halted(); }
            case NONE, ASKED -> { }
        }
    }

    private void halted() {
        paused = true;
        say(notCrossed() ? "Скажи «обходим» — поведу в обход, или «продолжай» — попробую переплыть ещё раз." : "Дорогу помню: скажи «продолжай» — поведу дальше.");
    }

    /** A step begun from the tick: its end is his to tell; refused, he says why once and waits for «продолжай». */
    private void step(CompanionActionResult result) {
        if (result.success()) { mine(result); return; }
        paused = true; mark = w.taskId;
        say(result.message());
    }

    private void say(String said) { words += " " + said; }

    void mine(CompanionActionResult result) { if (result.success() && w.isActive()) told = w.activeTaskId(); }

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
        CompanionActionResult result = w.owner.startWork("walk_heading", item, rest());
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
        tag.putString("Stage", stage.name()); tag.putString("Item", item); tag.putInt("Left", left); tag.putInt("Side", side);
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
        item = tag.getString("Item"); left = tag.getInt("Left"); side = tag.getInt("Side");
        dirX = tag.getDouble("DirX"); dirZ = tag.getDouble("DirZ"); x = tag.getDouble("X"); z = tag.getDouble("Z");
        world = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("World"))); at = tag.getLong("At");
        y = tag.contains("Y") ? tag.getDouble("Y") : w.owner.getY();
    }
}
