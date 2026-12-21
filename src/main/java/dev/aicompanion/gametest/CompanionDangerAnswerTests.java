package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDangerAnswer;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult.Status;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionInstantLines.Event;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Fight or not (ticket 44): the player's answer to his «Опасно» (review of PR #457). Which order a «да» asks again (the same one, not a changed one),
 * what a «нет» does to it, the step of an obtain_item chain that was refused, and the five seconds, at the tick they end.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerAnswerTests {
    private static final String REPORT = "План остановлен: " + Event.DANGER.lines().get(0);
    private static final String FLESH = "minecraft:rotten_flesh", STRING = "minecraft:string";

    private static boolean held(dev.aicompanion.entity.CompanionActionResult result) { return result.status() == Status.BLOCKED; }

    /** A drop asked for with another item or another count is another order: held in its turn with its own line, and only its own repeat is obeyed. */
    @GameTest(template = "empty", batch = "danger_answer_changed", timeoutTicks = 300)
    public static void aChangedDropOrderIsHeldInItsTurnAndNotTakenForTheRepeat(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        h.runAfterDelay(5, () -> h.assertTrue(held(CompanionEvents.executeAction(rig.player(), "hunt_drop", STRING, 1)), "The first drop order was not held"));
        h.runAfterDelay(25, () -> h.assertTrue(held(CompanionEvents.executeAction(rig.player(), "hunt_drop", FLESH, 1)), "Another item was taken for the repeat"));
        h.runAfterDelay(45, () -> h.assertTrue(held(CompanionEvents.executeAction(rig.player(), "hunt_drop", FLESH, 2)), "Another count was taken for the repeat"));
        h.runAfterDelay(65, () -> {
            var again = CompanionEvents.executeAction(rig.player(), "hunt_drop", FLESH, 2);
            h.assertTrue(again.success(), "The same order asked again was held: " + again.message());
            h.succeed();
        });
    }

    /** A «нет» ends the proposal: the «да» after it asks nothing; a word that is no answer leaves the order for a «да». */
    @GameTest(template = "empty")
    public static void anExplicitNoClearsTheHeldOrderAndTheYesAfterItAsksNothing(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, 1000);
        h.assertTrue(CompanionDangerAnswer.confirm("нет", 1010, "Олег") == null, "A no was taken for a yes");
        h.assertTrue(CompanionDangerAnswer.confirm("да", 1030, "Олег") == null, "The yes after a no asked the order again");
        for (String no : List.of("Олег, нет!", "не надо", "Нет, Олег", "давай не надо")) {
            CompanionDangerAnswer.noted(new PlannedAction("protect", 0, 1), REPORT, 2000);
            h.assertTrue(CompanionDangerAnswer.confirm(no, 2010, "Олег") == null, "«" + no + "» was taken for a yes");
            h.assertTrue(CompanionDangerAnswer.confirm("да", 2030, "Олег") == null, "The yes after «" + no + "» asked the guard again");
        }
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** Anything the player says that is not the yes takes the proposal away: another order, a remark, a refusal in other words, a yes that asks («Да?»). */
    @GameTest(template = "empty")
    public static void anythingButTheYesClearsTheHeldOrder(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        long tick = 1000;
        for (String said : List.of("построй дом", "какая погода", "да ну нафиг", "неа", "забей", "да, не бойся", "Да?", "Давай?")) {
            CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, tick);
            h.assertTrue(CompanionDangerAnswer.confirm(said, tick + 10, "Олег") == null, "«" + said + "» was taken for a yes");
            h.assertTrue(CompanionDangerAnswer.confirm("да", tick + 30, "Олег") == null, "The yes after «" + said + "» asked the order again");
            tick += 1000;
        }
        CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, tick);
        h.assertTrue("companion work hunt_mobs 1 resources".equals(CompanionDangerAnswer.confirm("да.", tick + 10, "Олег")), "A plain yes was not taken");
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** The drop's step refused while the plan goes on (a wait of eight seconds follows): the proposal is not armed while he is still at the rest of the plan, the player has not heard him yet. */
    @GameTest(template = "empty", batch = "danger_answer_goes_on", timeoutTicks = 500)
    public static void aRefusalInAPlanThatGoesOnIsNotAYesWaitingBeforeTheReplyIsHeard(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> plan = new AtomicReference<>();
        h.runAfterDelay(5, () -> plan.set(CompanionPlanRunner.run(List.of(new PlannedAction("obtain_item", 0, 1, FLESH), new PlannedAction("wait", 8, 1)),
                new CompanionServerPlanPort(h.getLevel().getServer(), rig.player().getUUID(), "gametest-answer-goes-on", () -> false))));
        // Forty ticks on: refused, the wait is running.
        h.runAfterDelay(45, () -> {
            h.assertTrue(plan.get() != null && !plan.get().isDone(), "The plan did not go on after the refused step");
            h.assertTrue(CompanionDangerAnswer.confirm("да", h.getLevel().getGameTime(), "Олег") == null, "A yes before the reply was heard asked the hunt");
        });
        h.succeedWhen(() -> {
            h.assertTrue(plan.get() != null && plan.get().isDone(), "The plan did not end");
            CompanionDangerAnswer.reported();
            h.assertTrue(CompanionDangerAnswer.confirm("да", h.getLevel().getGameTime(), "Олег") == null, "A yes after the window of his line asked the hunt");
            CompanionDangerAnswer.reset();
        });
    }

    /** The drop of an obtain_item chain (hunt_drop shows only when the plan is unfolded on the server): the refused step is kept with its item and count, and the «да» asks it again. */
    @GameTest(template = "empty", batch = "danger_answer_obtain", timeoutTicks = 400)
    public static void aYesAfterARefusedStepOfAnObtainChainAsksThatStepAgain(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> plan = new AtomicReference<>();
        h.runAfterDelay(5, () -> plan.set(CompanionPlanRunner.run(List.of(new PlannedAction("obtain_item", 0, 1, FLESH)),
                new CompanionServerPlanPort(h.getLevel().getServer(), rig.player().getUUID(), "gametest-answer-obtain", () -> false))));
        h.succeedWhen(() -> {
            h.assertTrue(plan.get() != null && plan.get().isDone(), "The plan did not end");
            String report = plan.get().join().report();
            h.assertTrue(Event.DANGER_ARMOUR.lines().stream().anyMatch(report::contains) || Event.DANGER.lines().stream().anyMatch(report::contains), "The step was not refused with his line: " + report);
            CompanionDangerAnswer.reported();   // what the executor does with the report
            String command = CompanionDangerAnswer.confirm("да", h.getLevel().getGameTime(), "Олег");
            h.assertTrue(("companion work hunt_drop 1 " + FLESH).equals(command), "The yes did not ask the refused drop again: " + command);
            CompanionDangerAnswer.reset();
        });
    }

    /** Client: five seconds are 100 ticks from his line, taken at tick 95 and 100, not at 101. */
    @GameTest(template = "empty")
    public static void theYesIsTakenToTheFifthSecondAndNotAfterIt(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        long line = 1000;
        for (long late : new long[] {95, 100}) {
            CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, line);
            h.assertTrue("companion work hunt_mobs 1 resources".equals(CompanionDangerAnswer.confirm("да", line + late, "Олег")), "A yes " + late + " ticks after his line was not taken");
            line += 1000;
        }
        CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, line);
        h.assertTrue(CompanionDangerAnswer.confirm("да", line + 101, "Олег") == null, "A yes 101 ticks after his line was taken");
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** Server: the same bounds for the order asked again, counted to the moment the player asked: 95 and 100 ticks after his line it is obeyed, 101 it is held anew. */
    @GameTest(template = "empty", batch = "danger_answer_bound_95", timeoutTicks = 300)
    public static void aRepeat95TicksAfterHisLineIsObeyed(GameTestHelper h) { bound(h, 95); }

    @GameTest(template = "empty", batch = "danger_answer_bound_100", timeoutTicks = 300)
    public static void aRepeat100TicksAfterHisLineIsObeyed(GameTestHelper h) { bound(h, 100); }

    @GameTest(template = "empty", batch = "danger_answer_bound_101", timeoutTicks = 300)
    public static void aRepeat101TicksAfterHisLineIsHeldAnew(GameTestHelper h) { bound(h, 101); }

    private static void bound(GameTestHelper h, long late) {
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        long[] line = {0};
        h.runAfterDelay(5, () -> {
            line[0] = h.getLevel().getGameTime();
            h.assertTrue(held(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1)), "The order was not held");
        });
        // The plan arrives later than the phrase: the moment the player asked is what counts.
        h.runAfterDelay(25, () -> {
            CompanionDanger.sentAt(line[0] + late);
            try {
                var again = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
                h.assertTrue(again.success() == (late <= 100), "The repeat " + late + " ticks after his line: " + again.status() + ", " + again.message());
            } finally {
                CompanionDanger.sentAt(-1);
            }
            h.succeed();
        });
    }
}
