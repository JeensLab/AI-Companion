package dev.aicompanion.entity;

import java.util.EnumSet;
import java.util.Set;

/** The shared start state of an order and the job sets the work loop and the finish read. */
final class CompanionWorkStart {
    /** Jobs that go on while a drop still flies to him instead of waiting for the pickup first. */
    private static final Set<CompanionWork.Job> WORKING_PAST_LOOT = EnumSet.of(CompanionWork.Job.BLOCK, CompanionWork.Job.COME,
            CompanionWork.Job.COURSE, CompanionWork.Job.GUIDE, CompanionWork.Job.CAVE_EXIT, CompanionWork.Job.ROW,
            CompanionWork.Job.HUNT, CompanionWork.Job.PICK_UP, CompanionWork.Job.PLACE, CompanionWork.Job.ORE);
    /** Jobs whose travel has its own end and reports: the field bench is not packed before. */
    private static final Set<CompanionWork.Job> NO_BENCH_PACK = EnumSet.of(CompanionWork.Job.SORT, CompanionWork.Job.COME,
            CompanionWork.Job.COURSE, CompanionWork.Job.HUNT, CompanionWork.Job.PLACE, CompanionWork.Job.HORSE);

    private CompanionWorkStart() { }

    /** What a started order may change about its own words: the item, the count and the note the player is told. */
    static final class Run {
        String item;
        int count;
        String note = "";

        Run(String item, int count) {
            this.item = item;
            this.count = count;
        }
    }

    static boolean worksPastPendingLoot(CompanionWork work) { return WORKING_PAST_LOOT.contains(work.job); }

    static boolean isTerrainOrder(CompanionWork work) {
        return work.job == CompanionWork.Job.SURVEY || work.job == CompanionWork.Job.GUIDE
                || work.job == CompanionWork.Job.CAVE_EXIT || work.job == CompanionWork.Job.ROW;
    }

    static boolean isPackPhase(CompanionWork work) { return work.phase == CompanionWork.Phase.PACK; }

    /** Whether the travelling bench is to be picked up before the result is reported. */
    static boolean packsBenchBeforeFinish(CompanionWork work, boolean sleeping, boolean terrainOrder, boolean waitingForHabitat) {
        return work.sample == null && !sleeping && !terrainOrder && !waitingForHabitat && !isPackPhase(work)
                && work.job != null && !NO_BENCH_PACK.contains(work.job);
    }
}
