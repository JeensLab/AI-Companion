package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;

import static dev.aicompanion.entity.CompanionWork.*;

/** Movement rules and the outcome of an order that has stopped making progress. */
final class CompanionWorkWay {
    private CompanionWorkWay() { }

    /** Busy with a block, or on a scaffold column (climbing, standing, coming down): the pickup of drops from the ground does not start then (CompanionLoot.canChase). */
    static boolean swinging(CompanionWork w) { return w.breaking.swinging() || w.foundation.onScaffold() || w.job == Job.HOUSE && w.templateJob && w.templateHouse.scaffolding(); }

    static boolean allowsRouteRecovery(CompanionWork w) {
        // Inside our own stair descent, walls around and the next cell above are the plan, not a trap. The generic
        // escape used to fill those stairs with soil and break their steps. It acts only once the walk back is confirmed gone.
        if (w.survey != null || w.guide != null || w.caveExit != null || w.rowing != null || w.roomEntry != null) return false;
        if (w.isActive() && w.phase == Phase.MINE && !w.quarrySupports.isEmpty() && !w.returnRouteBlocked) return false;
        // The own ore tunnel is the same: its walls are not a trap, and the way back is the tunnel itself.
        if (w.isActive() && w.phase == Phase.ORE && w.oreExit != null) return false;
        // The mine expedition walks and digs its own cells: its walls are the plan, not a trap, unless rock shuts the climb.
        if (w.isActive() && w.job == Job.EXPEDITION) return w.expedition.cuttingOut();
        // The stairs cut up to a player who stands higher are the plan too, and those down to the stronghold.
        if (w.isActive() && (w.handOver.climb.running() || w.job == Job.COURSE && w.course.under.active())) return false;
        // Roofs and crowns are interaction targets, not movement destinations.
        return !w.isActive() || w.job != Job.HOUSE && w.job != Job.PEN && w.phase != Phase.WOOD
                || w.workOrigin != null && w.owner.getY() < w.workOrigin.getY() - 1.25;
    }

    /** Packing a field bench can time out after the order itself has already succeeded. */
    static boolean stalled(CompanionWork w) {
        if (!w.progress.timedOut()) return false;
        String doing = w.owner.getLastTaskResult().strip();
        if (doing.endsWith(".")) doing = doing.substring(0, doing.length() - 1);
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "work_stalled", "entity", w.owner.getUUID(), "w.job", w.job, "w.phase", w.phase,
                "status", doing, "seconds", STALL_TICKS / 20, "position", w.owner.blockPosition(), "state", w.diagnosticState());
        if (w.phase == Phase.PACK && w.packResult != null) {
            String left = w.packTarget == null ? "" : " Походный верстак оставил на " + w.packTarget.toShortString() + ".";
            w.packTarget = null;
            w.finish(new CompanionActionResult(w.packResult.success(), w.packResult.message() + left, w.packResult.status(), w.packResult.evidence())); return true;
        }
        w.finish(CompanionActionResult.blocked("Полторы минуты стоял без продвижения" + (doing.isEmpty() ? "" : ": «" + doing + "»")
                + ". Остановился, вещи у меня." + w.expedition.leftOpen()));
        return true;
    }

    /**
     * go_to_place: the normal walk to the marker's point, in legs like any long way (CompanionTravel), never a teleport.
     * Arriving within a couple of blocks is the marker; no path at all is said as such.
     */
    static void walkToPlace(CompanionWork w, ServerLevel level) {
        if (w.owner.portals.leg.step(level)) return;
        if (w.placeGoal == null) { w.finish(false, "Не знаю, куда идти."); return; }
        if (w.escort.holds(level, w.placeGoal)) return;
        String arrived = w.placeHome ? "Пришёл домой." : "Пришёл к метке «" + w.placeName + "»: " + w.placeGoal.toShortString() + ".";
        if (w.owner.blockPosition().distSqr(w.placeGoal) <= 4) {
            w.owner.portals.leg.done(); w.finish(true, arrived);
            return;
        }
        w.owner.workStatus(w.placeHome ? "Иду домой." : "Иду к метке «" + w.placeName + "» на " + w.placeGoal.toShortString() + ".");
        var step = w.owner.travel().toward(w.placeGoal, 2);
        if (step == CompanionTravel.Step.WALKING) return;
        w.owner.travel().reset();
        if (step == CompanionTravel.Step.NEAR || w.owner.blockPosition().distSqr(w.placeGoal) <= 4)
            { w.owner.portals.leg.done(); w.finish(true, arrived); }
        else w.finish(false, w.placeHome ? "Домой дойти не смог: нет пути." : "До метки «" + w.placeName + "» дойти не смог: нет пути.");
    }
}
