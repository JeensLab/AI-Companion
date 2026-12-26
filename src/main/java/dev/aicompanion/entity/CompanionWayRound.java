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
    private static final int[] BACK = {0, -6, -12, 6, -18};

    private final CompanionCourse course;
    boolean on, sideways;
    /** The line moved aside this far, once he is there. */
    int side;

    CompanionWayRound(CompanionCourse course) { this.course = course; }

    void begin(double target) { on = sideways = true; side = (int) Math.round(target); }

    void end() { on = sideways = false; }

    /** True when he is as far aside as asked: {@code lateral}, how far he is now. */
    boolean there(double lateral) { return Math.abs(side - lateral) <= THERE; }

    /**
     * The next point of the way aside, a leg nearer the side, with {@code tried} points given up; null when there is none or it
     * is not loaded yet.
     */
    BlockPos point(ServerLevel level, double lateral, int leg, int tried) {
        int next = (int) Math.round(lateral + Math.max(-leg, Math.min(leg, side - lateral)));
        BlockPos column = course.column(BACK[tried], next);
        if (!level.hasChunkAt(column)) return null;
        BlockPos top = CompanionCourse.top(level, column, course.w.owner.blockPosition());
        return top != null && CompanionCourse.stands(level, top) && !level.getFluidState(top.below()).is(FluidTags.WATER)
                && !CompanionCourse.lavaNear(level, top) ? top : null;
    }
}
