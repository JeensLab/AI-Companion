package dev.aicompanion.entity;

import net.minecraft.server.level.ServerPlayer;

/**
 * «Продолжай» said while he does the player's order and nothing waits to be resumed: the word urges him on. The client asks here before it
 * drops the plans in the queue for the command: with an answer nothing of his is touched, without one the command goes its usual way.
 */
public final class CompanionGoOn {
    private static final String NEVER_STOPPED = "Я и не бросал.";

    private CompanionGoOn() { }

    /** «Вернись к цели», «продолжай цель»: the player means the goal, whatever he does now. */
    public static boolean namesGoal(String text) { return text.toLowerCase(java.util.Locale.ROOT).matches("(?sU).*\\bцел(ь|и|ью)\\b.*"); }

    /** His answer, or null when he is idle or something was put aside. {@code queued}: a plan is in the client's queue: running (maybe between two steps), at its furnace or next. */
    public static String answer(ServerPlayer player, boolean queued) {
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        if (c == null || waits(player, c)) return null;
        // The player's order, not a deed of his own or his walk to bed.
        if (!c.busyForOrders()) return queued ? NEVER_STOPPED : null;
        // An interrupted long goal would be named instead of the order he does now.
        CompanionAgendaData.Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        boolean named = c.level() == player.level() && (c.work.isActive() || c.isGatheringTask()) && (goal == null || goal.state() != CompanionAgenda.State.INTERRUPTED);
        return named ? NEVER_STOPPED + " " + CompanionWhereGoing.now(c, player) : NEVER_STOPPED;
    }

    /**
     * Something stands still that the word sets going: he himself after «стой», the rest of a dig or a plan (it outlives «иди сюда»), a long goal or
     * the pickaxe order. A long goal that the order he does now has interrupted is not one: it comes back by itself after it. Nor is one that cannot
     * go on: taken up, it would stop again at once.
     */
    private static boolean waits(ServerPlayer player, CompanionEntity c) {
        if (c.autonomy().halted() || c.parked.hasRest()) return true;
        if (c.goals().outstanding()) return c.goals().waitsForResume();
        CompanionAgendaData data = CompanionAgendaData.get(player.server);
        CompanionAgendaData.Goal goal = data.active(player.getUUID());
        if (goal == null || !goal.state().outstanding()) {
            CompanionAgendaData.Goal put = data.deferred(player.getUUID());
            return put != null && CompanionAgenda.waitsForResume(put, c);
        }
        return !goal.state().suppressesDeeds() && CompanionAgenda.waitsForResume(goal, c);
    }
}
