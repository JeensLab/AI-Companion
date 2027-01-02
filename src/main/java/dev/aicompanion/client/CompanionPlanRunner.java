package dev.aicompanion.client;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.client.CompanionPlanRun.Pending;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionActionResult.Status;
import dev.aicompanion.entity.CompanionCrafting;
import dev.aicompanion.entity.CompanionGame;
import dev.aicompanion.entity.CompanionLeaves;
import dev.aicompanion.entity.CompanionWoodKind;
import dev.aicompanion.entity.CompanionWork;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Runs a validated plan step by step. A failed step is repeated at most once, only on server
 * evidence (the companion was still finishing earlier work, or a timeout came after real
 * progress), and at most {@link #MAX_RECOVERIES} times per plan. Nothing new is invented here:
 * a repeat is the same allowlisted action, possibly with the remaining count.
 * No client classes, so GameTests drive the same logic as the game.
 */
public final class CompanionPlanRunner {
    public static final int MAX_RECOVERIES = 2;
    public static final int IDLE_WAIT_SECONDS = 20;
    /** Collections in a row that parked again before the plan gives the batch up: a «всё» smelt cooks a stack a round, a full bag is 36 of them. */
    private static final int MAX_REPARKS = 64;
    /** In a row, steps of one obtain_item after which the bag layout is unchanged: the second one gives the part up. */
    private static final int NO_GAIN_LIMIT = 2;
    /** A craft asks the chests at most this many times: once, and once more after a take. */
    private static final int MAX_SUPPLY_ASKS = 2;
    /** Steps run for one obtain_item, replans included: twice the longest chain the planner gives (CompanionObtain.MAX_STEPS). */
    public static final int MAX_OBTAIN_STEPS = 32;
    /** What a wood search says when it found no log (status NO_TREE): the goal reads it from the plan's report. */
    public static final String NO_TREE = "Не нашёл доступного дерева";
    /** Orders that the server rejects while another work order is still active. */
    public static final Set<String> WORK = Set.of(CompanionSampleOrder.ACTION, CompanionBlockOrder.ACTION, CompanionFoundationOrder.ACTION, "guide_landmark", "guide_death", "find_cave_exit", "row_boat", "gather_wood", "gather_dirt", "gather_loose", "gather_stone", "store_items", "take_items", "sort_chests",
            "build_house", "craft_item", "place_block", "give_items", "give_wood", "smelt_items", "mine_ore", "brew_potions", "upgrade_gear", "hunt_animals", "build_pen", "breed_animals", "scout_traders", "trade_items", "farm_crops", "harvest_crops", "dig_for_diamonds", "use_bone_meal", "compost_meal", "fill_bucket", "mine_obsidian", "gather_block", "hunt_drop", "build_portal", "build_cobble_gen", "build_golem", "pick_up", "go_to_place", "disenchant_item", "compost_items", "shear_sheep", "milk_animal", "collect_eggs", "strip_log", "harvest_hive", "scoop_mob", "scoop_block", "nether_go", "nether_back",
            "tame_cat", "find_cat", "sit_cat", "tame_dog", "find_dog", "sit_dog", "tame_parrot", "find_parrot", "sit_parrot", "tame_horse", "ride_horse");
    static boolean keptAlone(String type) { return CompanionPlanVerdict.keptAlone(type); }

    public interface Port {
        String trace();
        boolean cancelled();
        /** Companion state between steps, read on the server thread. */
        CompletableFuture<State> state(PlannedAction action);
        /** Dispatches the action and completes with its verified result, not with the acknowledgement. */
        CompletableFuture<Attempt> run(PlannedAction action);
        CompletableFuture<Void> pause(int seconds);
        default void progress(List<PlannedAction> plan, int index) { }
        /** How many of the item he carries now. */
        default CompletableFuture<Integer> carried(String item) { return CompletableFuture.completedFuture(0); }
        /** carried without the things already made for the player and not given yet: those are part of what the hand-over owes. */
        default CompletableFuture<Integer> stock(String item) { return carried(item); }
        /** How many of the item made for the player he has now: those of the craft, or the growth over {@code stock} when it was no craft. */
        default CompletableFuture<Integer> made(String item, int stock) { return carried(item).thenApply(have -> have - stock); }
        /** The take_items steps that bring from the chests what the craft lacks (CompanionCraftSupply); none for most. */
        default CompletableFuture<List<PlannedAction>> craftTakes(PlannedAction craft, boolean forPlayer) { return CompletableFuture.completedFuture(List.of()); }

        /** «брёвна — 6»: each thing the bag lacks for the craft. */
        default CompletableFuture<List<String>> craftLacking(String item, int count) { return CompletableFuture.completedFuture(List.of()); }

        /** What the craft lacks with the bag as it is now, and whether the bag with what the chain's steps bring makes it (CompanionCrafting.lack); null when nothing. */
        default CompletableFuture<CompanionCrafting.Lack> craftLack(String requested, int count, List<PlannedAction> chain) { return CompletableFuture.completedFuture(null); }
        /** obtain_item turned into the steps that get the item, or the reason it cannot be got. */
        default CompletableFuture<Expansion> expand(PlannedAction action) {
            return CompletableFuture.completedFuture(new Expansion(List.of(), "Не умею добывать этот предмет."));
        }
        /** The same for an order that counts only what it brings; a nested obtain is no such order. */
        default CompletableFuture<Expansion> expand(PlannedAction action, boolean newOnly) { return expand(action); }
        /** {@code ownBuilds}: this is a direct player's order, so its own blocks may serve as the last resort. */
        default CompletableFuture<Expansion> expand(PlannedAction action, boolean newOnly, boolean ownBuilds) { return expand(action, newOnly); }
        /** A new obtain_item begins: the bag as it is now is not part of what this order brings. */
        default CompletableFuture<Void> beginObtain(PlannedAction action) { return CompletableFuture.completedFuture(null); }
        /** The same, with whether this order counts only what it brings (a craft turned into «get» counts the bag it has). */
        default CompletableFuture<Void> beginObtain(PlannedAction action, boolean newOnly) { return beginObtain(action); }
        /** An interrupted order resumed from a put-aside plan: keeps the bag baseline it started with; returns the mode chosen. */
        default CompletableFuture<Boolean> beginObtain(PlannedAction action, boolean newOnly, boolean resumed) {
            return beginObtain(action, newOnly).thenApply(unused -> newOnly);
        }
        /** The obtain order for this item is over: its starting count is no longer kept. */
        default void endObtain(String item) { }
        /** A long goal's top-up or a shortage insert: obtain_item counts what he should hold in all, not only what it brings. */
        default boolean wholeBagObtains() { return false; }
        /** The same for a chain that looked for these ores (its mine_ore items) in vain: what is made another way is made that way. */
        default CompletableFuture<Expansion> expand(PlannedAction action, Set<String> barren) { return expand(action); }
        /** {@code barren} together with the counting mode: the same as the three-argument form otherwise. */
        default CompletableFuture<Expansion> expand(PlannedAction action, boolean newOnly, boolean ownBuilds, Set<String> barren) { return expand(action, newOnly, ownBuilds); }
        /** True when the queue lets this plan's long smelt park; a port without a queue never parks, so everything stands at the furnace as before. */
        default boolean parkable() { return false; }
        /** The plan owns the parked batch from now on, even if it is cancelled before it ever waits for it. */
        default void own(long batchId) { }
        /** Completes when the batch is ready to collect and the plan holds the queue slot again; fails with CancellationException if cancelled meanwhile. */
        default CompletableFuture<Void> park(long batchId) { return CompletableFuture.completedFuture(null); }
        /** The batch is collected (the collection was accepted): nothing is left for the queue to release or orphan. */
        default void collected(long batchId) { }
        /** True when the plan gave the slot away at a step boundary (it is back on the slot when this completes). */
        default CompletableFuture<Boolean> checkpoint() { return CompletableFuture.completedFuture(false); }
        /** «Продолжай»: the rest of a plan an urgent order put aside, taken from the companion; empty when none waits. */
        default CompletableFuture<List<PlannedAction>> resume() { return CompletableFuture.completedFuture(List.of()); }
        /** Whether «продолжай» would take up a long goal on hold. */
        default CompletableFuture<Boolean> resumesLongGoal() { return CompletableFuture.completedFuture(false); }
        /** Whether he is too far from the player to lead him anywhere. */
        default CompletableFuture<Boolean> apart() { return CompletableFuture.completedFuture(false); }
        default void waitsBusy(String type) {} // a step turned away while he is at other work: it is tried again after that
        default void gaveUpPart() {} // an obtain_item was given up
    }
    /** steps end with verify_item, so the order succeeds only by the bag. */
    public record Expansion(List<PlannedAction> steps, String refusal) { }
    /** busy: an earlier order is still finishing. progress: physical pickups for gather steps, -1 if not measured. */
    public record State(boolean busy, int progress) { }
    /**
     * started: the server accepted the order, so the result comes from real work. goesOn: the work a «подбери» fell back on; its failure
     * does not stop the plan, but the order is not done.
     */
    public record Attempt(CompanionActionResult result, boolean started, boolean goesOn) {
        public Attempt(CompanionActionResult result, boolean started) { this(result, started, false); }
    }
    public enum Decision { CONTINUE, RETRY, STOP, PARK }
    public record Verdict(Decision decision, PlannedAction retry, String reason) { }
    /**
     * cancelled: the plan ended by its own cancel, not by what the steps did. rest: what a cancel left of a plan of several steps (from
     * the first one not confirmed done), for an urgent order to put aside; empty otherwise. partial: it went on with less than was asked.
     */
    public record Outcome(String report, List<PlannedAction> skipped, int recoveries, boolean cancelled, List<PlannedAction> rest, boolean failed, boolean partial) {
        /** Whether the order is done, for the task list: never read from the words of the report. */
        public boolean completed() { return !failed && !cancelled; }
    }

    private CompanionPlanRunner() { }

    public static Verdict decide(PlannedAction action, Attempt attempt, State before, State after, List<PlannedAction> later,
                                 boolean retried, int recoveries, boolean cancelled) {
        return CompanionPlanVerdict.decide(action, attempt, before, after, later, retried, recoveries, cancelled);
    }

    public static CompletableFuture<Outcome> run(List<PlannedAction> plan, Port port) {
        CompanionPlanRun run = new CompanionPlanRun(plan, port);
        if (plan.isEmpty()) return CompletableFuture.completedFuture(run.outcome(0));
        return step(run, 0, plan.getFirst(), false).thenApply(run::outcome);
    }

    private static CompletableFuture<Integer> step(CompanionPlanRun run, int index, PlannedAction action, boolean retried) {
        // The step as it runs now (a retry asks only for what is left): the rest of a cancel starts with it.
        if (action != null) { run.running = action; run.runningAt = index; }
        if (action != null && run.obtain == null && !"obtain_item".equals(action.type())) run.lastObtain = null;

        // The first step that needs the product of the parked batch, or the end of the plan, waits for it and collects it.
        if (settleFirst(run, index, action))
            return settle(run, false).thenCompose(goesOn -> {
                if (goesOn) return step(run, index, action, retried);
                if (run.cancelled) CompanionPlanRest.keepRest(run, index, run.settling, run.settlingStep);
                return CompletableFuture.completedFuture(index);
            });
        if (index >= run.plan.size() && !run.replan) return CompletableFuture.completedFuture(index);

        Port port = run.port;
        var justMade = resolveJustMade(run, index, action, retried, port);
        if (justMade != null) return justMade;

        port.progress(List.copyOf(run.plan), index);
        if (port.cancelled()) return cancelStep(run, index, port);
        if (run.replan) return replan(run, index);

        var resume = resumeGoal(run, index, action, retried, port);
        if (resume != null) return resume;
        var apart = apartFirst(run, index, action, retried, port);
        if (apart != null) return apart;
        if ("obtain_item".equals(action.type())) return startObtain(run, index, action, port);

        var craft = craftSupply(run, index, action, retried, port);
        if (craft != null) return craft;
        return checkpointOrDispatch(run, index, action, retried, port);
    }

    /** The plan's own cancel at a step boundary: reports it and keeps what is left of the plan for «продолжай». */
    private static CompletableFuture<Integer> cancelStep(CompanionPlanRun run, int index, Port port) {
        CompanionDiagnostics.event(port.trace(), "step_cancelled", "step", index + 1, "reason", "generation_changed");
        run.reports.add("План отменён командой остановки.");
        run.cancelled = true;
        long batch = run.pending == null ? 0 : CompanionPlanRun.batchOf(run.pending.parked());
        PlannedAction smelt = run.pending == null ? null : run.pending.action();
        CompanionPlanRest.keepRest(run, index, batch, smelt);
        return CompletableFuture.completedFuture(index);
    }

    /** The step at this index, or null when the plan ends here. */
    private static PlannedAction stepAt(CompanionPlanRun run, int index) {
        return index < run.plan.size() ? run.plan.get(index) : null;
    }

    /**
     * «Сделай мне факелы» (PlannedAction.JUST_MADE): the bag is counted before the craft, and the hand-over is of what was made.
     * Both numbers go into the step before the cancel check, so a plan put aside keeps them.
     */
    private static CompletableFuture<Integer> resolveJustMade(CompanionPlanRun run, int index, PlannedAction action, boolean retried, Port port) {
        for (int at = index; at < run.plan.size(); at++) {
            PlannedAction give = run.plan.get(at);
            if (!"give_items".equals(give.type())) continue; // a count below zero is another word in the other actions
            boolean counted = give.count() < PlannedAction.JUST_MADE;
            if (counted ? at > index : give.count() != PlannedAction.JUST_MADE) continue;
            int place = at;
            return (counted ? port.made(give.item(), PlannedAction.JUST_MADE - 1 - give.count()) : port.stock(give.item())).thenCompose(have -> {
                int count = counted ? have : PlannedAction.JUST_MADE - 1 - have;
                // Nothing came at all: the reason of the step that failed is the answer.
                if (counted && count <= 0 && run.cameShort != null) {
                    run.plan.remove(place);
                    run.reports.remove(CompanionShortOrder.CAME_SHORT + run.cameShort);
                    run.reports.add("План остановлен: " + run.cameShort);
                    run.failed = true;
                    return step(run, index, stepAt(run, index), false);
                }
                // Nothing of what was made is left (used up while the plan waited): no hand-over, as 0 is «всё» and the old ones stay.
                if (counted && count <= 0) {
                    run.plan.remove(place);
                    run.failed = true;
                    run.reports.add("План остановлен: " + PlannedAction.noneLeft(CompanionDialogue.itemName(give.item())));
                    return step(run, index, stepAt(run, index), false);
                }
                run.plan.set(place, give.withCount(count));
                return step(run, index, place == index ? run.plan.get(index) : action, retried);
            });
        }
        return null;
    }

    /**
     * «Продолжай»: the rest of the plan an urgent order put aside takes the place of the step, as an obtain_item's chain does.
     * The words that name the goal are not about that plan: it stays aside.
     */
    private static CompletableFuture<Integer> resumeGoal(CompanionPlanRun run, int index, PlannedAction action, boolean retried, Port port) {
        if (!"goal_resume".equals(action.type()) || run.resumed) return null;
        boolean beside = PlannedAction.BESIDE.equals(action.slot());
        if (!beside && "long".equals(action.item())) return null;
        int number = index + 1;
        return ("long".equals(action.item()) ? CompletableFuture.completedFuture(List.<PlannedAction>of()) : port.resume()).thenCompose(rest -> {
            run.resumed = true;
            if (!rest.isEmpty()) {
                run.fromRest = true;
                CompanionDiagnostics.event(port.trace(), "plan_resumed", "step", number, "steps", rest);
                run.plan.remove(index);
                run.plan.addAll(index, rest);
                return step(run, index, run.plan.get(index), false);
            }
            if (!beside || index + 1 >= run.plan.size()) return step(run, index, action, retried);
            // Only a long goal is taken up first: the order beside it interrupts it, and it comes back by itself. Anything else
            // would be paused again by that order (the pickaxes) or start work outside the plan and have it refused (a smelt).
            return port.resumesLongGoal().thenCompose(goal -> {
                if (!goal) run.plan.add(run.plan.remove(index));
                return step(run, index, run.plan.get(index), false);
            });
        });
    }

    /** «Веди к крепости» said to him down in the mine: to the player first, or he waits for him down there and the eye flies into the rock. */
    private static CompletableFuture<Integer> apartFirst(CompanionPlanRun run, int index, PlannedAction action, boolean retried, Port port) {
        if (!"walk_heading".equals(action.type()) || run.met || retried) return null;
        return port.apart().thenCompose(apart -> {
            run.met = true;
            if (apart) run.plan.add(index, new PlannedAction("come", 0, 1));
            return step(run, index, run.plan.get(index), false);
        });
    }

    /**
     * «Добудь X»: the chain of real steps is planned now, from the bag as it is after the steps before (CompanionObtain).
     * After each of its steps the chain is planned again (replan), so steps that became needless drop out and a shortage is dug up.
     */
    private static CompletableFuture<Integer> startObtain(CompanionPlanRun run, int index, PlannedAction action, Port port) {
        int number = index + 1;
        boolean first = run.obtain == null;
        boolean continuing = first && action.continuation() && run.lastObtain != null && run.lastObtain.item() != null
                && run.lastObtain.item().equals(action.item());
        // «Принеси N стрел» (obtain_item + give_items того же предмета): the bag he already has answers, as before;
        // «добудь ещё» without the hand-over counts only what it brings. The own-block fallback stays for direct orders.
        boolean givesLater = givesSameItemLater(run, index, action);
        boolean directOrder = first ? run.craftRequested == null && !run.obtainTotalPending && !port.wholeBagObtains() : run.obtainDirect;
        if (first) run.obtainDirect = directOrder;
        boolean requested = givesLater ? false
                : continuing ? !run.obtainTotal
                : first ? directOrder
                : !run.obtainTotal;
        boolean resumed = first && (action.interrupted() || continuing);
        return port.beginObtain(action, requested, resumed).thenCompose(newOnly -> {
            if (first) { run.obtainTotal = !newOnly; run.obtainTotalPending = false; run.obtainBag = null; }
            return port.expand(action, newOnly, directOrder, run.barren).thenCompose(expansion -> installExpansion(run, index, action, number, port, expansion));
        });
    }

    /** Puts the expanded chain in place of the obtain_item and starts its first step; a refusal or an already failed wood search gives the order up. */
    private static CompletableFuture<Integer> installExpansion(CompanionPlanRun run, int index, PlannedAction action, int number, Port port, Expansion expansion) {
        CompanionDiagnostics.event(port.trace(), "obtain_planned", "step", number, "action", action, "steps", expansion.steps(), "refusal", expansion.refusal());
        if (expansion.refusal() != null) {
            run.obtain = action; run.obtainEnd = index + 1;
            return giveUpObtain(run, index, expansion.refusal());
        }
        if (run.noTree != null && expansion.steps().stream().anyMatch(step -> "gather_wood".equals(step.type()) && run.noTreeFor(step))) {
            run.obtain = action; run.obtainEnd = index + 1;
            return giveUpObtain(run, index, run.noTree);
        }
        run.plan.remove(index);
        run.plan.addAll(index, expansion.steps());
        // The chain's own promise is what the world really gives (a portal frame's ten from one block above him is one):
        // the replan after each of its steps asks for that part only, so a shortage the world cannot fill is not asked
        // again and the order ends with the honest count.
        run.obtain = promisedObtain(action, expansion.steps());
        run.obtainEnd = index + expansion.steps().size();
        run.obtainSteps = 0;
        run.noGain = 0;
        run.noGainFailure = null;
        run.lastFailed = false;
        run.gathered.clear();
        run.barren.clear();

        return port.carried(action.item()).thenCompose(have -> {
            run.obtainBag = have;
            return step(run, index, run.plan.get(index), false);
        });
    }

    /** The obtain_item's own count as the chain's verify step promises it, or the order itself when the chain has no verify (all visible blocks). */
    private static PlannedAction promisedObtain(PlannedAction action, List<PlannedAction> steps) {
        boolean allVisible = "obtain_item".equals(action.type()) && action.count() == CompanionWork.ALL_VISIBLE;
        for (int at = steps.size() - 1; at >= 0 && !allVisible; at--) {
            PlannedAction step = steps.get(at);
            if ("verify_item".equals(step.type()))
                return new PlannedAction(action.type(), action.seconds(), step.count(), action.item(), action.slot(), action.location());
        }
        return action;
    }

    /**
     * A craft the bag cannot make first takes what it lacks from the chests; each step is asked once.
     * Asked once more after a take: the craft runs at the chest, where the bench counted on beside him may be out of reach.
     */
    private static CompletableFuture<Integer> craftSupply(CompanionPlanRun run, int index, PlannedAction action, boolean retried, Port port) {
        if (!"craft_item".equals(action.type()) || action.count() <= 0 || retried || run.obtain != null && index < run.obtainEnd
                || run.asked.merge(action, 1, Integer::sum) > MAX_SUPPLY_ASKS) return null;
        return port.craftTakes(action, handsForPlayer(run.plan, action.item())).thenCompose(takes -> {
            run.supply.addAll(takes);
            if (takes.isEmpty()) run.asked.put(action, MAX_SUPPLY_ASKS);
            run.plan.addAll(index, takes);
            return step(run, index, run.plan.get(index), false);
        });
    }

    /** Whether a later step of the plan hands this item over to the player. */
    private static boolean handsForPlayer(List<PlannedAction> plan, String item) {
        return plan.stream().anyMatch(step -> PlannedAction.FOR_PLAYER.equals(step.slot()) && item.equals(step.item()));
    }

    /** A step boundary of the plan itself: a cooked batch of another request that is near is collected now (CompanionServerPlanPort.checkpoint). */
    private static CompletableFuture<Integer> checkpointOrDispatch(CompanionPlanRun run, int index, PlannedAction action, boolean retried, Port port) {
        if (!checkpointOpen(run, index, action, retried)) return dispatch(run, index, action, retried);
        return port.checkpoint().exceptionally(error -> {
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            if (cause instanceof CancellationException) return false;
            throw error instanceof CompletionException wrapped ? wrapped : new CompletionException(error);
        }).thenCompose(yielded -> port.cancelled() ? step(run, index, action, retried) : dispatch(run, index, action, retried));
    }

    /**
     * No hand-over inside an obtain chain, on a retry, or where the step depends on a placement: a placed bench or furnace is used from
     * where it was made (craft_item walks to a bench only within 16 blocks), for the whole run of crafts or smelts after it, and
     * verify_item must count the bag as the plan left it.
     */
    private static boolean checkpointOpen(CompanionPlanRun run, int index, PlannedAction action, boolean retried) {
        return index > 0 && !retried && !(run.obtain != null && index < run.obtainEnd)
                && !"verify_item".equals(action.type()) && !usesPlacement(run.plan, index, action);
    }

    /** The step right after a place_block, or a craft or smelt that continues a run of them started by one. */
    private static boolean usesPlacement(List<PlannedAction> plan, int index, PlannedAction action) {
        if ("place_block".equals(plan.get(index - 1).type())) return true;
        if (!isBenchStep(action)) return false;
        int before = index - 1;
        while (before >= 0 && isBenchStep(plan.get(before))) before--;
        return before >= 0 && "place_block".equals(plan.get(before).type());
    }

    private static boolean isBenchStep(PlannedAction action) {
        return "craft_item".equals(action.type()) || "smelt_items".equals(action.type());
    }

    private static CompletableFuture<Integer> dispatch(CompanionPlanRun run, int index, PlannedAction action, boolean retried) {
        Port port = run.port;
        int number = index + 1;
        // Pillar descent, loot pickup and similar tails of the previous step end before the next order.
        boolean settle = CompanionPlanVerdict.isWork(action.type()) && (index > 0 || retried);
        // A hand-over turned away was put off till later («Закончу дело — посмотрю»): it waits for the end of that work, however long; a cancel ends it.
        int wait = retried && "give_items".equals(action.type()) ? Integer.MAX_VALUE : IDLE_WAIT_SECONDS;

        return (settle ? idle(port, action, wait) : port.state(action)).thenCompose(before -> {
            CompanionDiagnostics.event(port.trace(), "step_started", "step", number, "action", action, "attempt", retried ? 2 : 1);
            // A craft the plan hands to the player, the one inside its obtain_item chain too.
            PlannedAction sent = "craft_item".equals(action.type()) && handsForPlayer(run.plan, action.item())
                    ? new PlannedAction(action.type(), 0, action.count(), action.item(),
                            run.obtain != null && index < run.obtainEnd ? PlannedAction.FOR_PLAYER_MORE : PlannedAction.FOR_PLAYER)
                    : action;
            return port.run(sent).thenCompose(attempt -> after(run, index, action, retried, before, attempt));
        });
    }

    /** Judges the attempt of a step: a parked one is first collected, and only its final outcome is reported and decided on. */
    private static CompletableFuture<Integer> after(CompanionPlanRun run, int index, PlannedAction action, boolean retried, State before, Attempt attempt) {
        Port port = run.port;
        CompanionActionResult parked = attempt.result();
        if (parked.status() == Status.PARKED && parked.evidence() != null) port.own(parked.evidence().workId());

        return port.state(action).thenCompose(now -> {
            List<PlannedAction> later = run.plan.subList(index + 1, run.plan.size());
            Judged judged = decideAfterVerdict(run, action, retried, before, now, attempt, later);
            if (judged.verdict().decision() == Decision.PARK) return parkIfNeeded(run, index, action, retried, before, attempt);
            return reportStep(run, index, action, retried, before, attempt, now, judged, later);
        });
    }

    /** The verdict of the attempt with the two plan-wide exceptions (a «всё» smelt or an ore kind with nothing carried) and the chest supply. */
    private record Judged(Verdict verdict, boolean supplied) { }

    private static Judged decideAfterVerdict(CompanionPlanRun run, PlannedAction action, boolean retried, State before, State now, Attempt attempt, List<PlannedAction> later) {
        Port port = run.port;
        CompanionActionResult parked = attempt.result();
        Verdict judged = decide(action, attempt, before, now, later, retried, run.recoveries, port.cancelled());

        // «Сплавь всё железо и золото» with no iron carried: the gold is smelted all the same; refused only when none of them is.
        boolean noneOfThis = judged.decision() == Decision.STOP && parked.status() == Status.SHORTAGE && CompanionPlanVerdict.wholeSmelt(action)
                && ++run.absent < run.plan.stream().filter(CompanionPlanVerdict::wholeSmelt).count();
        // So with «всю руду»: a kind with no ore in sight or no room for it does not stop the others.
        boolean noneOfOre = judged.decision() == Decision.STOP && !"cancelled".equals(judged.reason())
                && CompanionOreReport.oneKindGaveNothing(action, attempt.result(), later, run.reports);
        // A take for a craft that brought too little does not stop it: the craft gets the rest or says what it lacks.
        // One turned away while he finishes something is tried again, as any step is.
        boolean supplied = "take_items".equals(action.type()) && run.supply.contains(action) && !"cancelled".equals(judged.reason())
                && !"companion_busy".equals(judged.reason());

        Verdict verdict = supplied ? new Verdict(Decision.CONTINUE, null, "chest_supply")
                : noneOfThis || noneOfOre ? new Verdict(Decision.CONTINUE, null, noneOfThis ? "none_carried" : "no_ore_of_this_kind") : judged;
        return new Judged(verdict, supplied);
    }

    /** A parked attempt runs its batch ahead when the next step does not need it, or waits for the batch and collects it. */
    private static CompletableFuture<Integer> parkIfNeeded(CompanionPlanRun run, int index, PlannedAction action, boolean retried, State before, Attempt attempt) {
        Port port = run.port;
        int number = index + 1;
        CompanionActionResult parked = attempt.result();
        PlannedAction next = index + 1 < run.plan.size() ? run.plan.get(index + 1) : null;
        boolean inChain = run.obtain != null && index < run.obtainEnd;

        // An obtain_item chain collects at once: the replan must see the bag with the product, or it orders the ore again.
        if (!inChain && port.parkable() && run.pending == null && parked.evidence() != null && CompanionPlanVerdict.runsAhead(next, parked.evidence().item())) {
            int slot = run.reports.size();
            run.reports.add(null);
            run.pending = new Pending(attempt, action, before, slot, index);
            CompanionDiagnostics.event(port.trace(), "run_ahead", "step", number, "parked", action, "next", next);
            return step(run, index + 1, next, false);
        }

        return collectLoop(run, attempt, 0).thenCompose(collected -> {
            // Cancelled while it waited at the furnace: the smelt is loaded, the rest collects it instead of smelting again.
            if (collected.result().status() == Status.CANCELLED) CompanionPlanRest.keepRest(run, index + 1, run.settling, action);
            return after(run, index, action, retried, before, collected);
        });
    }

    /** Logs the outcome and applies the consequences of the decision made after the verdict. */
    private static CompletableFuture<Integer> reportStep(CompanionPlanRun run, int index, PlannedAction action, boolean retried, State before,
                                                         Attempt attempt, State now, Judged judged, List<PlannedAction> later) {
        Port port = run.port;
        int number = index + 1;
        CompanionActionResult result = attempt.result();
        Verdict verdict = judged.verdict();
        if ("companion_busy".equals(verdict.reason())) port.waitsBusy(action.type());
        run.rememberHelp(result.message());
        boolean inObtain = run.obtain != null && index < run.obtainEnd;
        if (inObtain) run.obtainSteps++;
        List<PlannedAction> layout = inObtain ? List.copyOf(run.plan.subList(index, Math.min(run.obtainEnd, run.plan.size()))) : List.of();

        CompanionDiagnostics.event(port.trace(), "step_result", "step", number, "action", action, "success", result.success(),
                "continuePlan", verdict.decision() == Decision.CONTINUE, "decision", verdict.decision(), "reason", verdict.reason(),
                "status", result.status(), "message", result.message(), "progressBefore", before.progress(), "progressAfter", now.progress(),
                "completionCheck", CompanionPlanVerdict.MODES.contains(action.type()) ? "mode_acknowledgement_only" : "engine_result");

        var craft = craftShortageFollowUp(run, index, action, number, attempt, inObtain);
        if (craft != null) return craft;
        var shortage = shortageFollowUp(run, index, action, number, attempt, inObtain);
        if (shortage != null) return shortage;
        var trouble = obtainFailureFollowUp(run, index, action, attempt, verdict, inObtain, layout);
        if (trouble != null) return trouble;

        return switch (verdict.decision()) {
            case CONTINUE -> handleContinue(run, index, action, attempt, result, verdict, judged.supplied(), inObtain, layout);
            case RETRY -> handleRetry(run, index, action, verdict);
            case STOP -> handleStop(run, index, action, attempt, verdict);
            case PARK -> throw new IllegalStateException("A parked attempt is collected before it is judged.");
        };
    }

    /** A craft refused at once for lack of materials becomes «get it»: "craft N" is N new ones, "get" counts all in the bag. */
    private static CompletableFuture<Integer> craftShortageFollowUp(CompanionPlanRun run, int index, PlannedAction action, int number, Attempt attempt, boolean inObtain) {
        CompanionActionResult result = attempt.result();
        if (inObtain || attempt.started() || result.status() != Status.SHORTAGE || !"craft_item".equals(action.type())) return null;

        return run.port.carried(action.item()).thenCompose(have -> {
            PlannedAction obtain = new PlannedAction("obtain_item", 0, have + action.count(), action.item());
            CompanionDiagnostics.event(run.port.trace(), "craft_to_obtain", "step", number, "action", action, "obtain", obtain);
            run.plan.set(index, obtain);
            run.craftRequested = action.item();
            run.craftCount = action.count();
            return step(run, index, obtain, false);
        });
    }

    /**
     * A portal short of obsidian or of a flint and steel gets it first and is built after. The step names what it was short of,
     * so an obtain_item given up drops it too; each thing is got once for each count: the same shortage again stops the plan,
     * a larger one (another frame, the player walked off meanwhile) is got once more.
     */
    private static CompletableFuture<Integer> shortageFollowUp(CompanionPlanRun run, int index, PlannedAction action, int number, Attempt attempt, boolean inObtain) {
        CompanionActionResult result = attempt.result();
        if (inObtain || attempt.started() || result.status() != Status.SHORTAGE) return null;
        // A cobble generator short of water fills his empty bucket the same way (CompanionCobbleGen), a golem gets its blocks and head (CompanionGolem),
        // fishing its rod (CompanionFishing).
        if (!("build_portal".equals(action.type()) || "build_cobble_gen".equals(action.type())
                || "build_golem".equals(action.type()) || "fish".equals(action.type()))) return null;

        var short_ = result.evidence();
        if (short_ == null || !run.gotForPortal.add(short_.item() + " " + short_.count())) return null;
        PlannedAction obtain = new PlannedAction("obtain_item", 0, short_.count(), short_.item());
        CompanionDiagnostics.event(run.port.trace(), "portal_to_obtain", "step", number, "action", action, "obtain", obtain);

        // «Новый» or «здесь» said stays, a golem's kind and the fish asked for; else the step names what it lacked, so an obtain_item given up drops it.
        boolean namesStep = "new".equals(action.item()) || "here".equals(action.item()) || "light".equals(action.item())
                || "build_golem".equals(action.type()) || "fish".equals(action.type());
        String kept = namesStep ? action.item() : short_.item();
        PlannedAction built = new PlannedAction(action.type(), 0, action.count(), kept);
        run.plan.set(index, built);
        run.builtAfter = built;
        run.builtFor = short_.item();

        // Fishing without a rod: the shortage's own line is the answer if the rod cannot be got either.
        run.builtBecause = "fish".equals(action.type()) ? result.message() : null;
        run.plan.add(index, obtain);
        run.obtainTotalPending = true;
        return step(run, index, obtain, false);
    }

    /** The blocked, treeless and failed steps of an obtain chain: each gives a part up or plans the chain around it. */
    private static CompletableFuture<Integer> obtainFailureFollowUp(CompanionPlanRun run, int index, PlannedAction action, Attempt attempt, Verdict verdict, boolean inObtain, List<PlannedAction> layout) {
        CompanionActionResult result = attempt.result();
        // A blocked step of an obtain chain gives up only this part; the rest of the plan goes on.
        if (inObtain && "blocked".equals(verdict.reason())) return giveUpObtain(run, index, result.message());

        if (inObtain && "gather_wood".equals(action.type()) && result.status() == Status.NO_TREE) {
            run.noTree = result.message();
            var kind = CompanionWoodKind.of(action.item());
            if (kind == null) run.noTreeAny = true; else run.noTreeKinds.add(kind);
            // The wood stood in for what had just failed (charcoal for coal none was found of): both are said, not the tree alone.
            return giveUpObtain(run, index, run.lastFailed ? run.lastMessage + " " + result.message() : result.message());
        }

        // No tree to be had is the end of the chain: its replan would ask the same search again (a mine's own pickaxe for the
        // ore, its sticks for the craft), and the goal blocks on that reason at once.
        if (inObtain && !result.success() && result.message() != null && result.message().contains(NO_TREE))
            return giveUpObtain(run, index, result.message());

        // A step of an obtain chain that did not succeed is planned around, even a partial gather the plan would go on after:
        // the stop comes only if the new plan is the same as before the step (nothing was gained).
        if (inObtain && !result.success() && verdict.decision() != Decision.RETRY && !"cancelled".equals(verdict.reason())) {
            // A leaf order that brought part of its count keeps that line: when the replan gives it up, the player hears what
            // the errand did gather with the count he asked for, not only why it stopped («Собрал 6 из 16 — больше рядом нет»).
            if (run.obtain != null && CompanionLeaves.isFamily(run.obtain.item()) && result.message().contains(" из "))
                run.gathered.add(result.message());
            run.replan = true;
            run.before = layout;
            run.lastFailed = true;
            run.lastMessage = result.message();
            return step(run, index + 1, null, false);
        }
        return null;
    }

    private static CompletableFuture<Integer> handleContinue(CompanionPlanRun run, int index, PlannedAction action, Attempt attempt, CompanionActionResult result,
                                                             Verdict verdict, boolean supplied, boolean inObtain, List<PlannedAction> layout) {
        Port port = run.port;
        run.failed |= (attempt.goesOn() || CompanionStepReport.NEXT_TAKE.equals(verdict.reason())) && !result.success();
        run.cameShort = CompanionPlanVerdict.PARTIAL_GIVEN.equals(verdict.reason()) ? result.message() : null;
        run.reports.add(supplied ? result.success() ? CompanionCraftStock.took(action) : null
                : run.cameShort == null ? CompanionStepReport.goneOn(action, verdict.reason(), result.message())
                : CompanionShortOrder.CAME_SHORT + result.message());

        if (inObtain) {
            if (index + 1 < run.obtainEnd) {
                // «Все такие блоки» gathers every member of the kind it counted, with no mid-chain replan that would lose the rest.
                boolean allVisible = "obtain_item".equals(run.obtain.type()) && run.obtain.count() == CompanionWork.ALL_VISIBLE;
                if (!allVisible) {
                    run.replan = true;
                    run.before = layout;
                    run.lastFailed = false;
                    run.lastMessage = result.message();
                }
            } else {
                PlannedAction finished = run.obtain;
                PlannedAction next = index + 1 < run.plan.size() ? run.plan.get(index + 1) : null;
                boolean split = finished != null && next != null && "obtain_item".equals(next.type())
                        && next.continuation() && finished.item() != null && finished.item().equals(next.item());
                run.obtain = null;
                run.gathered.clear();
                run.craftRequested = null;
                run.lastObtain = split ? finished : null;
                if (!split && finished != null) port.endObtain(finished.item());
            }
        }

        run.partial |= run.cameShort != null
                || "partial_gather_feeds_craft".equals(verdict.reason()) && "hunt_animals".equals(action.type()) && !CompanionGame.foodRun(action.item());
        return step(run, index + 1, index + 1 < run.plan.size() ? run.plan.get(index + 1) : null, false);
    }

    private static CompletableFuture<Integer> handleRetry(CompanionPlanRun run, int index, PlannedAction action, Verdict verdict) {
        run.recoveries++;
        if (run.supply.contains(action)) run.supply.add(verdict.retry());
        run.reports.add("Повтор шага: " + CompanionPlanVerdict.retryNote(verdict));
        return step(run, index, verdict.retry(), true);
    }

    private static CompletableFuture<Integer> handleStop(CompanionPlanRun run, int index, PlannedAction action, Attempt attempt, Verdict verdict) {
        Port port = run.port;
        CompanionActionResult result = attempt.result();
        boolean cancelledStop = "cancelled".equals(verdict.reason());
        // A smelt the cancel found loaded is collected by the rest, not smelted again.
        boolean loaded = result.status() == Status.PARKED && result.evidence() != null;
        // A step the server confirmed is not repeated by «продолжай»; a mode is not done by its acknowledgement, «стой» ended it.
        boolean done = result.status() == Status.SUCCESS && !CompanionPlanVerdict.MODES.contains(action.type());
        if (cancelledStop) {
            long batch = loaded ? result.evidence().workId() : run.pending == null ? 0 : CompanionPlanRun.batchOf(run.pending.parked());
            CompanionPlanRest.keepRest(run, loaded || done ? index + 1 : index, batch);
        }

        // A failed step that ran ahead must not drop the batch: it is collected first and the stop line stays the last one.
        CompletableFuture<Boolean> settled = run.pending != null && !cancelledStop && !port.cancelled()
                ? settle(run, true) : CompletableFuture.completedFuture(true);
        return settled.thenCompose(unused -> cancelledStop ? CompletableFuture.completedFuture(result.message())
                : CompanionCraftStock.withLack(port, action, result.message())).thenApply(why -> {
            // Stopped by something else than the plan's own cancel: nobody collects the batch for this report, so it names it.
            if (run.pending != null && cancelledStop && !port.cancelled()) CompanionPlanRest.leftInFurnace(run);
            run.cancelled |= cancelledStop;
            run.failed = true;
            run.reports.add("План остановлен: " + why);
            return index + 1;
        });
    }

    /** Whether a later step of this plan hands over this very item: «принеси» counts the bag it already has, whatever the split. */
    private static boolean givesSameItemLater(CompanionPlanRun run, int index, PlannedAction obtain) {
        if (obtain.item() == null) return false;
        for (int at = index + 1; at < run.plan.size(); at++) {
            PlannedAction step = run.plan.get(at);
            if (!"give_items".equals(step.type())) continue;
            if (obtain.item().equals(step.item())) return true;
            // «принеси 10 брёвен» asks for oak_log and hands over the kind «logs»: any log in the bag counts, as the hand-over would take it.
            if ("logs".equals(step.item()) && isALog(obtain.item())) return true;
        }
        return false;
    }

    private static boolean isALog(String id) {
        var key = ResourceLocation.tryParse(id == null ? "" : id);
        var item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
        return item != null && new ItemStack(item).is(ItemTags.LOGS);
    }

    private static boolean settleFirst(CompanionPlanRun run, int index, PlannedAction action) {
        if (run.pending == null || run.port.cancelled()) return false;
        if (index >= run.plan.size() && !run.replan) return true;
        return action == null || !CompanionPlanVerdict.runsAhead(action, run.pending.parked().result().evidence().item());
    }

    /**
     * Waits for the batch parked by an earlier step, collects it and writes that step's report into the slot reserved for it.
     * Completes with false when the collection stopped the plan; {@code planStopped} keeps the stop line to the one the caller adds.
     */
    private static CompletableFuture<Boolean> settle(CompanionPlanRun run, boolean planStopped) {
        Pending pending = run.pending;
        run.pending = null;
        run.settlingStep = pending.action();
        Port port = run.port;
        return collectLoop(run, pending.parked(), 0).thenCompose(collected -> port.state(pending.action()).thenApply(now -> {
            CompanionActionResult result = collected.result();
            Verdict verdict = decide(pending.action(), collected, pending.before(), now, List.of(), false, run.recoveries, port.cancelled());
            boolean goesOn = verdict.decision() == Decision.CONTINUE;
            CompanionDiagnostics.event(port.trace(), "step_result", "step", pending.index() + 1, "action", pending.action(), "success", result.success(),
                    "continuePlan", goesOn, "decision", verdict.decision(), "reason", verdict.reason(), "status", result.status(),
                    "message", result.message(), "progressBefore", pending.before().progress(), "progressAfter", now.progress(), "completionCheck", "engine_result");
            run.reports.set(pending.slot(), goesOn || planStopped ? result.message() : "План остановлен: " + result.message());
            run.failed |= !goesOn;
            if (!goesOn && "cancelled".equals(verdict.reason())) run.cancelled = true;
            return goesOn;
        }));
    }

    /**
     * Hands the parked batch to the queue and collects it when it is ready. A collection that parks again (the next kind of a
     * mixed smelt) is collected in turn; the batch stays with the task whenever the collection fails.
     */
    private static CompletableFuture<Attempt> collectLoop(CompanionPlanRun run, Attempt parked, int reparks) {
        Port port = run.port;
        long batch = CompanionPlanRun.batchOf(parked);
        run.settling = batch;
        if (reparks >= MAX_REPARKS || batch <= 0)
            return CompletableFuture.completedFuture(new Attempt(CompanionActionResult.failed("Не удалось забрать плавку из печи."), true));

        PlannedAction collect = new PlannedAction("collect_smelt", 0, 1, String.valueOf(batch));
        return port.park(batch).thenCompose(unused -> idle(port, collect, IDLE_WAIT_SECONDS))
                .thenCompose(unused -> port.run(collect))
                .thenCompose(attempt -> attempt.started() ? CompletableFuture.completedFuture(attempt)
                        : idle(port, collect, IDLE_WAIT_SECONDS).thenCompose(unused -> port.run(collect)))
                .thenCompose(attempt -> {
                    // started is true even for a refusal, or the whole smelt_items step would be repeated as «companion busy».
                    if (!attempt.started()) return CompletableFuture.completedFuture(new Attempt(attempt.result(), true));
                    // A cancelled collection stays with the task: its end releases the batch and names the furnaces.
                    if (attempt.result().status() == Status.CANCELLED) return CompletableFuture.completedFuture(new Attempt(attempt.result(), true));
                    port.collected(batch);
                    if (attempt.result().status() != Status.PARKED) return CompletableFuture.completedFuture(new Attempt(attempt.result(), true));
                    if (attempt.result().evidence() != null) port.own(attempt.result().evidence().workId());
                    return collectLoop(run, attempt, reparks + 1);
                })
                .exceptionally(error -> {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                    if (cause instanceof CancellationException) return new Attempt(CompanionActionResult.cancelled("План отменён."), true);
                    throw error instanceof CompletionException wrapped ? wrapped : new CompletionException(error);
                });
    }

    /** Plans the running obtain_item again from the bag as it is now and puts the new steps in place of the unfinished ones. */
    private static CompletableFuture<Integer> replan(CompanionPlanRun run, int index) {
        Port port = run.port;
        run.replan = false;
        List<PlannedAction> before = run.before;
        boolean failed = run.lastFailed;
        String message = run.lastMessage;
        run.rememberHelp(message);
        run.before = null;
        PlannedAction obtain = run.obtain;
        String item = obtain.item();
        boolean directOrder = run.obtainDirect;
        return port.expand(obtain, !run.obtainTotal, directOrder, run.barren).thenCompose(expansion -> port.carried(item).thenCompose(have -> {
            CompanionDiagnostics.event(port.trace(), "obtain_replanned", "step", index + 1, "action", obtain, "steps", expansion.steps(),
                    "refusal", expansion.refusal());
            if (expansion.refusal() != null) return giveUpObtain(run, index, expansion.refusal());

            // The same steps as before the one that just ran and nothing more in the bag: it gained nothing, success or not. One such step
            // may be chance (a cow that dropped no leather); the same twice in a row is given up, with the failure's own message or, if
            // both succeeded, a reason of ours. A bag that grew is progress even when the next step asks the same 24 again.
            boolean gained = run.obtainBag != null && have > run.obtainBag;
            run.obtainBag = have;
            if (before != null && before.equals(expansion.steps()) && !gained) {
                if (failed) run.noGainFailure = message;
                if (++run.noGain >= NO_GAIN_LIMIT) {
                    // An ore this chain looked for in vain: before it is given up, what he makes another way (charcoal for coal) is made that way.
                    if ("mine_ore".equals(before.getFirst().type()) && run.barren.add(before.getFirst().item())) {
                        run.before = before;
                        return replan(run, index);
                    }
                    return giveUpObtain(run, index, run.noGainFailure != null ? run.noGainFailure : "Два раза подряд ничего не прибавилось.");
                }
            } else {
                run.noGain = 0;
                run.noGainFailure = null;
            }
            if (run.obtainSteps >= MAX_OBTAIN_STEPS)
                return giveUpObtain(run, index, failed ? message : "слишком много шагов ради одного предмета.");

            run.plan.subList(Math.min(index, run.plan.size()), Math.min(run.obtainEnd, run.plan.size())).clear();
            run.plan.addAll(index, expansion.steps());
            run.obtainEnd = index + expansion.steps().size();
            return step(run, index, run.plan.get(index), false);
        }));
    }

    /**
     * The running obtain_item is given up: its unfinished steps, the later steps of the plan that name the same item and the later
     * dig_for_diamonds steps are dropped (reported as not done), the rest of the plan goes on. With nothing left to run it is the old whole-plan stop.
     */
    private static CompletableFuture<Integer> giveUpObtain(CompanionPlanRun run, int index, String reason) {
        // A craft that became this obtain says what it lacks: the order planned afresh on the bag as it is now, counted only if what a fresh chain
        // brings makes it (the chain may have brought logs of another kind since the craft was refused).
        if (run.craftRequested != null && run.obtain != null && !run.port.cancelled()) {
            String requested = run.craftRequested;
            int count = run.craftCount;
            run.craftRequested = null;
            // The words only add to the reason: a failed lookup (the player gone, a timeout) gives the plain reason, not a failed plan.
            return run.port.expand(run.obtain).thenCompose(fresh -> CompanionCraftStock.several(run.port, requested, count, fresh.steps(),
                            () -> run.port.craftLack(requested, count, fresh.steps()).thenCompose(lack -> lack == null
                                    ? CompletableFuture.completedFuture((String) null)
                                    : run.port.carried(BuiltInRegistries.ITEM.getKey(lack.item()).toString())
                                            .thenApply(have -> CompanionPlanHaul.lackLine(lack, fresh.steps(), have)))))
                    .handle((line, failure) -> failure == null ? line : null)
                    .thenCompose(line -> giveUpObtain(run, index, line == null ? reason : line + " " + reason));
        }

        PlannedAction obtain = run.obtain;
        run.lastObtain = null;
        if (obtain != null) run.port.endObtain(obtain.item());

        // A fish order short of its rod speaks the shortage itself, whatever kept the rod from being made. Read before builtAfter is cleared below.
        boolean rodShortage = obtain != null && run.builtBecause != null && run.builtAfter != null && "fish".equals(run.builtAfter.type())
                && obtain.item() != null && obtain.item().equals(run.builtFor);
        run.obtain = null;
        int from = Math.min(index, run.plan.size());
        run.plan.subList(from, Math.min(run.obtainEnd, run.plan.size())).clear();

        // A cobble generator whose water could not be fetched goes on with the ice of his bag, if any ("ice": CompanionCobbleGen).
        if (run.builtAfter != null && "build_cobble_gen".equals(run.builtAfter.type()) && obtain.item() != null && obtain.item().equals(run.builtFor)) {
            int at = run.plan.subList(from, run.plan.size()).indexOf(run.builtAfter);
            if (at >= 0) run.plan.set(from + at, new PlannedAction("build_cobble_gen", 0, 1, "ice"));
            run.builtAfter = null;
        }

        List<PlannedAction> same = new ArrayList<>();
        for (int i = run.plan.size() - 1; i >= from; i--)
            // A mine step after a part of the kit that could not be got is not begun: the goal decides with the bag as it is.
            if (obtain.item() != null && obtain.item().equals(run.plan.get(i).item()) || "dig_for_diamonds".equals(run.plan.get(i).type()))
                same.addFirst(run.plan.remove(i));
        // The portal waiting for what this obtain was to get goes too, whatever its own item says (CompanionPortalBuild).
        if (run.builtAfter != null && !run.builtAfter.item().equals(run.builtFor) && obtain.item() != null && obtain.item().equals(run.builtFor)) {
            int at = run.plan.subList(from, run.plan.size()).indexOf(run.builtAfter);
            if (at >= 0) same.add(run.plan.remove(from + at));
            run.builtAfter = null;
        }

        boolean earlier = !run.dropped.isEmpty();
        run.dropped.add(obtain);
        run.dropped.addAll(same);

        // What the errand did bring before it was given up, said before the reason: the count of the order is never lost.
        run.reports.addAll(run.gathered);
        run.gathered.clear();
        // A leaf order's shears step is its obtain's bookkeeping: with the obtain given up there is nothing to wear them for,
        // and their own line would speak over the chain's reason (the equip of another order's product stays).
        if (CompanionLeaves.isFamily(obtain.item()) && from < run.plan.size()
                && "equip_item".equals(run.plan.get(from).type()) && "minecraft:shears".equals(run.plan.get(from).item()))
            run.plan.remove(from);

        boolean goesOn = from < run.plan.size();
        String name = obtain.item() == null ? "" : "«" + CompanionDialogue.itemName(obtain.item()) + "»: ";
        // A fish order short of its rod speaks the shortage itself, whatever kept the rod from being made.
        String why = rodShortage ? run.builtBecause : reason;
        if (!run.helpWarning.isEmpty() && (why == null || !why.contains(run.helpWarning)))
            why = (why == null || why.isBlank() ? "" : why + " ") + run.helpWarning;
        // The last part of a plan that gave parts up before is named too (the stop line follows with the same reason, said once by CompanionDialogue).
        if (!goesOn && earlier) run.reports.add(CompanionDialogue.PARTIAL_PREFIX + name + why);
        run.failed = true;
        run.port.gaveUpPart();
        run.reports.add((goesOn ? CompanionDialogue.PARTIAL_PREFIX + name : "План остановлен: ") + why);
        return step(run, from, goesOn ? run.plan.get(from) : null, false);
    }

    private static CompletableFuture<State> idle(Port port, PlannedAction action, int seconds) {
        return port.state(action).thenCompose(state -> !state.busy() || seconds <= 0 || port.cancelled()
                ? CompletableFuture.completedFuture(state)
                : port.pause(1).thenCompose(unused -> idle(port, action, seconds - 1)));
    }

    /** What the chain's steps bring to the bag, as the port's craft lack reads it (CompanionPlanHaul). */
    static List<ItemStack> haul(List<PlannedAction> steps, Item lacked) { return CompanionPlanHaul.haul(steps, lacked); }
}
