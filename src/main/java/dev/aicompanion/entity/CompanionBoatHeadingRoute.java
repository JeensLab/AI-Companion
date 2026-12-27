package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Holds a heading across open water and stops at obstructions or unloaded water. */
final class CompanionBoatHeadingRoute implements CompanionWaterRoute {
    private static final int SECTION = 12;
    private final CompanionEntity owner;
    private final Vec3 start;
    private final Vec3 direction;
    private final int limit;
    private Vec3 last;
    private int distance;
    private boolean exhausted;
    private List<Vec3> path;

    CompanionBoatHeadingRoute(CompanionEntity owner, Vec3 start, Vec3 direction) {
        this(owner, start, direction, 0);
    }

    CompanionBoatHeadingRoute(CompanionEntity owner, Vec3 start, Vec3 direction, int limit) {
        this.owner = owner;
        this.limit = limit;
        this.start = last = start;
        this.direction = direction;
    }

    static int turnAngle(String word) {
        if (word == null) return 0;
        return switch (word) {
            case "left" -> -15;
            case "right" -> 15;
            case "hard_left" -> -40;
            case "hard_right" -> 40;
            default -> 0;
        };
    }

    static Vec3 correctionEnd(CompanionEntity owner, ServerLevel level, Vec3 start, Vec3 course, boolean avoidRivers) {
        for (int distance = 8; distance >= 3; distance--) {
            Vec3 offset = start.add(course.scale(distance));
            Vec3 point = new Vec3(Math.round(offset.x * 2) / 2.0, start.y, Math.round(offset.z * 2) / 2.0);
            if (CompanionBoatRoute.clearWaterLine(owner, level, start, point, avoidRivers)) return point;
        }
        return start;
    }

    static Vec3 lateral(Vec3 basis, int angle) {
        return new Vec3(-basis.z, 0, basis.x).scale(Math.signum(angle));
    }

    static Vec3 turned(Vec3 basis, int angle) {
        return Vec3.directionFromRotation(0, (float)Math.toDegrees(Math.atan2(-basis.x, basis.z)) + angle);
    }

    static boolean sightCourse(String aim) { return "sight".equals(aim) || sightYaw(aim) != null; }

    /** {@code slot}: the picture the order was given over (CompanionOrderSight), or «auto» for the player's own look. */
    static Vec3 viewDirection(net.minecraft.server.level.ServerPlayer player, String aim, String slot) {
        Float yaw = sightYaw(aim);
        var shown = CompanionOrderSight.parse(slot);
        float direction = yaw != null ? yaw : shown != null ? shown.yaw() : "sight".equals(aim) ? player.getViewYRot(1) : player.getYRot();
        return Vec3.directionFromRotation(0, direction);
    }

    private static Float sightYaw(String aim) {
        if (aim == null || !aim.startsWith("sight:")) return null;
        try {
            float yaw = Float.parseFloat(aim.substring("sight:".length()));
            return Math.abs(yaw) <= 180 ? yaw : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    @Override public boolean exhausted() { return exhausted; }
    @Override public List<Vec3> path() { return path; }
    @Override public Vec3 landing() { return null; }
    @Override public Vec3 direction() { return direction; }
    @Override public boolean continuous() { return limit == 0; }
    @Override public void nextSection() { path = null; }

    @Override public void search(ServerLevel level) {
        if (path != null || exhausted) return;
        for (int step = limit == 0 ? SECTION : limit; step > 0; step--) {
            Vec3 next = start.add(direction.scale(distance + step));
            if (next.equals(last) || !CompanionBoatRoute.clearWaterLine(owner, level, last, next))
                continue;
            path = List.of(last, next);
            last = next;
            distance += step;
            return;
        }
        exhausted = true;
    }
}
