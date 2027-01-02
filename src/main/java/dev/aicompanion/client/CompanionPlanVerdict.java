package dev.aicompanion.client;

import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.Decision;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.client.CompanionPlanRunner.Verdict;
import dev.aicompanion.entity.CompanionActionResult.Status;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The rules that judge one attempt of a step: go on, repeat what is left, or stop with a reason. */
final class CompanionPlanVerdict {
    /** Steps whose success only says a mode is on: nothing is done for good, and «стой» ends it. */
    static final Set<String> MODES = Set.of("follow", "protect", "wander", "enter_portal");
    private static final Set<String> GATHER = Set.of("gather_wood", "gather_dirt", "gather_loose", "gather_stone");
    private static final Set<String> RUN_AHEAD = Stream.concat(GATHER.stream(), Stream.of("mine_ore", "hunt_animals"))
            .collect(Collectors.toUnmodifiableSet());
    /**
     * Steps whose refusal is the whole answer even though their own work started: «подбери» says what lies around and then
     * takes up the fallback, so a repeat on «companion busy» would only delay the honest answer and show «Повтор шага».
     */
    private static final Set<String> NO_BUSY_RETRY = Set.of("pick_up");
    static final String PARTIAL_GIVEN = "partial_gather_given";

    private CompanionPlanVerdict() { }

    /** {@link CompanionPlanRunner#WORK}, and fish: a rod's work is such an order too. */
    static boolean isWork(String type) {
        return CompanionPlanRunner.WORK.contains(type) || "fish".equals(type) || "break_block".equals(type) || "open_end_portal".equals(type);
    }

    /** Whether a plan of this one step is put aside whole for a call of the model's plan: work, but not a dig that puts itself aside (CompanionParkedOrder). */
    static boolean keptAlone(String type) { return isWork(type) && !GATHER.contains(type) && !"mine_ore".equals(type); }

    /** Whether a step may run while a parked batch cooks, unless it produces its input (CompanionParkHold decides that). */
    static boolean runsAhead(PlannedAction step, String batchInput) {
        return step != null && RUN_AHEAD.contains(step.type())
                && !CompanionParkHold.held(List.of(step), List.of(new CompanionParkHold.Parked(batchInput, "")));
    }

    static Verdict decide(PlannedAction action, Attempt attempt, State before, State after, List<PlannedAction> later,
                          boolean retried, int recoveries, boolean cancelled) {
        var result = attempt.result();
        if (cancelled || result.status() == Status.CANCELLED) return stop("cancelled");
        if (result.status() == Status.PARKED) return new Verdict(Decision.PARK, null, "parked");
        if (result.success()) return new Verdict(Decision.CONTINUE, null, "verified");
        if (attempt.goesOn() || CompanionStepReport.nextTake(action, attempt, later))
            return new Verdict(Decision.CONTINUE, null, attempt.goesOn() ? "fallback_work_failed" : CompanionStepReport.NEXT_TAKE);
        if (CompanionDialogue.continueAfterPartialGather(action, later, false, result.message()))
            return new Verdict(Decision.CONTINUE, null, "partial_gather_feeds_craft");
        // A gather out of time is first repeated for the rest, below; what its last try leaves is handed over.
        if (attempt.started() && (result.status() != Status.TIMEOUT || retried || recoveries >= CompanionPlanRunner.MAX_RECOVERIES) && givesWhatCame(action, later))
            return new Verdict(Decision.CONTINUE, null, PARTIAL_GIVEN);
        if (result.status() == Status.BLOCKED) return stop("blocked");
        int gained = before.progress() >= 0 && after.progress() >= 0 ? after.progress() - before.progress() : -1;
        if (result.status() == Status.TIMEOUT && GATHER.contains(action.type()) && gained >= action.count())
            return new Verdict(Decision.CONTINUE, null, "target_collected_before_timeout");
        if (retried) return stop("step_already_repeated");
        if (recoveries >= CompanionPlanRunner.MAX_RECOVERIES) return stop("plan_recovery_budget_spent");
        if (!attempt.started() && after.busy() && isWork(action.type()) && !NO_BUSY_RETRY.contains(action.type()))
            return new Verdict(Decision.RETRY, action, "companion_busy");
        if (result.status() == Status.TIMEOUT && GATHER.contains(action.type())) {
            if (gained <= 0) return stop("timeout_without_progress");
            return new Verdict(Decision.RETRY, new PlannedAction(action.type(), action.seconds(), action.count() - gained,
                    action.item(), action.slot(), action.location(), action.interrupted(), action.continuation()), "timeout_after_progress");
        }
        return stop("failed");
    }

    /** «Наруби мне дров» that fell short: what did come is still the player's, so the hand-over of all that came follows (PlannedAction.JUST_MADE, counted). */
    private static boolean givesWhatCame(PlannedAction action, List<PlannedAction> later) {
        return CompanionWorkCommands.gift(action.type(), action.item()) != null && !later.isEmpty()
                && "give_items".equals(later.getFirst().type()) && later.getFirst().count() < PlannedAction.JUST_MADE;
    }

    /** Whether the step is a «всё» smelt: its count is the whole stock, not a number. */
    static boolean wholeSmelt(PlannedAction step) {
        return "smelt_items".equals(step.type()) && step.count() == PlannedAction.WHOLE_STOCK;
    }

    static Verdict stop(String reason) { return new Verdict(Decision.STOP, null, reason); }

    static String retryNote(Verdict verdict) {
        return "companion_busy".equals(verdict.reason()) ? "дождался конца предыдущей работы и начал снова."
                : "не успел вовремя, добираю оставшиеся " + verdict.retry().count() + ".";
    }
}
