package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The dragon's breath, as a player reads it: the purple cloud its fireball leaves on the ground (30 seconds, growing from 3 blocks
 * across to 7) and the flame it breathes sitting on the portal, both hurting through any armour (DragonFireball.onHit,
 * DragonSittingFlamingPhase). He keeps clear of it by a margin: caught in it he drops what he does (the work only waits) and walks
 * out; and so with the dragon itself at the portal ({@link CompanionDragonRam}). With no way out he stands up on his own blocks
 * ({@link CompanionDragonRefuge}). Only the dragon's: a lingering potion's cloud does not show from outside whether it hurts or heals.
 */
final class CompanionDragonBreath {
    /** How far clear of a cloud's edge he keeps: a fireball's cloud grows by a block in some eight seconds. */
    static final double MARGIN = 2;
    /**
     * A cell this near a cloud is a wall to his ways: a block more than the margin, so that wherever in a cell next to the wall
     * he stands (its middle may be some 0.7 blocks off), he is not within the margin.
     */
    static final double WALL = MARGIN + 1;
    /** Caught, he walks out until this far clear: past the margin, so its edge is not stepped over back and forth. */
    private static final double CLEAR = MARGIN + 1.5;
    /** How far out a way out is looked for, along each of the rays round him. */
    private static final int OUT = 14, RAYS = 16;
    /** With no way to those, every cell this near is looked at: the rays pass by a ledge a block wide (31.12: he died on the End's entry platform by one). */
    private static final int NEAR = 8;
    /** Thrown off his way this near the place it leads to, he steers to it in the air. */
    private static final double STEERS = 4;
    /** The widest a cloud gets from its middle: a fireball's at the end of its 30 seconds. */
    private static final double WIDEST = 7;
    /** How far from a player in the breath its edge is looked for, on his side. */
    private static final int EDGE = 24;
    /** The cells to walk out to are looked for again this often (ticks): the cloud grows. */
    private static final int AGAIN = 10;

    static final String WAITING = "В драконье дыхание не полезу — подожду тут.";

    private final CompanionEntity c;
    final CompanionDragonRam ram;
    private final CompanionDragonRefuge refuge;
    private Set<BlockPos> out = Set.of();
    /** The cells to walk out to are every one near him, not those along the rays. */
    private boolean every;
    /** Where the way he walks out leads (null: none yet). */
    private BlockPos to;
    private long lookedAt, caughtAt;
    /** Where he waits while the dragon is at the portal, and when that was worked out. */
    private BlockPos wait;
    private long waitAt = Long.MIN_VALUE / 2;
    /** He has said why he waits at the breath's edge in the fight with this dragon (null: a cloud of nobody's): once in a fight. */
    private boolean told;
    private UUID toldFor;
    /** When the breath was last about him, and how long it counts as about after that (ticks). */
    private long seenAt = Long.MIN_VALUE / 2;
    private static final int SEEN = 60;

    CompanionDragonBreath(CompanionEntity c) { this.c = c; ram = new CompanionDragonRam(c); refuge = new CompanionDragonRefuge(c); }

    /** The dragon's breath whose cloud reaches into the box. */
    static List<AreaEffectCloud> clouds(Level level, AABB box) {
        return level.getEntitiesOfClass(AreaEffectCloud.class, box, cloud -> cloud.isAlive() && cloud.getParticle().getType() == ParticleTypes.DRAGON_BREATH);
    }

    /**
     * Whether feet at x, y, z are in the cloud or within {@code margin} of its edge. Across, its radius counts (the game measures
     * the middles); up and down it is a layer half a block high, so a block over it or more is clear, and so is a head under it.
     */
    static boolean near(AreaEffectCloud cloud, double x, double y, double z, double margin) {
        double dx = x - cloud.getX(), dz = z - cloud.getZ(), reach = cloud.getRadius() + margin;
        return dx * dx + dz * dz <= reach * reach && y < cloud.getY() + 1 && cloud.getY() < y + 2;
    }

    static boolean near(List<AreaEffectCloud> clouds, double x, double y, double z, double margin) {
        for (AreaEffectCloud cloud : clouds) if (near(cloud, x, y, z, margin)) return true;
        return false;
    }

    /** The breath whose middle is within {@code reach} of a place across and {@code up} up or down. */
    private List<AreaEffectCloud> around(double x, double y, double z, double reach, double up) {
        return clouds(c.level(), new AABB(x - reach, y - up, z - reach, x + reach, y + up, z + reach));
    }

    private boolean caught(double margin) {
        return c.isAlive() && near(around(c.getX(), c.getY(), c.getZ(), WIDEST + margin, 3), c.getX(), c.getY(), c.getZ(), margin);
    }

    // No order cancels this, as with his air (CompanionBreath): an order waits while he walks out.
    boolean canUse() { return caught(MARGIN) || c.isAlive() && refuge.perched() || c.isAlive() && ram.hits(0) && !letIn(0); }
    boolean canContinue() { return caught(CLEAR) || c.isAlive() && (refuge.perched() || refuge.climbing()) || c.isAlive() && ram.hits(CompanionDragonRam.WALL) && !letIn(CompanionDragonRam.WALL); }

    /** The ring's way is his once the blade is to go in (CompanionDragonBlade): he is let in, and stays out only of what he is not let into. */
    private boolean letIn(double margin) {
        if (!c.endCrystals.bladeIn()) return false;
        ram.letIn(c.endCrystals.bladeLeaving());
        return !ram.hits(margin);
    }

    /** The game tick he was caught on. */
    long caughtAt() { return caughtAt; }

    void begin() { c.getNavigation().stop(); out = Set.of(); to = null; lookedAt = Long.MIN_VALUE / 2; caughtAt = c.level().getGameTime(); if (ram.hits(0)) ram.tell(); event("dragon_breath_caught"); }
    void end() { c.getNavigation().stop(); out = Set.of(); refuge.end(); event("dragon_breath_out"); }

    /** The journal's line: where he is, how far the nearest breath's edge is (negative: in it), his health, the ticks since caught. */
    private void event(String name) {
        double edge = Double.MAX_VALUE;
        for (AreaEffectCloud cloud : around(c.getX(), c.getY(), c.getZ(), WIDEST + CLEAR + OUT, 3))
            edge = Math.min(edge, Math.hypot(c.getX() - cloud.getX(), c.getZ() - cloud.getZ()) - cloud.getRadius());
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), name, "at", c.blockPosition().toShortString(),
                "edge", edge == Double.MAX_VALUE ? "none" : String.format(java.util.Locale.ROOT, "%.1f", edge), "health", c.getHealth(),
                "ticks", c.level().getGameTime() - caughtAt);
    }

    void tick() {
        // Up on his column or half way there: nothing else is looked for. Not with the dragon coming at him.
        if ((refuge.perched() || refuge.rising()) && !ram.hits(0)) { refuge.keep(); return; }
        // A blow at the edge throws him past the ledge he is dropping to, over the void: he steers back to it in the fall, as a player does
        // (the full push of a player's step, as CompanionLavaExit). The walk pushes a tenth of that in the air, so it lets go of him.
        if (!c.onGround() && to != null && to.getY() < c.getY() - 1 && c.distanceToSqr(to.getX() + .5, c.getY(), to.getZ() + .5) < STEERS * STEERS) {
            c.getNavigation().stop();
            c.getMoveControl().setWantedPosition(to.getX() + .5, to.getY(), to.getZ() + .5, 1 / c.getAttributeValue(Attributes.MOVEMENT_SPEED));
            return;
        }
        // Thrown with no way out to steer to: back to what he stood on.
        if (!c.onGround()) refuge.steer();
        if (!c.getNavigation().isDone() && !c.getNavigation().isStuck()) return;
        long now = c.level().getGameTime();
        if (now - lookedAt >= AGAIN) { out = cellsOut(); lookedAt = now; every = false; }
        int unknown = c.work.route.busyAnswers() + c.work.route.notSearchedAnswers();
        Path path = out.isEmpty() ? null : c.work.route.toCells(out);
        // No way to any of them, and that is known: the same tick to any cell near him, each blow counts.
        if (path == null && !every && c.work.route.busyAnswers() + c.work.route.notSearchedAnswers() == unknown) {
            every = true;
            out = cellsNear();
            path = out.isEmpty() ? null : c.work.route.toCells(out);
        }
        if (path != null) { to = path.getTarget(); refuge.leave(); c.work.route.walk(path); }
        // No way at all, and that is known, not a search still to be made: he keeps where he is the safest.
        else if (c.work.route.busyAnswers() + c.work.route.notSearchedAnswers() == unknown && !ram.hits(CompanionDragonRam.WALL)) refuge.keep();
    }

    /**
     * Whether the dragon's breath lies on the way to {@code target}, or did a moment ago: a cloud whose walls reach the straight line
     * from him to it. A way it walls off may be there once it is gone, and the searches made while it was there are kept a while
     * (CompanionNavigation.KEEP). A winding way is not judged by this line: there «no way» is told as without the breath.
     */
    boolean onTheWay(BlockPos target) {
        long now = c.level().getGameTime();
        if (ram.on()) return true;
        double ax = c.getX(), az = c.getZ(), bx = target.getX() + .5, bz = target.getZ() + .5;
        double reach = WIDEST + WALL + 1;
        AABB box = new AABB(Math.min(ax, bx) - reach, Math.min(c.getY(), target.getY()) - 4, Math.min(az, bz) - reach,
                Math.max(ax, bx) + reach, Math.max(c.getY(), target.getY()) + 4, Math.max(az, bz) + reach);
        double vx = bx - ax, vz = bz - az, length = vx * vx + vz * vz;
        for (AreaEffectCloud cloud : clouds(c.level(), box)) {
            double t = length == 0 ? 0 : Math.clamp(((cloud.getX() - ax) * vx + (cloud.getZ() - az) * vz) / length, 0, 1);
            if (Math.hypot(ax + t * vx - cloud.getX(), az + t * vz - cloud.getZ()) <= cloud.getRadius() + WALL + 1) seenAt = now;
        }
        return now - seenAt <= SEEN;
    }

    /**
     * Where he goes to the player: the player's cell, or with the player in the breath (or by it, within the margin) the nearest
     * cell clear of it on his side, where he waits; null with no such cell, and he waits where he is. {@code speak}: with the player
     * in the cloud itself, he says why, once in the fight.
     */
    BlockPos meetingPoint(Player player, boolean speak) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        List<AreaEffectCloud> clouds = around(x, y, z, WIDEST + CLEAR + EDGE, 3);
        AreaEffectCloud in = clouds.stream().filter(cloud -> near(cloud, x, y, z, MARGIN)).findFirst().orElse(null);
        // The player by the dragon at the portal: out of its way, at the place nearest to him, or where he is out of it already.
        if (in == null && ram.on() && ram.hits(x, y, z, CompanionDragonRam.WALL)) {
            if (speak) ram.tell();
            // Asked every tick as he follows; the places are looked over with the ways out. The nearest he can get to: one up a pillar
            // he cannot climb would have him stuck on the way, and the self-rescue build up to it.
            if (c.level().getGameTime() - waitAt >= AGAIN) {
                Set<BlockPos> places = ram.places((px, pz) -> standAt(px, player.getBlockY(), pz, CompanionDragonRam.CLIMB));
                places.removeIf(cell -> near(clouds, cell.getX() + .5, cell.getY(), cell.getZ() + .5, CLEAR));
                int busy = c.work.route.busyAnswers();
                Path way = places.isEmpty() ? null : c.work.route.toCells(places);
                // On part of the way to a place while the whole way is searched (the search answers with it, unfinished): that place still.
                Path walking = c.getNavigation().getPath();
                if (way == null && walking != null && !walking.isDone() && places.contains(walking.getTarget())) way = walking;
                // This tick's search cells spent: asked again next tick, the place before kept meanwhile.
                if (c.work.route.busyAnswers() == busy) { waitAt = c.level().getGameTime(); wait = way == null ? null : way.getTarget(); }
            }
            return wait;
        }
        if (in == null) return player.blockPosition();
        if (speak && near(in, x, y, z, 0)) tell(in);
        double dx = c.getX() - x, dz = c.getZ() - z, length = Math.sqrt(dx * dx + dz * dz);
        if (length < .01) { dx = 1; dz = 0; length = 1; }
        for (int step = 1; step <= EDGE; step++) {
            BlockPos cell = standAt(x + dx / length * step, player.getBlockY(), z + dz / length * step);
            if (cell != null && !near(clouds, cell.getX() + .5, cell.getY(), cell.getZ() + .5, CLEAR) && !(ram.on() && ram.hits(cell.getX() + .5, cell.getY(), cell.getZ() + .5, CompanionDragonRam.WALL))) return cell;
        }
        return null;
    }

    private void tell(AreaEffectCloud cloud) {
        UUID dragon = cloud.getOwner() == null ? null : cloud.getOwner().getUUID();
        if (told && Objects.equals(toldFor, dragon)) return;
        told = true; toldFor = dragon;
        c.autonomySay(WAITING, c.hasActiveWorkOrder());
        event("dragon_breath_waits");
    }

    /**
     * Along each ray round him, the first cell he can stand in that is clear of all the breath: the nearest ways out. With the dragon
     * at the portal, clear of it too, and the places out of its way besides: one search takes him to the nearest he can get to.
     */
    private Set<BlockPos> cellsOut() {
        List<AreaEffectCloud> clouds = around(c.getX(), c.getY(), c.getZ(), WIDEST + CLEAR + OUT, 3);
        boolean dragon = ram.hits(CompanionDragonRam.WALL);
        int up = dragon ? CompanionDragonRam.CLIMB : 3;
        Set<BlockPos> cells = new HashSet<>();
        if (dragon) cells.addAll(ram.places((x, z) -> standAt(x, c.getBlockY(), z, up)));
        for (int ray = 0; ray < RAYS; ray++) {
            double angle = 2 * Math.PI * ray / RAYS;
            for (int step = 1; step <= OUT; step++) {
                BlockPos cell = standAt(c.getX() + Math.cos(angle) * step, c.getBlockY(), c.getZ() + Math.sin(angle) * step, up);
                if (cell == null || near(clouds, cell.getX() + .5, cell.getY(), cell.getZ() + .5, CLEAR + .5) || dragon && !ram.clear(cell)) continue;
                cells.add(cell);
                break;
            }
        }
        cells.removeIf(cell -> near(clouds, cell.getX() + .5, cell.getY(), cell.getZ() + .5, CLEAR + .5));
        return cells;
    }

    /** Every cell near him he can stand in that is clear of all the breath, and of the dragon at the portal. */
    private Set<BlockPos> cellsNear() {
        List<AreaEffectCloud> clouds = around(c.getX(), c.getY(), c.getZ(), WIDEST + CLEAR + NEAR + 1, 3);
        boolean dragon = ram.hits(CompanionDragonRam.WALL);
        Set<BlockPos> cells = new HashSet<>();
        for (int dx = -NEAR; dx <= NEAR; dx++) for (int dz = -NEAR; dz <= NEAR; dz++) {
            BlockPos cell = standAt(c.getX() + dx, c.getBlockY(), c.getZ() + dz);
            if (cell != null && !near(clouds, cell.getX() + .5, cell.getY(), cell.getZ() + .5, CLEAR + .5) && !(dragon && !ram.clear(cell))) cells.add(cell);
        }
        return cells;
    }

    BlockPos standAt(double x, int y, double z) { return standAt(x, y, z, 3); }

    /** A cell at x, z with a floor under it and room for him, the nearest to the height y within {@code up} up or down. */
    private BlockPos standAt(double x, int y, double z, int up) {
        int bx = (int)Math.floor(x), bz = (int)Math.floor(z);
        // 0, 1, -1, 2, -2, ...
        for (int i = 0; i <= 2 * up; i++) {
            BlockPos feet = new BlockPos(bx, y + (i + 1) / 2 * (i % 2 == 1 ? 1 : -1), bz);
            if (fits(feet)) return feet;
        }
        return null;
    }

    private boolean fits(BlockPos feet) {
        Level level = c.level();
        return level.hasChunkAt(feet) && level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
    }
}
