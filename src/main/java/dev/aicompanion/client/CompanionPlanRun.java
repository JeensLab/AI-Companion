package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionPillar;
import dev.aicompanion.entity.CompanionWoodKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** The state of one running plan: the steps still to run, what the rules collected, and the report lines. */
final class CompanionPlanRun {
    final List<PlannedAction> plan;
    final CompanionPlanRunner.Port port;
    final List<String> reports = new ArrayList<>();
    /** Given-up obtain_item orders and the later steps skipped with them. */
    final List<PlannedAction> dropped = new ArrayList<>();
    int recoveries;
    /** «Всё» smelts of this plan that found nothing of theirs carried. */
    int absent;
    boolean cancelled;
    /** A step stopped the plan, a part was given up or a fallback work failed: set where the report is told so. */
    boolean failed, partial;
    /** The obtain_item being run, where its unfinished steps end in the plan, and what the replan after the last step must know. */
    PlannedAction obtain;
    /** Whether the running obtain counts the whole bag (a shortage insert, a craft turned into «get», a long goal's top-up). */
    boolean obtainTotal, obtainTotalPending;
    boolean obtainDirect;
    /** The obtain_item root whose chain just finished: a split order's cumulative next step continues its count. */
    PlannedAction lastObtain;
    /** How many of the obtain item were in the bag when the running chain was last planned: progress is the bag, not the step list. */
    Integer obtainBag;
    /** The lines of a leaf order's partial gathers, kept for the report in case the replan gives the order up. */
    final List<String> gathered = new ArrayList<>();
    /** The unfinished steps before the step that ran last, whether it failed, and its message. */
    List<PlannedAction> before;
    boolean lastFailed;
    String lastMessage;
    int obtainEnd, obtainSteps, noGain;
    /** The ores (mine_ore items) the running obtain_item looked for in vain. Its own: the next order looks again, he may see some by then. */
    final Set<String> barren = new HashSet<>();
    /** The last failure message among the no-gain steps in a row, if any of them failed. */
    String noGainFailure;
    String helpWarning = "";
    /** The message of the step before, when it fell short and what it brought is to be handed over (givesWhatCame). */
    String cameShort;
    /** The message of a wood search that found no tree (status NO_TREE: not a chance to repeat, the same for every part that needs wood): later parts that need wood give up with it at once. */
    String noTree;
    /** Whether the search for wood of no species in particular found none (then no wood step runs), else the species it found none of (only their steps give up). */
    boolean noTreeAny;
    final Set<CompanionWoodKind> noTreeKinds = EnumSet.noneOf(CompanionWoodKind.class);
    boolean replan;
    /** The goal_resume step was looked up once: a second look would take nothing and must not loop. fromRest: it found a rest put aside. */
    boolean resumed, fromRest;
    /** Looked once whether he is by the player to lead him. */
    boolean met;
    /** The step that runs now and its index; a retry differs from the plan's own step. */
    PlannedAction running;
    int runningAt = -1;
    /** What a cancel left of the plan; null until one did. The last batch a collection waited for and the step behind a settle, for that rest. */
    List<PlannedAction> rest;
    long settling;
    PlannedAction settlingStep;
    /** The parked batch that is still cooking while the next independent steps run. */
    Pending pending;
    /** What a build_portal step was short of and is got for it: once each. */
    final Set<String> gotForPortal = new HashSet<>();
    /** The build_portal step put back after the obtain_item inserted for it, and the item it lacked. */
    PlannedAction builtAfter;
    String builtFor;
    /** The shortage line of a fish step whose rod is being got: said if the rod cannot be got either. */
    String builtBecause;
    /** The crafts already asked about the chests and the takes put before them, each by itself. */
    final Set<PlannedAction> supply = Collections.newSetFromMap(new IdentityHashMap<>());
    final Map<PlannedAction, Integer> asked = new IdentityHashMap<>();
    /**
     * The craft that became the running obtain_item (its item and count): what it lacks is named, from the order planned afresh, if the obtain is given up.
     * ponytail: not kept in the rest of a cancelled plan, so after «продолжай» the shortage is forgotten and the plain reasons are said;
     * to keep it, put the craft into the obtain_item that keepRest puts aside.
     */
    String craftRequested;
    int craftCount;

    CompanionPlanRun(List<PlannedAction> plan, CompanionPlanRunner.Port port) { this.plan = new ArrayList<>(plan); this.port = port; }

    /** Remembers the pillar-descent help line of the last message, said with the reasons of a failed part. */
    void rememberHelp(String message) {
        if (message == null) return;
        int at = message.indexOf(CompanionPillar.DESCENT_HELP);
        if (at >= 0) helpWarning = message.substring(at).trim();
    }

    /** Whether a wood step is one a search already found no tree for: any step after a search for no species in particular, else only a step for that species. */
    boolean noTreeFor(PlannedAction step) {
        return noTreeAny || noTreeKinds.contains(CompanionWoodKind.of(step.item()));
    }

    /** The batch number of a parked attempt, or 0 when it named none. */
    static long batchOf(CompanionPlanRunner.Attempt parked) {
        return parked.result().evidence() == null ? 0 : parked.result().evidence().workId();
    }

    CompanionPlanRunner.Outcome outcome(int stoppedAt) {
        List<PlannedAction> skipped = new ArrayList<>(plan.subList(Math.min(stoppedAt, plan.size()), plan.size()));
        skipped.addAll(dropped);
        if (cancelled) skipped.clear();
        List<String> lines = new ArrayList<>(reports.stream().filter(Objects::nonNull).toList());
        if (!skipped.isEmpty()) CompanionDiagnostics.event(port.trace(), "step_skipped", "actions", skipped, "reason", "previous_step_failed");
        if (!skipped.isEmpty()) lines.add(CompanionDialogue.SKIPPED_PREFIX + CompanionDialogue.describeAll(skipped));
        return new CompanionPlanRunner.Outcome(String.join("\n", lines), List.copyOf(skipped), recoveries, cancelled,
                cancelled && rest != null ? rest : List.of(), failed, partial);
    }

    /** A smelt step that parked: its attempt, and the report slot kept so the report stays in the order of the plan. */
    record Pending(CompanionPlanRunner.Attempt parked, PlannedAction action, CompanionPlanRunner.State before, int slot, int index) { }
}
