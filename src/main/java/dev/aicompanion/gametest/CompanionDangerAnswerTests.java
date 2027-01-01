package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDangerAnswer;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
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
        for (String said : List.of("построй дом", "веди к месту смерти", "принеси такое", "какая погода", "да ну нафиг", "неа", "забей", "да, не бойся", "Да?", "Давай?", "Да, 2", "Да, 0", "2, да")) {
            CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, tick);
            h.assertTrue(CompanionDangerAnswer.confirm(said, tick + 10, "Олег") == null, "«" + said + "» was taken for a yes");
            h.assertTrue(CompanionDangerAnswer.confirm("да", tick + 30, "Олег") == null, "The yes after «" + said + "» asked the order again");
            tick += 1000;
        }
        for (String yes : List.of("да.", "Ну давай.")) {
            tick += 1000;
            CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, tick);
            h.assertTrue("companion work hunt_mobs 1 resources".equals(CompanionDangerAnswer.confirm(yes, tick + 10, "Олег")), "«" + yes + "» was not taken for a yes");
        }
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** The refusal belongs to its plan: another plan's report does not arm it, the plan's own does, and a plan that failed has none to wait for. */
    @GameTest(template = "empty")
    public static void onlyTheReportOfThePlanThatWasRefusedArmsTheYes(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        var step = new PlannedAction("hunt_mobs", 0, 1);
        CompanionDangerAnswer.refused(step, REPORT, 1000, "plan-1");
        CompanionDangerAnswer.reported("plan-2");
        h.assertTrue(CompanionDangerAnswer.confirm("да", 1010, "Олег") == null, "The report of another plan armed the refusal");
        CompanionDangerAnswer.refused(step, REPORT, 2000, "plan-1");
        CompanionDangerAnswer.whenHeard("plan-1", CompletableFuture.completedFuture("report"));
        h.assertTrue("companion work hunt_mobs 1 resources".equals(CompanionDangerAnswer.confirm("да", 2010, "Олег")), "The plan's own report did not arm it");
        CompanionDangerAnswer.refused(step, REPORT, 3000, "plan-1");
        CompanionDangerAnswer.whenHeard("plan-1", CompletableFuture.failedFuture(new IllegalStateException("plan failed")));
        CompanionDangerAnswer.reported("plan-1");
        h.assertTrue(CompanionDangerAnswer.confirm("да", 3010, "Олег") == null, "The refusal of a plan that failed was waited for");
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** The yes that takes up his proposal to leave answers that proposal only: the attack order he held before is gone with it. */
    @GameTest(template = "empty")
    public static void aYesToTheProposalToLeaveTakesTheHeldAttackAway(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), REPORT, 1000);
        CompanionDangerAnswer.spoken(Event.FLEE_ASK.lines().get(0), 1005);
        h.assertTrue("companion flee".equals(CompanionDangerAnswer.confirm("да", 1020, "Олег")), "The yes did not end the guard");
        h.assertTrue(CompanionDangerAnswer.confirm("да", 1040, "Олег") == null, "The next yes asked the held attack");
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** A question about leaving is no consent to it: the guard stands. The same words said as an answer end it. */
    @GameTest(template = "empty")
    public static void aQuestionAboutLeavingLeavesTheGuardStanding(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        long tick = 1000;
        for (String said : List.of("Уходим?", "Олег, бежим?", "Да?", "Давай уходить?!", "Уходим❓", "Уходим 5")) {
            CompanionDangerAnswer.spoken(Event.FLEE_ASK.lines().get(0), tick);
            h.assertTrue(CompanionDangerAnswer.confirm(said, tick + 20, "Олег") == null, "«" + said + "» ended the guard");
            tick += 1000;
        }
        for (String said : List.of("Да", "Уходим!", "Олег, бежим")) {
            CompanionDangerAnswer.spoken(Event.FLEE_ASK.lines().get(0), tick);
            h.assertTrue("companion flee".equals(CompanionDangerAnswer.confirm(said, tick + 20, "Олег")), "«" + said + "» did not end the guard");
            tick += 1000;
        }
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** The player's own replies, noted by the client: a refused order is a repeat only from the latest reply with nothing said between his line and it. */
    @GameTest(template = "empty", batch = "danger_answer_replies", timeoutTicks = 300)
    public static void aReplyBetweenTheRefusalAndTheOrderTakesTheRepeatAway(GameTestHelper h) {
        CompanionDanger.forgetSaid();
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        long[] line = {0};
        h.runAfterDelay(5, () -> {
            line[0] = h.getLevel().getGameTime();
            try {
                CompanionDanger.playerSaid(line[0] - 10);
                h.assertTrue(held(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1)), "The order was not held");
            } finally {
                CompanionDanger.forgetSaid();
            }
        });
        // «какая погода» ten ticks on, a bare «да» sixty on, which the model turned into the same attack: something was said between.
        h.runAfterDelay(25, () -> {
            try {
                CompanionDanger.playerSaid(line[0] - 10);
                CompanionDanger.playerSaid(line[0] + 10);
                CompanionDanger.playerSaid(line[0] + 60);
                CompanionDanger.sentAt(line[0] + 60);
                h.assertTrue(held(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1)), "The attack after another reply was obeyed");
            } finally {
                CompanionDanger.sentAt(-1);
                CompanionDanger.forgetSaid();
            }
            h.succeed();
        });
    }

    /**
     * The repeat from the latest reply is obeyed, also when the client's clock runs ahead of the server's (a local order is refused in the very tick it was typed, and a lagging
     * server lets the client's tick of that reply pass the tick of his line), and with a step before the attack: all the steps of a plan share the moment of the reply.
     */
    @GameTest(template = "empty", batch = "danger_answer_replies_ok", timeoutTicks = 300)
    public static void aRepeatFromTheLatestReplyIsObeyedWhenTheClientClockRunsAhead(GameTestHelper h) {
        CompanionDanger.forgetSaid();
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        long[] line = {0};
        h.runAfterDelay(5, () -> {
            line[0] = h.getLevel().getGameTime();
            try {
                CompanionDanger.playerSaid(line[0] + 3);   // the reply that gave the order, by the client's clock three ticks ahead
                h.assertTrue(held(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1)), "The order was not held");
            } finally {
                CompanionDanger.forgetSaid();
            }
        });
        h.runAfterDelay(25, () -> {
            try {
                CompanionDanger.playerSaid(line[0] + 3);
                CompanionDanger.playerSaid(line[0] + 60);
                CompanionDanger.sentAt(line[0] + 60);
                CompanionEvents.executeAction(rig.player(), "equip_item", "minecraft:iron_sword", 1);
                var again = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
                h.assertTrue(again.success(), "The repeat after a step of its own plan was held: " + again.message());
            } finally {
                CompanionDanger.sentAt(-1);
                CompanionDanger.forgetSaid();
            }
            h.succeed();
        });
    }

    /** The drop's step refused while the plan goes on (a wait of eight seconds follows): the proposal is not armed while he is still at the rest of the plan, the player has not heard him yet. */
    @GameTest(template = "empty", batch = "danger_answer_goes_on", timeoutTicks = 500)
    public static void aRefusalInAPlanThatGoesOnIsNotAYesWaitingBeforeTheReplyIsHeard(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> plan = new AtomicReference<>();
        h.runAfterDelay(5, () -> plan.set(CompanionPlanRunner.run(List.of(new PlannedAction("obtain_item", 0, 1, FLESH), new PlannedAction("wait", 8, 1)),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), rig.player().getUUID(), "gametest-answer-goes-on", () -> false))));
        // Forty ticks on: refused, the wait is running.
        h.runAfterDelay(45, () -> {
            h.assertTrue(plan.get() != null && !plan.get().isDone(), "The plan did not go on after the refused step");
            // The report of another plan (a meal, a duplicate, a cancel) comes meanwhile: it is not the report of the refused one.
            CompanionDangerAnswer.reported("a-meal");
            h.assertTrue(CompanionDangerAnswer.confirm("да", h.getLevel().getGameTime(), "Олег") == null, "A yes before the reply was heard asked the hunt");
        });
        h.succeedWhen(() -> {
            h.assertTrue(plan.get() != null && plan.get().isDone(), "The plan did not end");
            String report = plan.get().join().report();
            h.assertTrue(Event.DANGER_ARMOUR.lines().stream().anyMatch(report::contains) || Event.DANGER.lines().stream().anyMatch(report::contains), "The step was not refused with his line: " + report);
            CompanionDangerAnswer.reset();
        });
    }

    /** A phrase spoken before his line but recognised while the refusal still waits for its report (review of PR #457) leaves it waiting and counts as nothing said; a real reply then takes it. */
    @GameTest(template = "empty", batch = "danger_answer_late_voice", timeoutTicks = 300)
    public static void aPhraseSpokenBeforeHisLineDoesNotTakeTheRefusalStillUnheard(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        h.runAfterDelay(5, () -> {
            var step = new PlannedAction("hunt_mobs", 0, 1);
            String order = "companion work hunt_mobs 1 resources";
            long line = h.getLevel().getGameTime();
            try {
                for (boolean late : new boolean[] {false, true}) {
                    CompanionDanger.forgetSaid();
                    CompanionDanger.playerSaid(line - 30);
                    CompanionActionResult refusal = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
                    if (!late) h.assertTrue(held(refusal), "The order was not held");
                    CompanionDangerAnswer.refused(step, REPORT, line, "plan");
                    if (late) CompanionDangerAnswer.reported("plan");
                    CompanionDangerAnswer.confirm("какая погода", line - 20, "Олег");
                    CompanionDangerAnswer.reported("plan");
                    String command = CompanionDangerAnswer.confirm("да", line + 20, "Олег");
                    h.assertTrue(order.equals(command), "The old phrase, delivered " + (late ? "after" : "before") + " the report, took the yes away: " + command);
                    if (!late) {
                        CompanionDanger.sentAt(line + 20);
                        h.assertTrue(!held(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1)), "The old phrase counted as said between his line and the yes");
                        CompanionDanger.sentAt(-1);
                        CompanionEvents.executeAction(rig.player(), "stop", "", 1);
                    }
                }
                CompanionDangerAnswer.refused(step, REPORT, line, "plan");
                CompanionDangerAnswer.confirm("какая погода", line + 1, "Олег");
                CompanionDangerAnswer.reported("plan");
                h.assertTrue(CompanionDangerAnswer.confirm("да", line + 20, "Олег") == null, "A reply spoken after his line did not take the refusal away");
            } finally {
                CompanionDanger.sentAt(-1);
                CompanionDangerAnswer.reset();
            }
            h.succeed();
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
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), rig.player().getUUID(), "gametest-answer-obtain", () -> false))));
        h.succeedWhen(() -> {
            h.assertTrue(plan.get() != null && plan.get().isDone(), "The plan did not end");
            String report = plan.get().join().report();
            h.assertTrue(Event.DANGER_ARMOUR.lines().stream().anyMatch(report::contains) || Event.DANGER.lines().stream().anyMatch(report::contains), "The step was not refused with his line: " + report);
            CompanionDangerAnswer.reported("gametest-answer-obtain");   // what the executor does with the report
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
        CompanionDanger.forgetSaid();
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

    /** An attack order takes the work away before the server weighs it: a refusal then says so, and only when work was really stopped. */
    @GameTest(template = "empty")
    public static void aRefusalSaysTheEarlierWorkWasStopped(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        String line = "План остановлен: " + Event.DANGER.lines().get(0), note = "Прежнее дело остановил";
        CompanionDangerAnswer.orderCancelled(true, "local_command");
        String said = heard("a", line);
        h.assertTrue(said.contains(note) && dev.aicompanion.client.CompanionDialogue.summarize(List.of(new PlannedAction("hunt_mobs", 0, 1)), said).contains(note), "The refusal does not tell of the stopped work: " + said);
        h.assertTrue(!heard("b", line).contains(note), "Said again for the next plan");
        CompanionDangerAnswer.orderCancelled(false, "local_command");
        h.assertTrue(!heard("c", line).contains(note), "Nothing was running, and he says he stopped it");
        CompanionDangerAnswer.orderCancelled(true, dev.aicompanion.client.CompanionLocalCommands.URGENT_ORDER);
        h.assertTrue(!heard("d", line).contains(note), "An urgent order puts the work aside and comes back to it, and he says he stopped it");
        CompanionDangerAnswer.orderCancelled(true, dev.aicompanion.client.CompanionLocalCommands.PLAYER_CANCEL);
        h.assertTrue(!heard("f", line).contains(note), "The player cancelled it himself, and he says he stopped it");
        CompanionDangerAnswer.orderCancelled(true, "priority_player_order");
        h.assertTrue("Готово.".equals(heard("e", "Готово.")), "The note was said with no refusal");
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** The report of a plan of the hunt, as the player hears it: the plan is queued, its step is refused if the report says so, the report comes. */
    private static String heard(String trace, String report) {
        var plan = new CompletableFuture<String>();
        var heard = CompanionDangerAnswer.whenHeard(trace, plan);
        CompanionDangerAnswer.refused(new PlannedAction("hunt_mobs", 0, 1), report, 100, trace);
        plan.complete(report);
        return heard.join();
    }

    /** A voice phrase begun before his line and recognised after it is no answer to it: the «да» said after the line still asks the order, and the server obeys it. */
    @GameTest(template = "empty", batch = "danger_answer_late", timeoutTicks = 300)
    public static void aPhraseSpokenBeforeHisLineNeitherTakesTheOfferAwayNorSpoilsTheRepeat(GameTestHelper h) {
        var rig = CompanionDangerTests.rig(h, true);
        CompanionDangerTests.crowd(h, rig.companion(), 5, 2, CompanionDangerTests.Mode.STILL);
        h.runAfterDelay(20, () -> {
            CompanionDangerAnswer.reset();
            long line = h.getLevel().getGameTime();
            try {
                CompanionDanger.playerSaid(line - 20);   // the order itself
                var held = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
                h.assertTrue(held.status() == Status.BLOCKED, "The first order was not held: " + held.message());
                CompanionDangerAnswer.noted(new PlannedAction("hunt_mobs", 0, 1), held.message(), line);
                h.assertTrue(CompanionDangerAnswer.confirm("да", line - 15, "Олег") == null && CompanionDangerAnswer.confirm("какая погода", line - 10, "Олег") == null, "A phrase before his line was taken for an answer");
                h.assertTrue("companion work hunt_mobs 1 resources".equals(CompanionDangerAnswer.confirm("да", line + 40, "Олег")), "The late phrase took the offer away");
                CompanionDanger.sentAt(line + 40);
                var again = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
                h.assertTrue(again.success(), "The «да» was heard and the hunt held again: " + again.message());
            } finally {
                CompanionDanger.sentAt(-1);
                CompanionDangerAnswer.reset();
            }
            h.succeed();
        });
    }
}
