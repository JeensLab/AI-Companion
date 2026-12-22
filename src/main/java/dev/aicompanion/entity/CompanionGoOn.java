package dev.aicompanion.entity;

import net.minecraft.server.level.ServerPlayer;

/**
 * «Продолжай» said while he does the player's order and nothing waits to be resumed: the word urges him on. The client asks here before it
 * drops the plans in the queue for the command: with an answer nothing of his is touched, without one the command goes its usual way.
 */
public final class CompanionGoOn {
    private CompanionGoOn() { }

    /** His answer, or null when he is idle or something was put aside. {@code running}: a plan runs in the client's queue (it may be between two steps). */
    public static String answer(ServerPlayer player, boolean running) {
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        if (c == null || waits(player, c)) return null;
        // The work of the plan, not a deed of his own that the plan's next step takes over.
        if (c.hasActiveWorkOrder() && !c.autonomy().running() && c.level() == player.level()) return "Я и не бросал. " + CompanionWhereGoing.now(c, player);
        return running ? "Я и не бросал." : null;
    }

    /** A long goal or the pickaxe order that stands still, for «продолжай» to set going again. A dig or a plan put aside is dropped by the next order, so beside running work there is none. */
    private static boolean waits(ServerPlayer player, CompanionEntity c) {
        CompanionGoals.State order = c.goals().state();
        if (c.goals().outstanding()) return order != CompanionGoals.State.ACTIVE && order != CompanionGoals.State.PAUSED_COMBAT;
        CompanionAgendaData data = CompanionAgendaData.get(player.server);
        CompanionAgendaData.Goal goal = data.active(player.getUUID());
        if (goal == null || !goal.state().outstanding()) return data.deferred(player.getUUID()) != null;
        return goal.state() != CompanionAgenda.State.ACTIVE && goal.state() != CompanionAgenda.State.PAUSED_DANGER;
    }
}
