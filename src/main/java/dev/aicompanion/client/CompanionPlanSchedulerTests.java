package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The pauses of a plan belong to the scheduler of one server and are woken by its ticks. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanSchedulerTests {
    private static final int SHORT_PAUSE_SECONDS = 1;
    private static final int LONG_PAUSE_SECONDS = 2;
    /** The tick check happens after the first pause is due and before the second one is. */
    private static final int WAKE_MARGIN_TICKS = 5;
    private static final int CHECK_AFTER_SHORT_TICKS = SHORT_PAUSE_SECONDS * CompanionPlanScheduler.TICKS_PER_SECOND + WAKE_MARGIN_TICKS;
    private static final int CHECK_AFTER_LONG_TICKS = CompanionPlanScheduler.TICKS_PER_SECOND;

    @GameTest(template = "empty")
    public static void theSchedulerWakesItsServersPausesOnTime(GameTestHelper h) {
        var scheduler = CompanionPlanScheduler.forServer(h.getLevel().getServer());
        h.assertTrue(scheduler == CompanionPlanScheduler.forServer(h.getLevel().getServer()), "One server keeps one scheduler");
        var one = scheduler.pause(SHORT_PAUSE_SECONDS);
        var two = scheduler.pause(LONG_PAUSE_SECONDS);
        h.assertTrue(!one.isDone() && !two.isDone(), "A pause finished before its ticks");
        h.runAfterDelay(CHECK_AFTER_SHORT_TICKS, () -> {
            h.assertTrue(one.isDone() && !one.isCompletedExceptionally(), "A one-second pause was not woken by its server's ticks");
            h.assertTrue(!two.isDone(), "A longer pause was woken early");
            h.runAfterDelay(CHECK_AFTER_LONG_TICKS, () -> {
                h.assertTrue(two.isDone() && !two.isCompletedExceptionally(), "The longer pause was not woken");
                h.succeed();
            });
        });
    }
}
