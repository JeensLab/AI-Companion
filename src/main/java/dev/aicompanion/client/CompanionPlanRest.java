package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;

/** What a cancel leaves of a plan: the running step, the batch still in the furnace and the steps from where it stopped. */
final class CompanionPlanRest {
    /** A plan of several steps: fewer than this leaves nothing to put aside. */
    private static final int SEVERAL_STEPS = 2;

    private CompanionPlanRest() { }

    /**
     * What a cancel leaves of a plan of several steps, once (the first cancel point that sees it wins): the steps from {@code from} on; an
     * obtain_item still running is put back whole, planned again from the bag on resume; a smelt still in the furnace ({@code batch}) is
     * collected first, by its batch number, which the companion turns into its product or drops when it is gone. A «всё» smelt is kept
     * also as the only step: cut with nothing in the furnaces it has no batch, and the bag holds the rest. With a batch, the companion
     * keeps no rest of it (CompanionEntity.deferPlan).
     * {@code smelt}: the step that loaded that batch, or was collecting it.
     */
    static void keepRest(CompanionPlanRun run, int from, long batch, PlannedAction smelt) {
        boolean everything = from < run.plan.size() && CompanionPlanVerdict.wholeSmelt(run.plan.get(from));
        if (run.rest != null || run.plan.size() < SEVERAL_STEPS && run.obtain == null && !run.fromRest && !everything) return;
        List<PlannedAction> rest = new ArrayList<>();
        if (batch > 0) rest.add(collectLater(batch, smelt));
        int start = Math.min(from, run.plan.size());
        if (run.obtain != null && start < run.obtainEnd) {
            rest.add(run.obtain.asInterrupted());
            start = Math.min(run.obtainEnd, run.plan.size());
        }
        List<PlannedAction> tail = new ArrayList<>(run.plan.subList(start, run.plan.size()));
        // The takes for a craft are asked anew by «продолжай», from the bag as it is then: kept, they would take twice.
        tail.removeIf(step -> "take_items".equals(step.type()) && run.supply.contains(step));
        // The interrupted step as it ran: a retry asks only for what is left of it.
        if (run.runningAt == start && !tail.isEmpty() && run.running.type().equals(tail.getFirst().type()))
            tail.set(0, CompanionMoveCommands.kept(run.running));
        // A split order between two of its cumulative steps: the next step keeps the one baseline it started with.
        if (run.obtain == null && run.lastObtain != null && !tail.isEmpty()) {
            PlannedAction next = tail.getFirst();
            if ("obtain_item".equals(next.type()) && next.continuation()
                    && run.lastObtain.item() != null && run.lastObtain.item().equals(next.item())) tail.set(0, next.asInterrupted());
        }
        rest.addAll(tail);
        run.rest = List.copyOf(rest);
    }

    /**
     * The collect step of a smelt still out. A «всё» one says so (its count, its raw material in the slot): the batch may be gone by
     * «продолжай», with a further round not parked yet, and what is left in the bag is then smelt anew (CompanionParkedOrder).
     */
    private static PlannedAction collectLater(long batch, PlannedAction smelt) {
        boolean all = smelt.count() == PlannedAction.WHOLE_STOCK
                && ("smelt_items".equals(smelt.type()) || "collect_smelt".equals(smelt.type()));
        String raw = !all ? "auto" : "smelt_items".equals(smelt.type()) ? smelt.item() : smelt.slot();
        return new PlannedAction("collect_smelt", 0, all ? PlannedAction.WHOLE_STOCK : 1, String.valueOf(batch), raw);
    }

    /** At the end of a step: the batch is of the smelt that ran ahead, or of this very step. */
    static void keepRest(CompanionPlanRun run, int from, long batch) {
        PlannedAction smelt = run.pending != null && CompanionPlanRun.batchOf(run.pending.parked()) == batch
                ? run.pending.action() : run.running;
        keepRest(run, from, batch, smelt);
    }

    /** The batch was left cooking: names it in the reserved report slot instead of dropping it. */
    static void leftInFurnace(CompanionPlanRun run) {
        CompanionPlanRun.Pending pending = run.pending;
        run.pending = null;
        String placed = pending.parked().result().message();
        int cut = placed.indexOf(". ");
        run.reports.set(pending.slot(), (cut < 0 ? placed : placed.substring(0, cut + 1)) + " Продукт остался в печи.");
    }
}
