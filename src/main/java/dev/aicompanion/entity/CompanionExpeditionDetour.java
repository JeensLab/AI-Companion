package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * The next advance of the staircase when the straight step is not the best one: after a refusal of that step in an earlier
 * attempt he turns at once, and where the step only lacks its floor he turns only if the turn needs nothing placed. So he does
 * where the step goes through the plug of a big cave that lies to one side of him, away from it; else he goes on.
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
     * The side away from a big cave that lies to one side only: its plugs stand beside him on the other side, none beside, on or past
     * this side's landing, and the landing is unbroken rock needing nothing placed (air there is the same cave, a plug not laid yet).
     * Null with none: at the face of a cave, or with it across the way, a turn would merely run along it.
     */
    private static Direction awayFromCave(CompanionWork w, CompanionExpeditionCave cave, ServerLevel level, BlockPos stand, Direction dir) {
        for (Direction side : List.of(CompanionShaftPlan.left(dir), CompanionShaftPlan.right(dir))) {
            BlockPos landing = CompanionShaftPlan.landing(stand, side);
            if (flanked(cave, stand.relative(side.getOpposite()), dir) && !flanked(cave, landing, dir) && !cave.crossesWide(CompanionShaftPlan.advanceCells(landing, side))
                    && !cave.crossesSeal(CompanionShaftPlan.column(landing))
                    && CompanionShaftPlan.column(landing).stream().noneMatch(cell -> CompanionShaftPlan.open(level, cell))
                    && CompanionShaftPlan.turnCost(level, stand, side, w.mine.seals(), w.mine.avoid()) == 0) return side;
        }
        return null;
    }

    /** A plug of a big cave stands in the column at {@code cell} or in the step from it along {@code dir}. */
    private static boolean flanked(CompanionExpeditionCave cave, BlockPos cell, Direction dir) {
        return cave.crossesWide(CompanionShaftPlan.column(cell)) || cave.crossesWide(CompanionShaftPlan.advanceCells(cell, dir));
    }
}
