package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Predicate;

/**
 * Across water of any width on a course: a bank search (CompanionBoatRoute) sees some hundred blocks ahead, so with none there the boat
 * rows to the farthest water seen and looks again from there.
 */
final class CompanionFerryRoute implements CompanionWaterRoute {
    private final CompanionEntity owner;
    private final Vec3 direction;
    /** Which land is the other bank. */
    private final Predicate<Vec3> bank;
    private CompanionBoatRoute leg;
    private List<Vec3> path;
    private boolean exhausted;

    CompanionFerryRoute(CompanionEntity owner, Vec3 water, Vec3 direction, boolean afloat, Predicate<Vec3> bank) {
        this.owner = owner;
        this.direction = direction;
        this.bank = bank;
        leg = leg(water, afloat);
    }

    private CompanionBoatRoute leg(Vec3 water, boolean afloat) {
        var next = new CompanionBoatRoute(owner, BlockPos.containing(water), direction, afloat, null, null);
        next.accept(bank);
        return next;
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
        leg = leg(path.getLast(), true);
        path = null;
    }
}
