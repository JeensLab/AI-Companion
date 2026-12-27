package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * The next advance of the staircase when the straight step is not the best one: after a refusal of that step in an earlier
 * attempt he turns at once, and where the step only lacks its floor he turns only if the turn needs nothing placed. So he does
 * where the step goes through the plug of a big cave, to a side that keeps clear of such plugs; with no such side he goes on.
 */
final class CompanionExpeditionDetour {
    private CompanionExpeditionDetour() { }

    /** The step to take from {@code stand}, or null when the straight step is blocked or refused and there is no turn: the stairs end here. */
    static CompanionExpeditionStep next(CompanionWork w, CompanionExpeditionDig dig, CompanionExpeditionCave cave, ServerLevel level, BlockPos stand, Direction dir,
                                        boolean mayTurn, boolean mayLeaveCave) {
        CompanionShaftPlan.Avoid avoid = w.mine.avoid();
        boolean refused = avoid.refused().test(stand, dir);
        CompanionShaftPlan.Kind kind = CompanionShaftPlan.assessStep(level, stand, dir, w.mine.seals(), avoid).kind();
        boolean shut = refused || kind == CompanionShaftPlan.Kind.BLOCKED;
        if (mayLeaveCave && !shut && cave.crossesWide(CompanionShaftPlan.advanceCells(stand, dir))) {
            Direction out = awayFromCave(w, cave, level, stand, dir);
            if (out != null) return CompanionExpeditionStep.landing(w, dig, stand, out);
        }
        Direction side = mayTurn && (shut || kind == CompanionShaftPlan.Kind.FLOOR) ? CompanionShaftPlan.chooseTurn(level, stand, dir, w.mine.seals(), avoid) : null;
        if (side != null && (refused || kind != CompanionShaftPlan.Kind.BLOCKED && CompanionShaftPlan.turnCost(level, stand, side, w.mine.seals(), avoid) == 0)) {
            return CompanionExpeditionStep.landing(w, dig, stand, side);
        }
        return shut && side == null ? null : CompanionExpeditionStep.stair(w, dig, stand, dir);
    }

    /**
     * The side that needs nothing placed and whose landing, first step and cells beside the step ahead keep clear of big caves' plugs, the
     * farther from them of two; null with none. Plugs on both sides of the step are a cave across the way: a turn would only run along it.
     */
    private static Direction awayFromCave(CompanionWork w, CompanionExpeditionCave cave, ServerLevel level, BlockPos stand, Direction dir) {
        Direction best = null;
        for (Direction side : List.of(CompanionShaftPlan.left(dir), CompanionShaftPlan.right(dir))) {
            BlockPos landing = CompanionShaftPlan.landing(stand, side);
            if (CompanionShaftPlan.turnCost(level, stand, side, w.mine.seals(), w.mine.avoid()) != 0 || cave.crossesWide(CompanionShaftPlan.column(landing))
                    || cave.crossesWide(CompanionShaftPlan.advanceCells(landing, side)) || cave.crossesWide(CompanionShaftPlan.advanceCells(landing, dir))) continue;
            if (best == null || cave.fromWide(landing) > cave.fromWide(CompanionShaftPlan.landing(stand, best))) best = side;
        }
        return best;
    }
}
