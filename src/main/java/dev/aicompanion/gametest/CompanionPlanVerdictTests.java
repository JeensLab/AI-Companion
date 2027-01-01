package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.Decision;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The verdict of one attempt of a step: go on, repeat only on server evidence, park, or stop with a reason. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanVerdictTests {
    private static final State IDLE = new State(false, -1);

    @GameTest(template = "empty")
    public static void recoveryDecisionsRequireServerEvidence(GameTestHelper h) {
        var stone = new PlannedAction("gather_stone", 0, 8);
        var craft = new PlannedAction("craft_item", 0, 1, "minecraft:stone_pickaxe");
        var timeout = new Attempt(CompanionActionResult.timeout("t"), true);
        var progress = CompanionPlanRunner.decide(stone, timeout, new State(false, 2), new State(false, 5), List.of(), false, 0, false);
        h.assertTrue(progress.decision() == Decision.RETRY && progress.retry().count() == 5 && progress.retry().type().equals("gather_stone"),
                "Timeout after progress must repeat only the remaining count: " + progress);
        h.assertTrue(CompanionPlanRunner.decide(stone, timeout, new State(false, 4), new State(false, 4), List.of(), false, 0, false).decision() == Decision.STOP,
                "Timeout without progress was repeated");
        h.assertTrue(CompanionPlanRunner.decide(stone, timeout, new State(false, 0), new State(false, 9), List.of(), false, 0, false).decision() == Decision.CONTINUE,
                "Collected target was not accepted");
        h.assertTrue(CompanionPlanRunner.decide(stone, timeout, IDLE, IDLE, List.of(), false, 0, false).decision() == Decision.STOP,
                "Unmeasured timeout was repeated");
        var busy = new Attempt(CompanionActionResult.failed("Сначала нужно завершить или отменить текущую работу."), false);
        h.assertTrue(CompanionPlanRunner.decide(craft, busy, new State(true, -1), new State(true, -1), List.of(), false, 0, false).decision() == Decision.RETRY,
                "Busy rejection was not retried");
        h.assertTrue(CompanionPlanRunner.decide(craft, busy, IDLE, IDLE, List.of(), false, 0, false).decision() == Decision.STOP,
                "Plain rejection was retried");
        h.assertTrue(CompanionPlanRunner.decide(craft, new Attempt(CompanionActionResult.failed("x"), true), new State(true, -1), new State(true, -1), List.of(), false, 0, false)
                .decision() == Decision.STOP, "Failure during real work was retried as busy");
        h.assertTrue(CompanionPlanRunner.decide(stone, new Attempt(CompanionActionResult.blocked("b"), true), new State(false, 0), new State(false, 3), List.of(), false, 0, false)
                .decision() == Decision.STOP, "Blocked step was retried");
        h.assertTrue(CompanionPlanRunner.decide(stone, timeout, new State(false, 2), new State(false, 5), List.of(), false, 0, true).decision() == Decision.STOP,
                "Cancelled plan was retried");
        h.assertTrue(CompanionPlanRunner.decide(stone, new Attempt(CompanionActionResult.cancelled("c"), true), IDLE, IDLE, List.of(), false, 0, false)
                .decision() == Decision.STOP, "Cancelled step was retried");
        h.assertTrue(CompanionPlanRunner.decide(stone, timeout, new State(false, 2), new State(false, 5), List.of(), true, 0, false).decision() == Decision.STOP,
                "Step was repeated twice");
        h.assertTrue(CompanionPlanRunner.decide(stone, timeout, new State(false, 2), new State(false, 5), List.of(), false, CompanionPlanRunner.MAX_RECOVERIES, false)
                .decision() == Decision.STOP, "Plan recovery budget ignored");
        h.assertTrue(CompanionPlanRunner.decide(new PlannedAction("gather_wood", 0, 6), new Attempt(CompanionActionResult.failed("мало"), true), IDLE, IDLE,
                List.of(craft), false, 0, false).decision() == Decision.CONTINUE, "Partial wood before craft no longer continues");
        h.succeed();
    }

    /** A busy refusal repeats real work, but not «подбери», whose refusal is the answer itself; a parked attempt parks. */
    @GameTest(template = "empty")
    public static void busyRetrySkipsPickUpAndParkedAttemptParks(GameTestHelper h) {
        var busy = new Attempt(CompanionActionResult.failed("Сначала нужно завершить или отменить текущую работу."), false);
        var busyState = new State(true, -1);
        var pickUp = CompanionPlanRunner.decide(new PlannedAction("pick_up", 0, 1), busy, busyState, busyState, List.of(), false, 0, false);
        h.assertTrue(pickUp.decision() == Decision.STOP && "failed".equals(pickUp.reason()), "Pick up was retried while busy: " + pickUp);
        var craft = CompanionPlanRunner.decide(new PlannedAction("craft_item", 0, 1, "minecraft:torch"), busy, busyState, busyState, List.of(), false, 0, false);
        h.assertTrue(craft.decision() == Decision.RETRY && "companion_busy".equals(craft.reason()), "Busy work order was not retried: " + craft);
        var parked = CompanionPlanRunner.decide(new PlannedAction("smelt_items", 0, 4, "minecraft:beef"),
                new Attempt(CompanionActionResult.parked("Заложил.", new CompanionActionResult.Evidence(7, "smelt_items", "minecraft:beef", 4, null, null, null)), true),
                IDLE, IDLE, List.of(), false, 0, false);
        h.assertTrue(parked.decision() == Decision.PARK && "parked".equals(parked.reason()), "Parked attempt did not park: " + parked);
        var done = CompanionPlanRunner.decide(new PlannedAction("gather_stone", 0, 2), new Attempt(CompanionActionResult.ok("Добыл."), true),
                IDLE, IDLE, List.of(), false, 0, false);
        h.assertTrue(done.decision() == Decision.CONTINUE && "verified".equals(done.reason()), "Successful attempt did not continue: " + done);
        h.succeed();
    }
}
