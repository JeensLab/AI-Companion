package dev.aicompanion.entity;

import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Where to send a full-draw arrow so it comes down into a still target, as a player learns to lob one: the arrow is flown here tick by
 * tick as the game flies it (AbstractArrow.tick: a step, then a hundredth of its speed gone, then 0.05 down), and a way that meets a
 * block first does not count. A crystal on top of a wide pillar is hidden from below; only an arrow sent high over the edge gets there.
 */
public final class CompanionArrowFlight {
    /** A full draw of a player's bow (BowItem); the game's drag and gravity on an arrow in the air. */
    static final double SPEED = 3, DRAG = .99, GRAVITY = .05;
    /** The pitches tried, from a shot a little down to almost straight up, flattest first. */
    private static final double LOWEST = -30, HIGHEST = 85, STEP = 1;
    private static final int LONGEST_FLIGHT = 200, LONGEST_LEAD = 60;
    /** How many ticks of a missed arrow's way past a flying target are given too, for who stands behind it: some sixteen blocks. */
    private static final int PAST = 8;
    /** The game finds an arrow's hit in the target's box widened by this (ProjectileUtil.getEntityHitResult). */
    private static final double HIT_MARGIN = .3;

    /** The point to send the arrow toward from {@code from} (the way, as Projectile.shoot takes it), and the points it passes. */
    public record Flight(Vec3 aim, List<Vec3> path) { }

    private CompanionArrowFlight() { }

    /**
     * The flight from {@code from} (where the arrow starts: the archer's eyes, a tenth lower) into {@code target}, or null when no pitch
     * gets an arrow there clear of blocks. Aim through the centre first. If only an edge is exposed, use the middle of the first clear run.
     */
    public static Flight toward(Level level, Vec3 from, AABB target) {
        Vec3 centre = target.getCenter();
        double dx = centre.x - from.x, dz = centre.z - from.z, flat = Math.sqrt(dx * dx + dz * dz);
        double ux = flat < 1e-6 ? 0 : dx / flat, uz = flat < 1e-6 ? 0 : dz / flat;
        AABB box = target.inflate(HIT_MARGIN);
        Flight centred = throughCentre(level, from, box, centre, flat);
        if (centred != null) return centred;
        double first = Double.NaN, last = Double.NaN;
        for (double pitch = LOWEST; pitch <= HIGHEST; pitch += STEP) {
            if (fly(level, from, way(ux, uz, pitch), box, centre.y, flat) != null) {
                if (Double.isNaN(first)) first = pitch;
                last = pitch;
            } else if (!Double.isNaN(first)) break;
        }
        if (Double.isNaN(first)) return null;
        Vec3 way = way(ux, uz, (first + last) / 2);
        List<Vec3> path = fly(level, from, way, box, centre.y, flat);
        if (path == null) return null;
        return new Flight(from.add(way.scale(16)), path);
    }

    /**
     * At each tick a full draw reaches a sphere whose centre has fallen with gravity. The target passes inside it on the
     * direct shot and outside again on the lob. Interpolate within that tick: a high lob can miss at both adjacent whole degrees.
     */
    private static Flight throughCentre(Level level, Vec3 from, AABB box, Vec3 centre, double flat) {
        Vec3 delta = centre.subtract(from);
        double reach = 0, step = SPEED, fallen = 0, fall = 0, gap = delta.length();
        for (int tick = 0; tick < LONGEST_FLIGHT; tick++) {
            double next = Math.hypot(flat, delta.y + fallen + fall) - (reach + step);
            if ((gap > 0) != (next > 0)) {
                Vec3 aim = delta.add(0, fallen + fall * gap / (gap - next), 0);
                double pitch = Math.toDegrees(Math.atan2(aim.y, flat));
                if (pitch >= LOWEST && pitch <= HIGHEST) {
                    Vec3 way = aim.normalize();
                    List<Vec3> path = fly(level, from, way, box, centre.y, flat);
                    if (path != null) return new Flight(from.add(way.scale(16)), path);
                }
                if (next > 0) break;
            }
            gap = next;
            reach += step;
            step *= DRAG;
            fallen += fall;
            fall = fall * DRAG + GRAVITY;
        }
        return null;
    }

    /**
     * The flight that meets a thing in the air: at {@code target} now, {@code moves} a tick, its way turning by {@code turn} degrees a tick. For each
     * tick of the flight there is one speed that brings an arrow to where the target will be then; the first that a full draw gives is it. Null
     * when none does soon enough, or a block is in the way. The points go on past the target, up to a block, as a miss would. ponytail: the turn is held as it is now (recorded in a live End, 45 blocks off:
     * 75 % within the dragon's body, 53 % with no turn); upgrade: steer it to the node it flies for.
     */
    public static Flight ahead(Level level, Vec3 from, Vec3 target, Vec3 moves, double turn) {
        double cos = Math.cos(Math.toRadians(turn)), sin = Math.sin(Math.toRadians(turn)), reach = 0, step = 1, fallen = 0, falls = 0;
        for (int tick = 1; tick <= LONGEST_LEAD; tick++) {
            target = target.add(moves);
            moves = new Vec3(moves.x * cos - moves.z * sin, moves.y, moves.x * sin + moves.z * cos);
            reach += step;
            step *= DRAG;
            fallen += falls;
            falls = falls * DRAG + GRAVITY;
            Vec3 speed = target.subtract(from).add(0, fallen, 0).scale(1 / reach);
            if (speed.length() > SPEED) continue;
            List<Vec3> path = new ArrayList<>(List.of(from));
            Vec3 way = speed, at = from;
            for (int flown = 0; flown < tick + PAST; flown++) {
                Vec3 next = at.add(way);
                if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(next)) || level.clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                        CollisionContext.empty())).getType() != HitResult.Type.MISS) {
                    if (flown < tick) return null;
                    break;
                }
                path.add(at = next);
                way = way.scale(DRAG).subtract(0, GRAVITY, 0);
            }
            return new Flight(from.add(speed.normalize().scale(16)), path);
        }
        return null;
    }

    private static Vec3 way(double ux, double uz, double pitch) {
        double radians = Math.toRadians(pitch), cos = Math.cos(radians);
        return new Vec3(ux * cos, Math.sin(radians), uz * cos);
    }

    /** The points the arrow passes up to the target, or null when it meets a block first or never gets there. */
    private static List<Vec3> fly(Level level, Vec3 from, Vec3 way, AABB box, double targetY, double flat) {
        List<Vec3> path = new ArrayList<>();
        path.add(from);
        Vec3 at = from, speed = way.scale(SPEED);
        for (int tick = 0; tick < LONGEST_FLIGHT; tick++) {
            Vec3 next = at.add(speed);
            boolean hits = box.clip(at, next).isPresent() || box.contains(next);
            Vec3 end = hits ? box.clip(at, next).orElse(next) : next;
            if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(end))) return null;
            if (level.clip(new ClipContext(at, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType()
                    != HitResult.Type.MISS) return null;
            path.add(end);
            if (hits) return path;
            at = next;
            speed = speed.scale(DRAG).subtract(0, GRAVITY, 0);
            double gone = Math.sqrt((at.x - from.x) * (at.x - from.x) + (at.z - from.z) * (at.z - from.z));
            // Past the target and below it, or falling well below it: this pitch is spent.
            if (gone > flat + 4 || speed.y < 0 && at.y < Math.min(targetY, from.y) - 8) return null;
        }
        return null;
    }
}
