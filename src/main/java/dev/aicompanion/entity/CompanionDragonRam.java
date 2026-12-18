package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.AbstractDragonSittingPhase;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;

import java.util.function.BiFunction;

/**
 * The dragon coming down on the exit portal, sitting there and taking off, as a player reads it: its wings hurt and throw whoever is near as
 * it comes and goes, its head hurts all the time it sits (EnderDragon.knockBack, hurt). He keeps clear of the portal from the moment it
 * comes down until it is gone, and of the ground before its head: that way it takes off, low. Part of what keeps him out of its breath
 * (CompanionDragonBreath), which walks him out and holds his ways off. Work the player ordered comes
 * first, «come to me» too; told to stay or to guard he steps out all the same, as out of the breath. Sitting, it may be let in behind it
 * ({@link #letIn()}, his blade at it, CompanionDragonBlade): its ring is then only the half before its head.
 */
final class CompanionDragonRam {
    /** Its wings get this far from the portal's middle as it lands (17.6 measured in the live End). Before its head it flies on low: up to 49 blocks, the farther the narrower. */
    private static final double RING = 18, FRONT = 30, FAR = 50;
    /** Before its head: less than this off the way it looks (degrees); from here back its wings stayed within the ring as it took off; past FRONT they kept to the second. */
    private static final double SIDE = 105, FAR_SIDE = 65;
    /** Let in behind a sitting dragon, the ground this far round from its way is its head's and neck's still (they reach 8 blocks and some 40° to each side, and it turns a few degrees a tick toward its player); each block of margin adds five. */
    private static final double BEHIND = 115, BEHIND_PER_MARGIN = 5;
    /** His ways keep this much farther off: along the very edge his own steps would set him walking out again and again. */
    static final double WALL = 1;
    /** How far past the edge he goes, and the places he goes to round the portal. */
    private static final double PAST = 1.5;
    private static final int PLACES = 24;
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
    private double frontX, frontZ, frontAngle;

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
            if (near != dragon) { dragon = near; on = sat = told = false; }
        }
        if (dragon == null) return;
        if (!dragon.isAlive() || dragon.level() != c.level()) { dragon = null; on = sat = false; return; }
        var phase = dragon.getPhaseManager().getCurrentPhase();
        boolean sits = phase instanceof AbstractDragonSittingPhase;
        if (sits || phase.getPhase() == EnderDragonPhase.LANDING) {
            if (!on) { portal = c.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, EndPodiumFeature.getLocation(dragon.getFightOrigin())); on = true; }
            sat = sits;
            if (sits) { double yaw = Math.toRadians(dragon.getYRot()); frontX = Math.sin(yaw); frontZ = -Math.cos(yaw); frontAngle = Math.atan2(frontZ, frontX); }
        } else if (on && (phase.getPhase() == EnderDragonPhase.DYING || dragon.getY() > portal.getY() + HIGH || Math.hypot(dragon.getX() - middleX(), dragon.getZ() - middleZ()) > GONE)) on = sat = false;
    }

    /** The blade is at the dragon this tick: held for a couple more, so that a goal that is not asked lets go of it by itself. */
    void letIn() { letInAt = c.tickCount; }

    private boolean letInNow() { return sat && c.tickCount - letInAt <= 2; }

    /** The dragon while it sits (null: it does not, or none is near; taking off it no longer does, though the lane before its head holds) and the way its head looks. */
    EnderDragon sitting() { return on() && dragon.getPhaseManager().getCurrentPhase() instanceof AbstractDragonSittingPhase ? dragon : null; }
    double frontX() { return frontX; }
    double frontZ() { return frontZ; }

    /** How far round from the way the head looks the place x, z is, in degrees (0 to 180), seen from the portal's middle. */
    double offFront(double x, double z) {
        return Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(z - middleZ(), x - middleX()) - frontAngle)));
    }

    private double middleX() { return portal.getX() + .5; }
    private double middleZ() { return portal.getZ() + .5; }

    /** Whether feet at x, y, z are where it would hit him, or within {@code margin} of there. Only while {@link #on}. */
    boolean hits(double x, double y, double z, double margin) {
        if (Math.abs(y - portal.getY()) > UP) return false;
        double dx = x - middleX(), dz = z - middleZ(), away = Math.hypot(dx, dz);
        if (away < RING + margin) return !letInNow() || offFront(x, z) < BEHIND + BEHIND_PER_MARGIN * margin;
        return sat && away < FAR + margin && Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx) - Math.atan2(frontZ, frontX)))) < (away < FRONT + margin ? SIDE : FAR_SIDE);
    }

    boolean hits(double margin) { return on() && hits(c.getX(), c.getY(), c.getZ(), margin); }

    /** The places round the portal out of its way, to walk out to or to wait at; {@code stand} finds the cell to stand in there. */
    java.util.Set<BlockPos> places(BiFunction<Double, Double, BlockPos> stand) {
        java.util.Set<BlockPos> cells = new java.util.HashSet<>();
        for (int i = 0; i < PLACES; i++) {
            double angle = 2 * Math.PI * i / PLACES, x = Math.cos(angle), z = Math.sin(angle);
            for (double away : new double[]{RING, FRONT}) {
                BlockPos cell = stand.apply(middleX() + x * (away + PAST + 1), middleZ() + z * (away + PAST + 1));
                if (cell == null || hits(cell.getX() + .5, cell.getY(), cell.getZ() + .5, PAST)) continue;
                cells.add(cell);
                break;
            }
        }
        return cells;
    }

    /** Why he leaves the player there: once in a fight. */
    void tell() {
        if (told) return;
        told = true;
        c.autonomySay(LEAVING, false);
    }
}
