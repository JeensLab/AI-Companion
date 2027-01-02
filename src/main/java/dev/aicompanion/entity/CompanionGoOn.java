package dev.aicompanion.entity;

import dev.aicompanion.client.PlannedAction;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;

/**
 * «Продолжай» said while he does the player's order and nothing waits to be resumed: the word urges him on. The client asks here before it
 * drops the plans in the queue for the command: with an answer nothing of his is touched, without one the command goes its usual way.
 */
public final class CompanionGoOn {
    private static final String NEVER_STOPPED = "Я и не бросал.";

    private CompanionGoOn() { }

    /** Server thread: the orders an urgent one took out of the queue before their turn wait for the word too ({@link CompanionParkedOrder}). */
    public static void keepLine(CompanionEntity c, List<PlannedAction> orders) { c.parked.deferLine(orders); }

    /** His answer, or null when he is idle or something was put aside. {@code queued}: a plan is in the client's queue: running (maybe between two steps), at its furnace or next. */
    public static String answer(ServerPlayer player, boolean queued) {
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        return c == null || waits(player, c) ? null : atWork(player, c, queued);
    }

    /**
     * The same for words that name the dragon («дальше к дракону»): what is put aside beside the goal is not asked about. Null unless the
     * dragon's goal is under way; the command then takes it up, or tells how it stands.
     */
    public static String onward(ServerPlayer player, boolean queued) {
        CompanionEntity c = CompanionEvents.getOwnedCompanion(player);
        if (c == null || c.autonomy().halted() || c.goals().outstanding()) return null;
        CompanionAgendaData.Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        boolean under = goal != null && "defeat_ender_dragon".equals(goal.playbook())
                && (goal.state() == CompanionAgenda.State.ACTIVE || goal.state() == CompanionAgenda.State.PAUSED_DANGER);
        return under ? atWork(player, c, queued) : null;
    }

    private static String atWork(ServerPlayer player, CompanionEntity c, boolean queued) {
        // The player's order, not a deed of his own or his walk to bed.
        if (!c.busyForOrders()) return queued ? NEVER_STOPPED : null;
        // An interrupted long goal would be named instead of the order he does now.
        CompanionAgendaData.Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        boolean named = c.level() == player.level() && (c.work.isActive() || c.isGatheringTask()) && (goal == null || goal.state() != CompanionAgenda.State.INTERRUPTED);
        if (!named) return NEVER_STOPPED;
        // At the long goal's step: the step alone, not the whole list of «что делаешь».
        return NEVER_STOPPED + " " + (goal != null && goal.state().suppressesDeeds()
                ? "Сейчас: " + CompanionAgendaSaid.current(player.getUUID(), goal, CompanionFacts.of(c)) + "." : CompanionWhereGoing.now(c, player));
    }

    /** Server thread: whether «продолжай» would take up a long goal on hold; the pickaxe order comes before it. */
    public static boolean resumesLongGoal(ServerPlayer player, CompanionEntity c) {
        if (c.goals().outstanding()) return false;
        CompanionAgendaData.Goal goal = CompanionAgenda.standing(player);
        return goal != null && CompanionAgenda.waitsForResume(goal, c);
    }

    /**
     * Something stands still that the word sets going: he himself after «стой», the rest of a dig or a plan (it outlives «иди сюда»), the player's stairs,
     * a long goal or the pickaxe order. A long goal that the order he does now has interrupted is not one: it comes back by itself after it. Nor is one that waits
     * for the player beside him (it stands in nobody's way), nor one that cannot go on: taken up, it would stop again at once.
     */
    private static boolean waits(ServerPlayer player, CompanionEntity c) {
        if (c.autonomy().halted() || c.parked.hasRest() || c.lift.waitsFor(player)) return true;
        if (c.goals().outstanding()) return c.goals().waitsForResume();
        CompanionAgendaData.Goal goal = CompanionAgenda.standing(player);
        return goal != null && goal.state() != CompanionAgenda.State.TOGETHER && CompanionAgenda.waitsForResume(goal, c);
    }
}
