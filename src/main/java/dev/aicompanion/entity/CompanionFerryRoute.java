package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Across water of any width on a course: a bank search (CompanionBoatRoute) sees some hundred blocks ahead, so with none there the boat
 * rows to the farthest water seen and looks again from there.
 */
final class CompanionFerryRoute implements CompanionWaterRoute {
    private final CompanionEntity owner;
    private final Vec3 direction;
    private CompanionBoatRoute leg;
    private List<Vec3> path;
    private boolean exhausted;

    CompanionFerryRoute(CompanionEntity owner, Vec3 water, Vec3 direction, boolean afloat) {
        this.owner = owner;
        this.direction = direction;
        leg = new CompanionBoatRoute(owner, BlockPos.containing(water), direction, afloat, null, null);
    }

    @Override public void search(ServerLevel level) {
        if (path != null || exhausted) return;
        leg.search(level);
        path = leg.path();
        if (path != null || !leg.exhausted()) return;
        path = leg.onward(level);
        exhausted = path == null;
    }

    @Override public List<Vec3> path() { return path; }
    @Override public Vec3 landing() { return leg.landing(); }
    @Override public Vec3 direction() { return direction; }
    @Override public Vec3 bankDirection() { return direction; }
    @Override public boolean exhausted() { return exhausted; }
    @Override public boolean continuous() { return leg.landing() == null; }

    @Override public void nextSection() {
        leg = new CompanionBoatRoute(owner, BlockPos.containing(path.getLast()), direction, true, null, null);
        path = null;
    }
}
