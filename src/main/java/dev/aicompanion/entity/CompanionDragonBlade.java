package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The companion's sword or axe at the Ender Dragon sitting on the exit portal, under the player's
 * «Бить Дракона Края мечом» switch. He leaves the fight at take-off, at the third breath, with low
 * health, no weapon, the switch off, once enough is taken off it, or when yielding the kill to a nearby player.
 */
public final class CompanionDragonBlade {
    private static final ResourceKey<DamageType> BLADE = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "companion_blade"));
    /** He does not go in at this health or less, and does again once above the second: a bite is 10, a wing 5. */
    static final float MIN_HEALTH = 10, RESUME_HEALTH = 14;
    /** The breath of its sitting after which he stays out of it (it flies off after the fourth). */
    static final int LEAVES_AT_FLAME = 3;
    /**
     * It flies off once what it took sitting passes a quarter of its health (EnderDragon.hurt), and its turn to the way out sweeps the
     * wings over all round it: he does not deal the blow that sends it in the landing that filled the count, so he stops when the count and his
     * next blow (what {@link #strike} would take off, by the part it is at) and this much to spare pass the quarter. The spare is for
     * rounding of the health, not for the others: a player's blow in the same sitting may still send it off while he is at it, and then
     * he is out at the take-off as at any.
     */
    static final float BLOW_SPARE = 1;
    /** The reach of a player's blow, and what a stand keeps of it to spare: the dragon turns a little. */
    static final double REACH = 3, SPARE = .2;
    /** The stands looked at: the cells this many blocks round the head's, each way. */
    private static final int AROUND = 4;
    /**
     * The breath's cloud, and what he keeps clear of it: past the margin of the breath's own reflex (CompanionDragonBreath), or it walks
     * him out of the cell he waits in; the cells he waits in: this far past the head and this far to a side of it.
     */
    private static final double CLOUDS_AROUND = 32;
    private static final double CLOUD = 5, CLOUD_SPARE = CompanionDragonBreath.MARGIN + .5;
    /**
     * How far off a cloud the ground he walks by keeps: more than the breath's margin, so the walk does not set it off, and less than
     * CLOUD_SPARE, so that where a growing cloud stops his blows the first steps away still pass (the stands keep the breath's WALL).
     */
    private static final double WAY_CLOUD = CompanionDragonBreath.MARGIN + .25;
    private static final double[] WAIT_AHEAD = {-.5, .5, 1.5, 2.5, 3.5}, WAIT_ABREAST = {6.5, 7.5, 8.5};
    /** Within this of the head he waits where he is: from there he is at his stand in the three seconds between the breaths. From farther he goes round to it while it breathes. */
    private static final double BY_HEAD = 10;
    /** Where in a cell he may stand, all of him over it: its middle first, and off it where the dragon sits askew to the blocks and no middle is out of its bite, wings and lane. */
    private static final double[] IN_CELL = {.5, .3, .7};
    /** A place off the middle keeps this much farther from a cloud that lies: it grows by so much in the ten seconds the way round the dragon takes, and the place would be gone as he comes. */
    private static final double CLOUD_GROWS = 1.5;
    /** A stand keeps this far clear of the bite, and he steps back when he is within the second of it, now or as it will turn in {@link #TURNS} ticks. */
    private static final double CLEAR = .4, TOO_NEAR = .1, UNDER = .05;
    private static final int TURNS = 8;
    /** How high a jump takes him. */
    private static final double JUMP = 1.25;
    /** A drop this deep does not hurt him: a deeper one on his way is a hole. */
    private static final double DROP = 3;
    /** A stand keeps this far from the lane before its head. */
    private static final double LANE_SPARE = .5;
    /** Where the wings throw he walks round the dragon: on a circle this far from its middle (its wings' throw reaches 13), in steps of this many radians. */
    private static final double ORBIT = 14.5, ORBIT_STEP = Math.PI / 4;
    /** Its wings' throw reaches this far round them (EnderDragon.aiStep: the part's box inflated by 4, 2, 4 and lowered by 2), and he keeps this much farther off. */
    private static final double THROW = 4, THROW_SPARE = .4;
    /** After he stepped back from the turning head, he does not come again for this long (ticks). */
    private static final int COOL = 40;
    /** The weapon and the health, and a stand, are looked at this often (ticks): none changes faster. */
    private static final int LOOK_EVERY = 10, GEAR_EVERY = 20;
    /** How near the stand he walks to (the stand was chosen with the reach to spare, so to its very middle), and to the places on the way. */
    private static final double NEAR = .15, WAY_NEAR = 2.5;
    /** A walk that comes no nearer for this long (ticks) is given up. */
    private static final int STUCK_FOR = 60;
    /** Walking out, he goes on to this far from the dragon (the ring of the ram is 18), and is the ring's again. */
    private static final double OUT = 19;
    /**
     * Following, he leaves the dragon for the player once the player is this far from it (horizontally), and is at it again once the player is this
     * near. Measured from the dragon, not from him: at the stand by its head he is a few blocks from it, and a lead kept to him would send him
     * back and forth for a player who shoots from afar.
     */
    private static final double PLAYER_FAR = 30, PLAYER_BACK = 24;

    /** The owner this near the portal (horizontally) is at its side in a few seconds' sprint, in time for the blow that matters. */
    private static final double TAKES_OVER = 16;

    static final String GOING_IN = "Сел — бью сбоку!";
    static final String TAKE_IT = "Добивай, он твой!";
    /** With nobody within this of it across (and ten up or down) the sitting dragon flies off after five seconds (DragonSittingScanningPhase). */
    private static final double KEEPS_IT = 20;
    static final String COME_CLOSER = "Встань ближе к порталу — дольше просидит.";

    private final CompanionEntity c;
    private boolean on = true;
    private EnderDragon dragon;
    /** The part his next blow reaches, where he stands or at the stand he goes to (null: not known yet). */
    private EnderDragonPart reach;
    private boolean engaged, healthy = true, armed, told, toldCloser, waiting, leaving, playerFar, offered;
    private int lookedAt = -LOOK_EVERY, gearAt = -GEAR_EVERY, blows, coolUntil;
    /** The tick the blow was left to the player at (-1: it is not). Not saved: after a reload he may leave it to them once more. */
    private int yieldedAt = -1;
    /** The breath's clouds about the dragon and the tick they were looked up at: one look serves a tick. */
    private java.util.List<AreaEffectCloud> clouds = java.util.List.of();
    private int cloudsAt = -1;
    /** The tick he was asked last: asked twice in one (the ring's goal, then his own), he looks once. */
    private int askedAt = -1;
    private Vec3 stand, wayFor;
    private java.util.List<Vec3> way = java.util.List.of();
    private int wayAt, wayMovedAt;
    private double wayBest;
    /**
     * A walk came no nearer: until a blow, real progress toward the stand or the take-off, no way is straight, and after a walk on the circle the
     * other way round comes first.
     */
    private boolean notStraight;
    /** How far from the stand he was then: real progress is WAY_NEAR nearer than that. */
    private double stuckAway;
    /** He is up against a step he may not jump (the last {@link #walkTo}). */
    private boolean held;
    /** Which way round the dragon the chosen way goes (1 or -1, 0 straight), and which way he got stuck on: the shorter side may be another from where he stuck. */
    private int wayDir, stuckDir;

    CompanionDragonBlade(CompanionEntity c) { this.c = c; }

    /** The player's switch «Бить Дракона Края мечом» (not saved). Off, he does not go to the sitting dragon: the ring keeps him out. */
    public static void setOn(CompanionEntity companion, boolean on) { companion.endCrystals.blade.on = on; }

    boolean on() { return on; }

    /** A new fight: told about again from the start. */
    void newFight() { told = toldCloser = leaving = engaged = offered = false; coolUntil = 0; yieldedAt = -1; stand = wayFor = null; reach = null; lookedAt = -LOOK_EVERY; notStraight = false; stuckDir = 0; }

    /** The blows he has dealt, for a test and the journal. */
    int blows() { return blows; }

    /** He is to go at the dragon sitting there, or is at it (asked by the crystals' reflex, which comes first). */
    boolean wanted(ServerLevel level) {
        if (askedAt == c.tickCount) return engaged || leaving;
        askedAt = c.tickCount;
        dragon = on ? c.dragonBreath.ram.sitting() : null;
        boolean breath = dragon != null && c.dragonBreath.ram.flaming();
        if (breath != waiting) { waiting = breath; stand = wayFor = null; lookedAt = -LOOK_EVERY; }
        // Off its seat: the next landing starts over, and its part is looked for anew (a head's of the last one says nothing of the room left).
        if (dragon == null) { reach = null; notStraight = false; stuckDir = 0; }
        // The blow is the player's for the landing it was left to them at (also one he was not asked through, under «стоп»), and while they stay near.
        else if (yieldedAt >= 0 && (yieldedAt <= c.dragonBreath.ram.offSeatAt() || !playerNear())) yieldedAt = -1;
        String why = !on ? "switched off" : dragon == null ? "not sitting" : c.dragonBreath.ram.flames() >= LEAVES_AT_FLAME ? "flames"
                : yieldedAt >= 0 ? "yield"
                : holdsBack(nextBlow(level)) ? "enough" : c.tickCount < coolUntil ? "cooling" : !gear() ? "no weapon or hurt"
                : playerFar(level) ? "player far" : engaged && bites(c.getBoundingBox(), TOO_NEAR) ? "head turns" : !aim() ? "no stand" : null;
        if ("head turns".equals(why)) coolUntil = c.tickCount + COOL;
        // Out of this landing for good (the third breath, the dragon's count, the blow left to the player): not left to the ring's goal to find a way, the wings of the take-off to come, but walked straight out.
        leaving = dragon != null && (engaged || leaving) && ("flames".equals(why) || "enough".equals(why) || "yield".equals(why)) && awayFrom() < OUT;
        if (engaged == (why == null)) return engaged || leaving;
        engaged = why == null;
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), engaged ? "dragon_blade_in" : "dragon_blade_out", "why", engaged ? "" : why, "flames", dragon == null ? 0 : c.dragonBreath.ram.flames(),
                "blows", blows, "health", c.getHealth());
        if (!engaged) stand = wayFor = null;
        return engaged || leaving;
    }

    boolean leaving() { return leaving; }
    boolean engaged() { return engaged; }

    private double awayFrom() { return Math.hypot(c.getX() - dragon.getX(), c.getZ() - dragon.getZ()); }

    /**
     * Following, the player is far from the dragon: he is the player's, not at the dragon. Not following (told to stay or to guard) there is no
     * lead to keep: he strikes only from where he is ({@link #aim}). A player who is off-line or in another dimension is as far as can be
     * (nobody to shoot from afar, nor to turn the dragon his way): he is not sent to the dragon alone.
     */
    private boolean playerFar(ServerLevel level) {
        if (!c.following) return false;
        ServerPlayer player = c.getOwnerPlayer();
        if (player == null) return playerFar = c.ownerId != null;
        double away = Math.hypot(player.getX() - dragon.getX(), player.getZ() - dragon.getZ());
        return playerFar = away > (playerFar ? PLAYER_BACK : PLAYER_FAR);
    }

    /** A sword or an axe in the hand or the bag (looked at every second or so) and health enough (every time he is asked, every other tick: a bite is 10 at once). */
    private boolean gear() {
        if (c.tickCount - gearAt >= GEAR_EVERY) {
            gearAt = c.tickCount;
            armed = c.equipment.hasMeleeWeapon();
        }
        healthy = c.getHealth() > (healthy ? MIN_HEALTH : RESUME_HEALTH);
        return armed && healthy;
    }

    /**
     * Whether there is somewhere to strike from: here, or a stand beside the head (looked for every few ticks, kept while it serves). Told to
     * stay or to guard, only here: he does not leave the place he was set at, as at the crystals (CompanionEndCrystals.wanted).
     */
    private boolean aim() {
        if (waiting) return aimWait();
        EnderDragonPart here = hereBlow();
        if (here != null) { reach = here; return true; }
        if (!c.following) { stand = null; return false; }
        if (c.tickCount - lookedAt >= LOOK_EVERY) {
            lookedAt = c.tickCount;
            if (stand == null || !usable(stand)) {
                stand = pickStand();
                if (stand != null) reach = blow(eyeAt(stand), SPARE);
            }
        }
        return stand != null;
    }

    /** While it breathes: out of the cloud, by the head, where he stands; or a cell like that (looked for every few ticks); with none, where he is, if that is out of it all. */
    private boolean aimWait() {
        boolean here = waitOk(c.getBoundingBox());
        if (here && (byHead() || !c.following)) { stand = wayFor = null; return true; }
        if (!c.following) { stand = null; return false; }
        if (c.tickCount - lookedAt >= LOOK_EVERY || stand == null && !here) {
            lookedAt = c.tickCount;
            if (stand == null || !waitOk(boxAt(stand))) stand = pickWait();
        }
        return stand != null || here;
    }

    private boolean byHead() { return Math.hypot(c.getX() - dragon.head.getX(), c.getZ() - dragon.head.getZ()) <= BY_HEAD; }

    /** Where its breath settles (DragonSittingFlamingPhase): a cloud five round, the head's length and a half before the head. */
    private Vec3 cloud() {
        Vec3 along = new Vec3(dragon.head.getX() - dragon.getX(), 0, dragon.head.getZ() - dragon.getZ()).normalize();
        return new Vec3(dragon.head.getX() + along.x * CLOUD / 2, 0, dragon.head.getZ() + along.z * CLOUD / 2);
    }

    /** A place to wait out the breath: clear of the cloud to come and those that lie, the wings, the lane and the bite. */
    private boolean waitOk(AABB him) {
        Vec3 at = him.getCenter(), cloud = cloud();
        return Math.hypot(at.x - cloud.x, at.z - cloud.z) >= CLOUD + CLOUD_SPARE && safe(him) && !c.dragonBreath.ram.inLane(at.x, at.z, LANE_SPARE) && !cloudNear(at.x, him.minY, at.z);
    }

    /**
     * Whether the breath's cloud that lies about (a fireball's, thirty seconds, growing to seven) is within the wall of the ways of the
     * breath's reflex of a place: it walks him out of there at the margin, and the stand he walked to is then the one he walks to again.
     */
    private boolean cloudNear(double x, double y, double z) { return cloudNear(x, y, z, CompanionDragonBreath.WALL); }

    private boolean cloudNear(double x, double y, double z, double margin) {
        if (cloudsAt != c.tickCount) {
            cloudsAt = c.tickCount;
            clouds = CompanionDragonBreath.clouds(c.level(), new AABB(dragon.getX() - CLOUDS_AROUND, dragon.getY() - 8, dragon.getZ() - CLOUDS_AROUND, dragon.getX() + CLOUDS_AROUND, dragon.getY() + 8, dragon.getZ() + CLOUDS_AROUND));
        }
        return CompanionDragonBreath.near(clouds, x, y, z, margin);
    }

    /** The part he reaches from where he stands, if that is a place to strike from: out of the bite and the throw, and not at the edge of a cloud (his stands keep farther off it, or he would leave them at once). */
    private EnderDragonPart hereBlow() {
        EnderDragonPart part = blow(c.getEyePosition(), 0);
        return part != null && safe(c.getBoundingBox()) && !cloudNear(c.getX(), c.getY(), c.getZ(), CLOUD_SPARE) ? part : null;
    }

    /** The nearest to him of the cells beside the cloud's edge, by the head. */
    private Vec3 pickWait() {
        double fx = c.dragonBreath.ram.frontX(), fz = c.dragonBreath.ram.frontZ();
        int height = dragon.head.getBlockY() - 3;
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        for (double ahead : WAIT_AHEAD) for (double abreast : WAIT_ABREAST) for (int side = -1; side <= 1; side += 2) {
            BlockPos cell = c.dragonBreath.standAt(dragon.head.getX() + fx * ahead - fz * abreast * side, height, dragon.head.getZ() + fz * ahead + fx * abreast * side);
            if (cell == null || !waitOk(boxAt(cell.getBottomCenter()))) continue;
            double d = cell.distToCenterSqr(c.position());
            if (d < least) { best = cell.getBottomCenter(); least = d; }
        }
        return best;
    }

    private static AABB boxAt(Vec3 at) { return new AABB(at.x - .3, at.y, at.z - .3, at.x + .3, at.y + 1.8, at.z + .3); }

    private static Vec3 eyeAt(Vec3 at) { return at.add(0, 1.62, 0); }

    /** A place where its head does not bite, nor its wings throw. */
    private boolean safe(AABB him) { return !bites(him, CLEAR) && !thrown(him); }

    private boolean usable(Vec3 at) {
        return safe(boxAt(at)) && !c.dragonBreath.ram.inLane(at.x, at.z, LANE_SPARE) && !cloudNear(at.x, at.y, at.z) && blow(eyeAt(at), SPARE) != null;
    }

    /**
     * Whether the head or the neck would bite someone in {@code him} within {@code clear} blocks to spare, as they are or as they will be
     * in {@link #TURNS} ticks if it keeps turning at the rate it does (yRotA, the degrees a tick).
     */
    private boolean bites(AABB him, double clear) {
        double now = Math.toRadians(dragon.getYRot()), turn = Math.toRadians(dragon.getYRot() + dragon.yRotA * TURNS);
        for (EnderDragonPart part : new EnderDragonPart[]{dragon.head, neck()}) {
            double reach = Math.hypot(part.getX() - dragon.getX(), part.getZ() - dragon.getZ());
            AABB later = part.getBoundingBox().move(reach * (Math.sin(turn) - Math.sin(now)), 0, reach * (Math.cos(now) - Math.cos(turn)));
            if (part.getBoundingBox().inflate(1 + clear, 1 + UNDER, 1 + clear).intersects(him) || later.inflate(1 + clear, 1 + UNDER, 1 + clear).intersects(him)) return true;
        }
        return false;
    }

    private EnderDragonPart neck() {
        for (EnderDragonPart part : dragon.getSubEntities()) if (part.name.equals("neck")) return part;
        return dragon.head;
    }

    /** Whether the wings would throw someone in {@code him}. */
    private boolean thrown(AABB him) {
        for (EnderDragonPart part : dragon.getSubEntities())
            if (part.name.equals("wing") && part.getBoundingBox().inflate(THROW + THROW_SPARE, 2 + THROW_SPARE, THROW + THROW_SPARE).move(0, -2, 0).intersects(him)) return true;
        return false;
    }

    /** The part a blow from the eye at {@code eye} reaches, with {@code spare} blocks of the reach to spare and nothing but air between: the head first. */
    private EnderDragonPart blow(Vec3 eye, double spare) {
        EnderDragonPart best = null;
        double reach = REACH - spare, least = Double.MAX_VALUE;
        for (EnderDragonPart part : dragon.getSubEntities()) {
            double away = part.getBoundingBox().distanceToSqr(eye);
            if (away > reach * reach) continue;
            double rank = part == dragon.head ? away - 1000 : away;
            if (rank < least && seen(eye, part)) { best = part; least = rank; }
        }
        return best;
    }

    /** No block between the eye and the nearest point of the part. */
    private boolean seen(Vec3 eye, EnderDragonPart part) {
        AABB box = part.getBoundingBox();
        Vec3 to = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
        return c.level().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() == HitResult.Type.MISS;
    }

    /** The nearest to him of the cells by its head from which a blow reaches, where the head does not bite and the wings do not throw; with none by their middles, of the places off them. */
    private Vec3 pickStand() {
        int height = dragon.head.getBlockY() - 3, hx = dragon.head.getBlockX(), hz = dragon.head.getBlockZ();
        java.util.List<BlockPos> cells = new java.util.ArrayList<>();
        for (int dx = -AROUND; dx <= AROUND; dx++) for (int dz = -AROUND; dz <= AROUND; dz++) {
            BlockPos cell = c.dragonBreath.standAt(hx + dx + .5, height, hz + dz + .5);
            if (cell != null) cells.add(cell);
        }
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        for (double x : IN_CELL) for (double z : IN_CELL) {
            boolean middle = x == .5 && z == .5;
            for (BlockPos cell : cells) {
                Vec3 at = new Vec3(cell.getX() + x, cell.getY(), cell.getZ() + z);
                double d = at.distanceToSqr(c.position());
                if (d < least && usable(at) && (middle || !cloudNear(at.x, at.y, at.z, CompanionDragonBreath.WALL + CLOUD_GROWS))) { best = at; least = d; }
            }
            if (best != null && middle) return best;
        }
        return best;
    }

    /** Whether the ground from a to b is out of the wings' throw, the lane before the head and the clouds that lie (he walks it as a line, the search keeps to the walls on top of that). By the head, out of the breath, the wings may push him: they only push while it sits. */
    private boolean clear(double ax, double az, double bx, double bz) {
        boolean wings = !waiting || !byHead();
        double length = Math.hypot(bx - ax, bz - az);
        int steps = (int) Math.ceil(length / .5);
        for (int i = 1; i <= steps; i++) {
            double x = ax + (bx - ax) * i / steps, z = az + (bz - az) * i / steps;
            if (wings && thrown(new AABB(x - .3, c.getY(), z - .3, x + .3, c.getY() + 1.8, z + .3)) || c.dragonBreath.ram.inLane(x, z, LANE_SPARE) || cloudNear(x, c.getY(), z, WAY_CLOUD)) return false;
        }
        return true;
    }

    /**
     * Whether no wall or hole stops him on the way as {@link #tick} walks it: straight at each place, on to the next once within WAY_NEAR
     * of it, sliding along what he meets at a slant.
     */
    private boolean open(java.util.List<Vec3> places) {
        double x = c.getX(), y = c.getY(), z = c.getZ();
        for (int i = 0; i < places.size(); i++) {
            Vec3 to = places.get(i);
            double near = i == places.size() - 1 ? NEAR : WAY_NEAR;
            for (double away = Math.hypot(to.x - x, to.z - z); away > near; ) {
                double step = Math.min(.5, away) / away, nx = x + (to.x - x) * step, nz = z + (to.z - z) * step, ny = footing(nx, y, nz);
                if (Double.isNaN(ny)) ny = footing(nx, y, nz = z);
                if (Double.isNaN(ny)) ny = footing(nx = x, y, nz = z + (to.z - z) * step);
                double left = Math.hypot(to.x - nx, to.z - nz);
                if (Double.isNaN(ny) || left > away - .1) return false;
                x = nx; y = ny; z = nz; away = left;
            }
        }
        return true;
    }

    /** The height his feet come to at x, z from the height y, up by a jump or down by a safe drop; NaN with a wall or a hole there. */
    private double footing(double x, double y, double z) {
        double half = c.getBbWidth() / 2, top = Double.NEGATIVE_INFINITY;
        for (VoxelShape shape : c.level().getBlockCollisions(c, new AABB(x - half, y - DROP - .01, z - half, x + half, y + JUMP, z + half)))
            top = Math.max(top, shape.max(Direction.Axis.Y));
        boolean stands = top >= y - DROP - .01 && top <= y + JUMP && c.level().noCollision(c, new AABB(x - half, top, z - half, x + half, top + c.getBbHeight(), z + half));
        return stands ? top : Double.NaN;
    }

    /** The cells he walks by to {@code to}: straight if that ground is clear and open, else round the dragon on the circle, the way that is; with none open, the first that is clear. */
    private java.util.List<Vec3> wayTo(Vec3 to) {
        double cx = dragon.getX(), cz = dragon.getZ(), tx = to.x, tz = to.z;
        java.util.List<Vec3> shut = null;
        int shutDir = wayDir = 0;
        if (!notStraight && clear(c.getX(), c.getZ(), tx, tz)) {
            if (open(java.util.List.of(to))) return java.util.List.of(to);
            shut = java.util.List.of(to);
        }
        double from = Math.atan2(c.getZ() - cz, c.getX() - cx), turn = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(tz - cz, tx - cx) - from)) * Math.PI / 180;
        int near = turn >= 0 ? 1 : -1, first = stuckDir == near ? -near : near;
        for (int dir = first, k = 0; k < 2; k++, dir = -dir) {
            double span = dir == near ? Math.abs(turn) : 2 * Math.PI - Math.abs(turn);
            int n = Math.max(1, (int) Math.ceil(span / ORBIT_STEP));
            java.util.List<Vec3> cells = new java.util.ArrayList<>();
            double px = c.getX(), pz = c.getZ();
            boolean ok = true;
            for (int i = 0; i <= n && ok; i++) {
                double angle = from + dir * span * i / n;
                BlockPos cell = c.dragonBreath.standAt(cx + Math.cos(angle) * ORBIT, c.getBlockY(), cz + Math.sin(angle) * ORBIT);
                ok = cell != null && clear(px, pz, cell.getX() + .5, cell.getZ() + .5);
                if (ok) { cells.add(cell.getBottomCenter()); px = cell.getX() + .5; pz = cell.getZ() + .5; }
            }
            if (ok && clear(px, pz, tx, tz)) {
                cells.add(to);
                if (open(cells)) { wayDir = dir; return cells; }
                if (shut == null) { shut = cells; shutDir = dir; }
            }
        }
        // The walk itself may get past what the look stops at; what is not clear (a cloud, the wings) is no way at all.
        if (shut != null) { wayDir = shutDir; return shut; }
        // Both ways are shut: while it breathes he stays where he is safe, straight is under its wings and through what lies there.
        return java.util.List.of(waiting && waitOk(c.getBoundingBox()) ? c.position() : to);
    }

    void tick() {
        c.dragonBreath.ram.letIn(leaving);
        // Steered by himself: no walk of the travel's is on, and standing at his blows is no stall for the route recovery.
        c.movementIntent(null);
        if (leaving) {
            double dx = c.getX() - dragon.getX(), dz = c.getZ() - dragon.getZ(), d = Math.max(.1, Math.hypot(dx, dz));
            c.travel().reset();
            c.getNavigation().stop();
            // Held at a step he may not jump, the way out is the breath reflex's: it searches for one.
            if (walkTo(c.getX() + dx / d * 4, c.getY(), c.getZ() + dz / d * 4)) leaving = false;
            return;
        }
        if (!told) { told = true; c.endCrystals.say(GOING_IN); }
        if (!toldCloser && playerAway()) { toldCloser = true; c.endCrystals.say(COME_CLOSER); }
        // The weapon changed: the damage of it comes with the next tick (the attribute), no blow with the old one's.
        if (!CompanionEquipment.isMelee(c.getMainHandItem())) { c.equipment.takeMelee(); return; }
        EnderDragonPart part = waiting ? null : hereBlow();
        if (part != null) {
            c.travel().reset();
            c.getNavigation().stop();
            c.getLookControl().setLookAt(part.getBoundingBox().getCenter());
            strike(part);
            return;
        }
        if (stand == null) { if (waiting) c.getNavigation().stop(); return; }
        if (!stand.equals(wayFor)) { way = wayTo(stand); held = false; wayFor = stand; wayAt = 0; wayBest = Double.MAX_VALUE; wayMovedAt = c.tickCount; }
        double toStand = Math.hypot(stand.x - c.getX(), stand.z - c.getZ());
        if (notStraight && toStand < stuckAway - WAY_NEAR) { notStraight = false; stuckDir = 0; }
        // Steered along the lines it was found clear on, as a player walks to a spot he sees: the search for a way knows nothing of the wings.
        Vec3 next = way.get(wayAt);
        double away = Math.hypot(next.x - c.getX(), next.z - c.getZ());
        boolean last = wayAt == way.size() - 1;
        boolean there = away <= (last ? NEAR : WAY_NEAR);
        if (there && !last) {
            wayAt++;
            wayBest = Double.MAX_VALUE;
            return;
        }
        // He stands: at the end of the way, or with the lane before its head right ahead (the way was chosen farther off, or the head has turned
        // since): walked into, the ring walks him back out, over and over. Short of the stand the way is chosen again now and then.
        if (there || !waiting && laneAhead(next)) {
            c.getNavigation().stop();
            if (c.tickCount - wayMovedAt >= LOOK_EVERY && toStand > NEAR) wayFor = null;
            return;
        }
        if (away + .1 < wayBest) { wayBest = away; wayMovedAt = c.tickCount; }
        // Held at a step he may not jump, another way is chosen soon: standing it out, he would stand the whole sitting.
        else if (c.tickCount - wayMovedAt > (held ? LOOK_EVERY : STUCK_FOR)) {
            notStraight = true;
            stuckDir = wayDir;
            stuckAway = toStand;
            wayFor = null;
            if (!held) { stand = null; coolUntil = c.tickCount + COOL; }
            return;
        }
        c.travel().reset();
        c.getNavigation().stop();
        held = walkTo(next.x, next.y, next.z);
    }

    /** Whether the straight way to {@code to} goes over the lane before its head within the next three blocks. */
    private boolean laneAhead(Vec3 to) {
        double dx = to.x - c.getX(), dz = to.z - c.getZ(), length = Math.hypot(dx, dz);
        for (double ahead = .5; ahead <= Math.min(length, 3); ahead += .5)
            if (c.dragonBreath.ram.inLane(c.getX() + dx * ahead / length, c.getZ() + dz * ahead / length, 0)) return true;
        return false;
    }

    /**
     * Straight there at a sprint (a sitting with nobody by lasts five seconds), over a step in the ground: with no path, the steering itself
     * jumps only right under its aim. Not up into the bite: under its head he passes by a hand. Nor up into what the breath's reflex walks him
     * out of higher up (the cloud on the slope, the wings): under it he is clear, and the reflex would catch him at the top of the jump and let him
     * go as he lands, over and over. The cloud is not kept farther off here than his ways keep from it. Returns whether he is up against a step
     * and may not jump it.
     */
    private boolean walkTo(double x, double y, double z) {
        c.getMoveControl().setWantedPosition(x, y, z, 1.3);
        if (!c.horizontalCollision || !c.onGround()) return false;
        if (bites(c.getBoundingBox().expandTowards(0, JUMP, 0), TOO_NEAR) || cloudNear(c.getX(), c.getY() + JUMP, c.getZ(), WAY_CLOUD)
                || c.dragonBreath.ram.hits(c.getX(), c.getY() + JUMP, c.getZ(), 0)) return true;
        c.getJumpControl().jump();
        return false;
    }

    private DamageSource source(ServerLevel level) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BLADE), c);
    }

    /** What a blow at {@code part} does: the attack damage of his weapon, with its enchantments. */
    private float blowDamage(ServerLevel level, EnderDragonPart part) {
        return EnchantmentHelper.modifyDamage(level, c.getMainHandItem(), part, source(level), (float) c.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    /** What a blow at {@code part} takes off the dragon (EnderDragon.hurt): all of it at the head, a quarter and one at any other part. */
    private float taken(EnderDragonPart part, float damage) { return part == dragon.head ? damage : damage / 4 + Math.min(damage, 1); }

    /**
     * What the next blow takes off the dragon: at the part he reaches, as far as he knows. Where he knows of none yet it is counted at the neck,
     * where he mostly strikes: a blow at the head that would send it off is not dealt ({@link #strike}), and he is out of it at the next look.
     */
    private float nextBlow(ServerLevel level) {
        EnderDragonPart part = reach != null && reach.parentMob == dragon ? reach : neck();
        return taken(part, blowDamage(level, part));
    }

    /**
     * Whether a blow taking {@code blow} off is not to be dealt: it would send the dragon off, not kill it, and this landing began with room
     * for it. The game keeps the count across take-off and landing (it is zeroed only as it passes the quarter), so a landing may begin with
     * no room for the very blow he is to deal (at the head, say, with room at the neck still): waiting that out, he would not strike again all
     * fight. Then he strikes, it takes off as at the player's own blow, and the count starts anew.
     */
    private boolean holdsBack(float blow) {
        return blow < dragon.getHealth() && sendsOff(blow) && c.dragonBreath.ram.carried() + blow <= room();
    }

    /** What the count may come to by a blow of his. */
    private float room() { return .25f * dragon.getMaxHealth() - BLOW_SPARE; }

    private boolean sendsOff(float blow) { return dragon.sittingDamageReceived + blow > room(); }

    /** The owner is playing in this world, too far to keep the dragon sitting. */
    private boolean playerAway() {
        ServerPlayer player = c.getOwnerPlayer();
        return player != null && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && (Math.hypot(player.getX() - dragon.getX(), player.getZ() - dragon.getZ()) > KEEPS_IT || Math.abs(player.getY() - dragon.getY()) > 10);
    }

    /** The owner, alive and playing in this world, within {@link #TAKES_OVER} of the portal. */
    private boolean playerNear() {
        ServerPlayer player = c.getOwnerPlayer();
        return player != null && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && c.dragonBreath.ram.fromPortal(player.getX(), player.getZ()) <= TAKES_OVER;
    }

    /** One blow at the pace of his weapon (CompanionCombat.swingReady), unless he holds it back (the hand may hold another weapon than when it was asked). */
    private void strike(EnderDragonPart part) {
        if (!c.combat.swingReady() || !(c.level() instanceof ServerLevel level)) return;
        float damage = blowDamage(level, part);
        float off = taken(part, damage);
        if (holdsBack(off)) return;
        // Left to the player: no blow before the next look at him walks him out either (that look is not every tick).
        if (yieldedAt >= 0) return;
        if (!offered && off >= dragon.getHealth() && playerNear()) {
            offered = true;
            yieldedAt = c.tickCount;
            c.endCrystals.shout(TAKE_IT);
            return;
        }
        c.combat.swung();
        c.swing(InteractionHand.MAIN_HAND);
        ItemStack weapon = c.getMainHandItem();
        DamageSource source = source(level);
        if (!part.hurt(source, damage)) return;
        blows++;
        notStraight = false;
        stuckDir = 0;
        c.setLastHurtMob(dragon);
        level.playSound(null, part.getX(), part.getY(), part.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, c.getSoundSource(), 1F, 1F);
        EnchantmentHelper.doPostAttackEffects(level, dragon, source);
        if (!weapon.isEmpty() && weapon.getItem().hurtEnemy(weapon, dragon, c)) weapon.getItem().postHurtEnemy(weapon, dragon, c);
    }

    /** Stopped by another reflex (the breath's, the ring's): a stand is looked for again at once, not kept from before it. */
    void stop() { stand = null; wayFor = null; lookedAt = -LOOK_EVERY; }
}
