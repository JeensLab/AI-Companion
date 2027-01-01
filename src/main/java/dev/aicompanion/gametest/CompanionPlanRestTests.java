package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.Expansion;
import dev.aicompanion.client.CompanionPlanRunner.Outcome;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.gametest.CompanionPlanPorts.ScriptedPort;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** What a cancelled plan leaves for «продолжай»: the running step, an obtain put back, a batch in the furnace and the tail. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanRestTests {
    private static final State IDLE = new State(false, -1);

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void cancelledPlanDoesNotRepeatOrListSkippedSteps(GameTestHelper h) {
        var plan = List.of(new PlannedAction("gather_stone", 0, 4), new PlannedAction("craft_item", 0, 1, "minecraft:stone_pickaxe"));
        var port = new ScriptedPort();
        port.add(CompanionActionResult.cancelled("План отменён."), true, 2);
        var future = CompanionPlanRunner.run(plan, port);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Runner did not finish");
            Outcome outcome = future.join();
            h.assertTrue(port.calls.size() == 1 && outcome.recoveries() == 0 && outcome.skipped().isEmpty()
                    && !outcome.report().contains(CompanionDialogue.SKIPPED_PREFIX), outcome.toString());
            h.assertTrue(outcome.rest().size() == 2 && outcome.rest().get(0).type().equals("gather_stone")
                    && outcome.rest().get(1).type().equals("craft_item"), "Rest lost the steps: " + outcome.rest());
            h.assertTrue(CompanionDialogue.summarize(plan, outcome.report()).equals("Ладно, остановился."), "Cancel summary changed");
        });
    }

    /** A stop seen at a step boundary keeps the running step and the tail for «продолжай». */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void cancelAtStepBoundaryKeepsThePlanForContinue(GameTestHelper h) {
        var plan = List.of(new PlannedAction("gather_stone", 0, 4), new PlannedAction("craft_item", 0, 1, "minecraft:stone_pickaxe"));
        var outcome = CompanionPlanRunner.run(plan, new CancelledPort()).join();
        h.assertTrue(outcome.cancelled() && outcome.skipped().isEmpty(), "Boundary cancel was not kept: " + outcome);
        h.assertTrue(outcome.report().contains("План отменён командой остановки."), outcome.report());
        h.assertTrue(outcome.rest().size() == 2 && outcome.rest().get(0).type().equals("gather_stone")
                && outcome.rest().get(1).type().equals("craft_item"), "Boundary cancel rest: " + outcome.rest());
        h.succeed();
    }

    /** A cancel inside an obtain puts the obtain itself back, interrupted, instead of its leftover steps. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void cancelInsideObtainPutsTheObtainBackInterrupted(GameTestHelper h) {
        var plan = List.of(new PlannedAction("obtain_item", 0, 4, "minecraft:stick"));
        var outcome = CompanionPlanRunner.run(plan, new ObtainCancelPort()).join();
        h.assertTrue(outcome.cancelled() && outcome.rest().size() == 1, "Obtain rest: " + outcome.rest());
        PlannedAction rest = outcome.rest().getFirst();
        h.assertTrue(rest.type().equals("obtain_item") && rest.interrupted() && rest.count() == 4 && "minecraft:stick".equals(rest.item()),
                "The obtain was not put back interrupted: " + rest);
        h.succeed();
    }

    /** A cancel while a parked smelt runs ahead keeps the batch collection before the tail and says the product stayed in the furnace. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void cancelWhileSmeltParksKeepsBatchCollectionFirst(GameTestHelper h) {
        var plan = List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef"), new PlannedAction("gather_stone", 0, 4));
        var port = new ScriptedPort();
        port.parks = true;
        port.add(CompanionActionResult.parked("Заложил.", new CompanionActionResult.Evidence(7, "smelt_items", "minecraft:beef", 4, null, null, null)), true, 0);
        port.add(CompanionActionResult.cancelled("Отменено."), true, 0);
        var outcome = CompanionPlanRunner.run(plan, port).join();
        h.assertTrue(outcome.cancelled() && outcome.rest().size() == 2, "Batch rest: " + outcome.rest());
        PlannedAction collect = outcome.rest().getFirst();
        h.assertTrue(collect.type().equals("collect_smelt") && collect.count() == 1 && "7".equals(collect.item()) && "auto".equals(collect.slot()),
                "The batch collection is not first: " + collect);
        h.assertTrue(outcome.rest().get(1).type().equals("gather_stone"), "The tail is missing: " + outcome.rest());
        h.assertTrue(outcome.report().contains("Заложил. Продукт остался в печи."), outcome.report());
        h.succeed();
    }

    private static final class CancelledPort implements CompanionPlanRunner.Port {
        @Override public String trace() { return "gametest-rest-cancelled"; }
        @Override public boolean cancelled() { return true; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(IDLE); }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) { return CompletableFuture.completedFuture(new Attempt(CompanionActionResult.ok("Готово."), true)); }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
    }

    private static final class ObtainCancelPort implements CompanionPlanRunner.Port {
        private boolean cancelled;
        @Override public String trace() { return "gametest-rest-obtain"; }
        @Override public boolean cancelled() { return cancelled; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(IDLE); }
        @Override public CompletableFuture<Expansion> expand(PlannedAction action) {
            return CompletableFuture.completedFuture(new Expansion(List.of(new PlannedAction("gather_wood", 0, 1),
                    new PlannedAction("craft_item", 0, 4, "minecraft:stick"), new PlannedAction("verify_item", 0, 4, "minecraft:stick")), null));
        }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            cancelled = true;
            return CompletableFuture.completedFuture(new Attempt(CompanionActionResult.ok("Дерево."), true));
        }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
    }
}
