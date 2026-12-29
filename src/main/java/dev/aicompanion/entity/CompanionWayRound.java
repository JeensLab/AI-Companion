package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

/**
 * «Обходим» to his own question (CompanionWaterAnswer): first along the shore to the side he named, then on along the line moved
 * there, and back to the course only when no water lies ahead on it, so that he does not swim across what he went round.
 */
final class CompanionWayRound {
    /** This near the side asked for, he turns along the course. */
    private static final double THERE = 5;
    /** Where the shore bends into the water, a point farther back from it, or a little on. */
    private static final int[] BACK = {0, -8, -4, 4, -2};

    private final CompanionCourse course;
    boolean on, sideways;
    /** The line moved aside this far, once he is there. */
    int side;

    CompanionWayRound(CompanionCourse course) { this.course = course; }

    void begin(double target) { on = sideways = true; side = (int) Math.round(target); }

    void end() { on = sideways = false; }

    /** True when he is as far aside as asked, or past it: {@code lateral}, how far he is now. */
    boolean there(double lateral) { return (side - lateral) * Integer.signum(side) <= THERE; }

    /** The line he goes on by: the side asked for, or farther where the water across the way carried him. */
    int turn(double lateral) {
        if ((lateral - side) * Integer.signum(side) > 0) side = (int) Math.round(lateral);
        return side;
    }

    /**
     * The next point of the way aside, a leg nearer the side, with {@code tried} points given up; water across the way is crossed
     * as on the course, up to {@code crossing} wide. Null when there is none (wider water, lava) or it is not loaded yet.
     */
    BlockPos point(ServerLevel level, double lateral, int leg, int crossing, int tried) {
        int from = (int) Math.round(lateral), sign = Integer.signum(side - from);
        int ahead = Math.min(leg, Math.abs(side - from)), water = 0;
        BlockPos floor = course.w.owner.blockPosition();
        for (int step = 1; step <= ahead + crossing; step++) {
            BlockPos column = course.column(BACK[tried], from + sign * step);
            if (!level.hasChunkAt(column)) return null;
            BlockPos top = CompanionCourse.top(level, column, floor);
            if (top == null) continue;
            floor = top;
            if (CompanionCourse.lavaNear(level, top)) return null;
            if (level.getFluidState(top.below()).is(FluidTags.WATER)) {
                if (++water > crossing) return null;
                continue;
            }
            water = 0;
            if (step >= ahead && CompanionCourse.stands(level, top)) return top;
        }
        return null;
    }

    /** Any water on the course itself from {@code along} to {@code reach} past here, or past where he asked. */
    boolean waterAhead(ServerLevel level, double along, double asked, int reach) {
        BlockPos from = course.w.owner.blockPosition();
        for (double at = along + 1; at <= Math.max(along, asked) + reach; at++) {
            BlockPos top = CompanionCourse.top(level, course.column(at, 0), from);
            if (top == null) continue;
            from = top;
            if (level.getFluidState(top.below()).is(FluidTags.WATER)) return true;
        }
        return false;
    }
}
