package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Follows already traveled water in reverse, as far as the way is still clear. */
final class CompanionBoatReturnRoute implements CompanionWaterRoute {
    private final CompanionEntity owner;
    private final Vec3 direction;
    private final List<Vec3> recent;
    private final ArrayList<Vec3> steps = new ArrayList<>();
    private List<Vec3> path;
    private int index;
    private boolean exhausted;

    static boolean backward(String aim) { return "back".equals(aim) || "short_back".equals(aim); }

    static CompanionWaterRoute create(CompanionEntity owner, Vec3 water, Vec3 course, ArrayDeque<Vec3> traveled, boolean shortTrip) {
        var history = traveled.reversed().stream().filter(point -> !point.equals(water)).toList();
        if (history.isEmpty()) return new CompanionBoatHeadingRoute(owner, water, course, shortTrip ? 5 : 0);
        if (shortTrip) {
            var previous = history.getFirst();
            var from = water;
            var delta = previous.subtract(from);
            if (delta.horizontalDistance() > 5) previous = from.add(delta.normalize().scale(5));
            history = List.of(previous);
        }
        return new CompanionBoatReturnRoute(owner, water, course, history);
    }

    private CompanionBoatReturnRoute(CompanionEntity owner, Vec3 start, Vec3 direction, List<Vec3> recent) {
        this.owner = owner;
        this.direction = direction;
        this.recent = recent;
        steps.add(start);
    }

    @Override public boolean exhausted() { return exhausted; }
    @Override public List<Vec3> path() { return path; }
    @Override public Vec3 landing() { return null; }
    @Override public Vec3 direction() { return direction; }

    @Override public void search(ServerLevel level) {
        if (path != null || exhausted) return;
        for (int checked = 0; index < recent.size() && checked < 8; checked++) {
            Vec3 from = steps.getLast(), next = recent.get(index++);
            if (next.equals(from)) continue;
            if (from.distanceToSqr(next) > 16 * 16 || !CompanionBoatRoute.clearWaterLine(owner, level, from, next)) {
                index = recent.size();
                break;
            }
            steps.add(next);
        }
        if (index == recent.size()) {
            if (steps.size() > 1) path = List.copyOf(steps);
            else exhausted = true;
        }
    }
}
