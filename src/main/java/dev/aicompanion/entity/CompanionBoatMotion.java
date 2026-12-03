package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

/** Plans the next stretch while the boat is still moving through the current one. */
final class CompanionBoatMotion {
    enum Step { ROWING, SEARCHING, ARRIVED, NO_ROUTE, BLOCKED }

    private List<Vec3> path;
    private boolean continues;
    private int waypoint, end;
    private long progressAt;
    private double bestDistance = Double.MAX_VALUE;

    Vec3 course(Boat boat) {
        if (path == null || waypoint >= end) return Vec3.ZERO;
        Vec3 from = waypoint == 0 ? boat.position() : path.get(waypoint - 1);
        return path.get(waypoint).subtract(from).multiply(1, 0, 1).normalize();
    }

    void reset() {
        path = null;
        bestDistance = Double.MAX_VALUE;
    }

    void prepend(Vec3 from, Vec3 to) {
        if (from.equals(to)) return;
        path = List.of(from, to);
        continues = true;
        waypoint = 0;
        end = path.size();
    }

    void resume(long now) { progressAt = now; }

    Step tick(CompanionEntity owner, ServerLevel level, Boat seat, CompanionWaterRoute route, boolean holdOffShore,
              Consumer<Vec3> reached) {
        if (path == null) {
            route.search(level);
            if (route.path() == null) return route.exhausted() ? Step.NO_ROUTE : Step.SEARCHING;
            load(route, holdOffShore, false);
        }
        advance(owner, level, seat, route, reached);
        if (continues) {
            route.search(level);
            if (waypoint == end) {
                if (route.path() == null) {
                    CompanionBoatCrossing.brake(seat);
                    return route.exhausted() ? Step.NO_ROUTE : Step.SEARCHING;
                }
                load(route, holdOffShore, true);
                advance(owner, level, seat, route, reached);
                if (waypoint == end && continues) return Step.SEARCHING;
            }
        }
        if (waypoint == end) return Step.ARRIVED;
        return move(owner, level, seat, route);
    }

    private void load(CompanionWaterRoute route, boolean holdOffShore, boolean joined) {
        path = route.path();
        continues = route.continuous();
        waypoint = joined && path.size() > 1 ? 1 : 0;
        end = path.size();
        bestDistance = Double.MAX_VALUE;
        Vec3 shore = route.landing();
        if (!continues && holdOffShore && shore != null)
            while (end > 1 && path.get(end - 1).subtract(shore).horizontalDistanceSqr() < 16) end--;
        if (continues) route.nextSection();
    }

    private void advance(CompanionEntity owner, ServerLevel level, Boat seat, CompanionWaterRoute route, Consumer<Vec3> reached) {
        while (waypoint < end) {
            Vec3 point = path.get(waypoint);
            double distance = offset(seat, point).horizontalDistance();
            if (distance >= .28) {
                Vec3 beyond = afterWaypoint(route);
                // A rounded turn can pass the waypoint on its side. Do not turn back to touch its exact centre.
                boolean passed = waypoint > 0 && offset(seat, point).dot(point.subtract(path.get(waypoint - 1))) < 0;
                if (distance > (passed ? 1.8 : 1.05) || beyond == null
                        || !clearCorner(owner, level, seat, route, point, beyond)) break;
            }
            reached.accept(path.get(waypoint++));
            bestDistance = Double.MAX_VALUE;
        }
    }

    private Vec3 afterWaypoint(CompanionWaterRoute route) {
        if (waypoint + 1 < end) return path.get(waypoint + 1);
        List<Vec3> following = continues ? route.path() : null;
        return following != null && following.size() > 1 ? following.get(1) : null;
    }

    private static boolean clearCorner(CompanionEntity owner, ServerLevel level, Boat seat, CompanionWaterRoute route,
                                       Vec3 turn, Vec3 target) {
        Vec3 from = seat.position();
        Vec3 to = new Vec3(target.x, from.y, target.z);
        return CompanionBoatRoute.clearWaterLine(owner, level, from, to, Mth.floor(turn.y),
                cell -> CompanionBoatRoute.surfaceWater(level, cell)
                        && (!(route instanceof CompanionCoastRoute coast) || coast.withinSetback(level, BlockPos.containing(turn), cell)), true);
    }

    private Step move(CompanionEntity owner, ServerLevel level, Boat seat, CompanionWaterRoute route) {
        Vec3 next = path.get(waypoint);
        Vec3 delta = offset(seat, next);
        double distance = delta.horizontalDistance();
        long now = level.getGameTime();
        if (distance + .08 < bestDistance) { bestDistance = distance; progressAt = now; }
        if (now - progressAt > 60 || !CompanionBoatRoute.water(owner, level, next)) return Step.BLOCKED;

        boolean followsWater = route instanceof CompanionCoastRoute || route instanceof CompanionBoatChannelRoute;
        Vec3 beyond = afterWaypoint(route);
        Vec3 outgoing = beyond == null ? Vec3.ZERO : beyond.subtract(next).normalize();
        Vec3 targetPoint = next;
        boolean rounding = false;
        if (beyond != null && distance < 2.8 && outgoing.dot(delta.normalize()) > -.6) {
            Vec3 lookAhead = targetPoint.add(outgoing.scale(Math.min(1.6, 2.8 - distance)));
            if (clearCorner(owner, level, seat, route, next, lookAhead)) {
                targetPoint = lookAhead;
                rounding = true;
            }
        }

        float target = yaw(targetPoint.subtract(seat.position()));
        float heading = Mth.approachDegrees(seat.getYRot(), target, followsWater ? 7 : 12);
        seat.setYRot(heading);
        Vec3 previous = seat.getDeltaMovement();
        double maxSpeed = followsWater ? .39 : .34;
        boolean carriesSpeed = rounding || beyond != null && Math.abs(Mth.wrapDegrees(yaw(outgoing) - target)) < 12;
        double limit = carriesSpeed ? maxSpeed : Math.min(maxSpeed, distance * .35);
        double error = Math.abs(Mth.wrapDegrees(heading - target));
        double speed = limit * Mth.clamp(1 - error / 64, 0, 1);
        Vec3 wanted = Vec3.directionFromRotation(0, heading).scale(speed);
        Vec3 velocity = previous.multiply(1, 0, 1).lerp(wanted, .65);
        Vec3 from = seat.position();
        if (route instanceof CompanionCoastRoute coast && coast.avoidsRivers()
                && !coast.allowsStep(level, from, from.add(velocity))) {
            Vec3 alongX = new Vec3(velocity.x, 0, 0);
            Vec3 alongZ = new Vec3(0, 0, velocity.z);
            velocity = coast.allowsStep(level, from, from.add(alongX)) ? alongX : alongZ;
            if (!coast.allowsStep(level, from, from.add(velocity))) velocity = Vec3.ZERO;
        }
        if (!CompanionBoatRoute.fits(owner, level, from.add(velocity))) velocity = Vec3.ZERO;
        seat.setDeltaMovement(velocity.x, previous.y, velocity.z);
        seat.setPaddleState(true, true);
        return Step.ROWING;
    }

    private static Vec3 offset(Boat seat, Vec3 point) { return point.subtract(seat.position()).multiply(1, 0, 1); }
    private static float yaw(Vec3 direction) { return (float)Math.toDegrees(Math.atan2(-direction.x, direction.z)); }
}
