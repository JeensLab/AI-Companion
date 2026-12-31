package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.AbstractDragonSittingPhase;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.phys.AABB;

import java.util.function.BiFunction;

/**
 * The dragon coming down on the exit portal, sitting there and taking off, as a player reads it: its wings hurt and throw whoever is near as
 * it comes and goes, its head hurts all the time it sits (EnderDragon.knockBack, hurt). He keeps clear of the portal from the moment it
 * comes down until it is gone, and of the ground before its head: that way it takes off, low. Part of what keeps him out of its breath
 * (CompanionDragonBreath), which walks him out and holds his ways off. Work the player ordered comes
 * first, «come to me» too; told to stay or to guard he steps out all the same, as out of the breath. Sitting, he may be let in to its head
 * ({@link #letIn()}, his blade at it, CompanionDragonBlade): its ring is then only the lane before its head, and what the blade watches itself.
 */
final class CompanionDragonRam {
    /** Its wings get this far from the portal's middle as it lands (17.6 measured in the live End). Before its head it flies on low: up to 49 blocks, the farther the narrower. */
    private static final double RING = 18, FRONT = 30, FAR = 50;
    /** Before its head: less than this off the way it looks (degrees); from here back its wings stayed within the ring as it took off; past FRONT they kept to the second. */
    private static final double SIDE = 105, FAR_SIDE = 65;
    /** Let in, the lane before its head is still his to keep out of: its head and neck bite a block round them (EnderDragon.hurt), 2.5 to each side of the way it looks; each block of margin adds a quarter. */
    private static final double LANE = 2.5, LANE_PER_MARGIN = .25;
    /** His ways keep this much farther off: along the very edge his own steps would set him walking out again and again. */
    static final double WALL = 1;
    /** How far past the edge he goes, and the places he goes to round the portal. */
    private static final double PAST = 1.5;
    private static final int PLACES = 24;
    /** Out of its way he looks for ground this far up or down from his feet: round the portal the End rises and falls, and a player builds there. Whether he can get there is the search's to say. */
    // ponytail: ceiling: ground out of its way only past a rise of more than ten is not found, and he stays where he is, as before;
    // upgrade: look along each place's column from the heightmap down.
    static final int CLIMB = 10;
    /** Off the portal it is gone once this high over it or this far from it. */
    private static final double HIGH = 10, GONE = 35;
    /** Farther than this from the portal, or so far over or under it, he has nothing to do with it. */
    private static final double ABOUT = 64, UP = 10;
    /** The dragon is looked for once a second: the lookup goes over every entity of the world. It comes down for six seconds and more. */
    private static final int LOOK_EVERY = 20;

    static final String LEAVING = "Дракон садится на портал — отойду, зашибёт.";

    private final CompanionEntity c;
    private EnderDragon dragon;
    private BlockPos portal;
    private int lookedAt = -LOOK_EVERY, tickedAt = -1;
    private boolean on, sat, told;
    /** The last tick the blade asked to be let in. */
    private int letInAt = Integer.MIN_VALUE / 2;
    /** The way its head looks as it sits: the way it takes off. */
    private double frontX, frontZ;
    /** The breaths of this landing (counted as each begins; a landing starts over), and whether one is on now. */
    private int flames;
    private boolean flaming, leaving;
    /** The dragon's count of what it took sitting as last seen off its seat: what this landing began with (0: not seen). */
    private float carried;
    /** The last tick it was seen off its seat. */
    private int offSeatAt;

    CompanionDragonRam(CompanionEntity c) { this.c = c; }

    /** The dragon is at the portal, or coming down on it, and no work the player ordered keeps him there (a deed of his own or a pillar he put up in a fight does not). */
    boolean on() {
        if (c.tickCount != tickedAt) { tickedAt = c.tickCount; look(); }
        return on && !((c.work.isActive() || c.isGatheringTask()) && c.busyForOrders());
    }

    private void look() {
        if (c.tickCount - lookedAt >= LOOK_EVERY) {
            lookedAt = c.tickCount;
            EnderDragon near = null;
            for (EnderDragon one : ((ServerLevel) c.level()).getDragons()) if (one.isAlive() && c.distanceToSqr(one) <= 4 * ABOUT * ABOUT) near = one;
            if (near != dragon) { dragon = near; on = sat = told = flaming = false; flames = 0; carried = 0; }
        }
        if (dragon == null) return;
        if (!dragon.isAlive() || dragon.level() != c.level()) { dragon = null; on = sat = false; return; }
        var phase = dragon.getPhaseManager().getCurrentPhase();
        boolean sits = phase instanceof AbstractDragonSittingPhase, flame = phase.getPhase() == EnderDragonPhase.SITTING_FLAMING;
        if (phase.getPhase() == EnderDragonPhase.LANDING) flames = 0;
        else if (flame && !flaming) flames++;
        flaming = flame;
        // The game changes the count only while it sits, so any look at it off its seat tells what the next landing begins with.
        if (!sits) { carried = dragon.sittingDamageReceived; offSeatAt = c.tickCount; }
        if (sits || phase.getPhase() == EnderDragonPhase.LANDING) {
            if (!on) { portal = c.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, EndPodiumFeature.getLocation(dragon.getFightOrigin())); on = true; }
            sat = sits;
            if (sits) { double yaw = Math.toRadians(dragon.getYRot()); frontX = Math.sin(yaw); frontZ = -Math.cos(yaw); }
        } else if (on && (phase.getPhase() == EnderDragonPhase.DYING || dragon.getY() > portal.getY() + HIGH || Math.hypot(dragon.getX() - middleX(), dragon.getZ() - middleZ()) > GONE)) on = sat = false;
    }

    /** The blade is at the dragon this tick, or walking out the way the wings push him on (so not kept from it by them): held for a couple more, so that a goal that is not asked lets go of it by itself. */
    void letIn(boolean leaving) { letInAt = c.tickCount; this.leaving = leaving; }

    private boolean letInNow() { return sat && c.tickCount - letInAt <= 2; }

    /** The dragon while it sits (null: it does not, or none is near; taking off it no longer does, though the lane before its head holds) and the way its head looks. */
    EnderDragon sitting() { return on() && dragon.getPhaseManager().getCurrentPhase() instanceof AbstractDragonSittingPhase ? dragon : null; }
    double frontX() { return frontX; }
    double frontZ() { return frontZ; }

    /** The breaths of this landing so far, and whether one is on. */
    int flames() { return flames; }
    boolean flaming() { return flaming; }
    float carried() { return carried; }
    int offSeatAt() { return offSeatAt; }

    /** How far x, z is from the portal's middle. Only while {@link #on}. */
    double fromPortal(double x, double z) { return Math.hypot(x - middleX(), z - middleZ()); }

    private double middleX() { return portal.getX() + .5; }
    private double middleZ() { return portal.getZ() + .5; }

    /** Whether feet at x, y, z are where it would hit him, or within {@code margin} of there. Only while {@link #on}. */
    boolean hits(double x, double y, double z, double margin) {
        if (Math.abs(y - portal.getY()) > UP) return false;
        double dx = x - middleX(), dz = z - middleZ(), away = Math.hypot(dx, dz);
        // Let in, only the lane before its head is his to keep out of (all the way to where it takes off from, the ring or not), and its wings' throw.
        if (letInNow()) return away < FAR + margin && lane(dx, dz, margin) || !leaving && away < RING + margin && thrown(x, y, z);
        if (away < RING + margin) return true;
        return sat && away < FAR + margin && Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx) - Math.atan2(frontZ, frontX)))) < (away < FRONT + margin ? SIDE : FAR_SIDE);
    }

    /** Where its wings push him as it sits (EnderDragon.aiStep: the wing's box inflated by 4, 2, 4 and lowered by 2): his own ways round the dragon keep out of it. */
    private boolean thrown(double x, double y, double z) {
        AABB him = new AABB(x - .3, y, z - .3, x + .3, y + 1.8, z + .3);
        for (EnderDragonPart part : dragon.getSubEntities())
            if (part.name.equals("wing") && part.getBoundingBox().inflate(4, 2, 4).move(0, -2, 0).intersects(him)) return true;
        return false;
    }

    /** The ground before its head: past the middle of it, within the neck's width of the way it looks. */
    private boolean lane(double dx, double dz, double margin) {
        return dx * frontX + dz * frontZ > 0 && Math.abs(-dx * frontZ + dz * frontX) < LANE + LANE_PER_MARGIN * margin;
    }

    /** Whether x, z is on the ground before its head (the lane he is let in only to keep out of), seen from the portal's middle. */
    boolean inLane(double x, double z, double margin) { return on() && lane(x - middleX(), z - middleZ(), margin); }

    boolean hits(double margin) { return on() && hits(c.getX(), c.getY(), c.getZ(), margin); }

    /** The places round the portal out of its way, to walk out to or to wait at; {@code stand} finds the cell to stand in there. */
    java.util.Set<BlockPos> places(BiFunction<Double, Double, BlockPos> stand) {
        java.util.Set<BlockPos> cells = new java.util.HashSet<>();
        for (int i = 0; i < PLACES; i++) {
            double angle = 2 * Math.PI * i / PLACES, x = Math.cos(angle), z = Math.sin(angle);
            for (double away : new double[]{RING, FRONT}) {
                BlockPos cell = stand.apply(middleX() + x * (away + PAST + 1), middleZ() + z * (away + PAST + 1));
                if (cell == null || !clear(cell)) continue;
                cells.add(cell);
                break;
            }
        }
        return cells;
    }

    /** Whether standing in the cell he is out of its way, by a margin. Only while {@link #on}. */
    boolean clear(BlockPos cell) { return !hits(cell.getX() + .5, cell.getY(), cell.getZ() + .5, PAST); }

    /** Why he leaves the player there: once in a fight. */
    void tell() {
        if (told) return;
        told = true;
        c.autonomySay(LEAVING, false);
    }
}
