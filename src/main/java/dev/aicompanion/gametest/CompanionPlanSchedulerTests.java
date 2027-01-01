package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanScheduler;
import net.minecraft.SharedConstants;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.CompletableFuture;

/** The pauses of a plan belong to their scheduler: its server's ticks wake them, and stopping it releases or refuses them. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanSchedulerTests {
    private static final int SHORT_PAUSE_SECONDS = 1;
    private static final int LONG_PAUSE_SECONDS = 2;
    /** The tick check happens after the first pause is due and before the second one is. */
    private static final int WAKE_MARGIN_TICKS = 5;
    private static final int CHECK_AFTER_SHORT_TICKS = SHORT_PAUSE_SECONDS * SharedConstants.TICKS_PER_SECOND + WAKE_MARGIN_TICKS;
    private static final int CHECK_AFTER_LONG_TICKS = SharedConstants.TICKS_PER_SECOND;

    private CompanionPlanSchedulerTests() { }

    @GameTest(template = "empty")
    public static void theSchedulerWakesItsServersPausesOnTime(GameTestHelper h) {
        var scheduler = new CompanionPlanScheduler(h.getLevel().getServer());
        var one = scheduler.pause(SHORT_PAUSE_SECONDS);
        var two = scheduler.pause(LONG_PAUSE_SECONDS);
        h.assertTrue(!one.isDone() && !two.isDone(), "A pause finished before its ticks");
        h.runAfterDelay(CHECK_AFTER_SHORT_TICKS, () -> {
            h.assertTrue(one.isDone() && !one.isCompletedExceptionally(), "A one-second pause was not woken by its server's ticks");
            h.assertTrue(!two.isDone(), "A longer pause was woken early");
            h.runAfterDelay(CHECK_AFTER_LONG_TICKS, () -> {
                h.assertTrue(two.isDone() && !two.isCompletedExceptionally(), "The longer pause was not woken");
                scheduler.stop();
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty")
    public static void stopFailsPendingPausesAndRefusesNewOnes(GameTestHelper h) {
        var scheduler = new CompanionPlanScheduler(h.getLevel().getServer());
        var pending = scheduler.pause(LONG_PAUSE_SECONDS);
        scheduler.stop();
        h.assertTrue(pending.isCompletedExceptionally(), "A pending pause survived the scheduler's stop");
        h.assertTrue(failure(pending).equals(CompanionPlanScheduler.WORLD_CLOSED_MESSAGE), "A pending pause failed with another reason: " + failure(pending));
        var afterStop = scheduler.pause(SHORT_PAUSE_SECONDS);
        h.assertTrue(afterStop.isCompletedExceptionally(), "A stopped scheduler accepted a new pause");
        h.assertTrue(failure(afterStop).equals(CompanionPlanScheduler.WORLD_CLOSED_MESSAGE), "A new pause failed with another reason: " + failure(afterStop));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stopOfOneSchedulerLeavesAnotherSchedulersPausesAlone(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var first = new CompanionPlanScheduler(server);
        var second = new CompanionPlanScheduler(server);
        var firstPause = first.pause(SHORT_PAUSE_SECONDS);
        var secondPause = second.pause(SHORT_PAUSE_SECONDS);
        first.stop();
        h.assertTrue(firstPause.isCompletedExceptionally(), "The stopped scheduler's pause did not fail");
        h.assertTrue(!secondPause.isDone(), "Stopping one scheduler failed another scheduler's pause");
        h.runAfterDelay(CHECK_AFTER_SHORT_TICKS, () -> {
            h.assertTrue(secondPause.isDone() && !secondPause.isCompletedExceptionally(), "The other scheduler's pause was not woken by its ticks");
            second.stop();
            h.succeed();
        });
    }

    private static String failure(CompletableFuture<Void> pause) {
        Throwable error = pause.handle((unused, thrown) -> thrown).join();
        return error == null ? "" : String.valueOf(error.getMessage());
    }
}
