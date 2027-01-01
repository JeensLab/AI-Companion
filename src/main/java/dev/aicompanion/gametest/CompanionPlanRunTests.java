package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.Outcome;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.gametest.CompanionPlanPorts.BagPort;
import dev.aicompanion.gametest.CompanionPlanPorts.ScriptedPort;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The state of one plan run: its report and skipped steps, given-up parts, wood and no-gain bookkeeping, parked slots. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanRunTests {
    private static final State IDLE = new State(false, -1);
    private static final PlannedAction OBTAIN_HELMET = new PlannedAction("obtain_item", 0, 1, "minecraft:iron_helmet");

    /** The steps after a parked smelt came out, its product did not: the order is not done. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aParkedSmeltThatCannotBeCollectedLeavesTheOrderNotDone(GameTestHelper h) {
        var plan = List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:beef"), new PlannedAction("gather_stone", 0, 4));
        var port = new ScriptedPort();
        port.parks = true;
        port.add(CompanionActionResult.parked("Заложил.", new CompanionActionResult.Evidence(7, "smelt_items", "minecraft:beef", 4, null, null, null)), true, 0);
        port.add(CompanionActionResult.ok("Добыл 4 камня."), true, 4);
        port.add(CompanionActionResult.failed("Печь сломали."), true, 0);
        var future = CompanionPlanRunner.run(plan, port);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Runner did not finish");
            Outcome outcome = future.join();
            h.assertTrue(port.calls.equals(List.of("smelt_items:4", "gather_stone:4", "collect_smelt:1")) && !outcome.completed()
                    && outcome.report().equals("План остановлен: Печь сломали.\nДобыл 4 камня."), port.calls + " " + outcome);
        });
    }

    /** A step that fails twice in a row without any gain stops the order with its own reason; one obtain alone is the old single stop line, with no given-up line before it. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void obtainStopsWhenTheSameStepFailsWithoutGain(GameTestHelper h) {
        var port = new BagPort();
        port.neverMines = true;
        var future = CompanionPlanRunner.run(List.of(OBTAIN_HELMET), port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            h.assertTrue(port.calls.equals(List.of("mine_ore:2", "mine_ore:2")) && outcome.report().contains("План остановлен: Руды рядом нет.")
                    && outcome.skipped().stream().noneMatch(a -> a.type().equals("mine_ore"))
                    && !outcome.report().contains(CompanionDialogue.PARTIAL_PREFIX), port.calls + " " + outcome);
        });
    }

    /** A given-up «get it» skips only the later steps naming that item; a step that fails outside it still stops the plan. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void givenUpObtainSkipsOnlyItsOwnItem(GameTestHelper h) {
        var port = new BagPort();
        port.neverMines = true;
        var equip = new PlannedAction("equip_item", 0, 1, "minecraft:iron_helmet", "head");
        var follow = new PlannedAction("follow", 0, 1);
        var future = CompanionPlanRunner.run(List.of(OBTAIN_HELMET, equip, follow), port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            h.assertTrue(port.calls.equals(List.of("mine_ore:2", "mine_ore:2", "follow:1")) && outcome.skipped().equals(List.of(OBTAIN_HELMET, equip))
                    && outcome.report().contains(CompanionDialogue.PARTIAL_PREFIX + "«" + CompanionDialogue.itemName("minecraft:iron_helmet") + "»: Руды рядом нет.") && !outcome.report().contains("План остановлен")
                    && outcome.report().endsWith(CompanionDialogue.SKIPPED_PREFIX + CompanionDialogue.describeAll(List.of(OBTAIN_HELMET, equip))) && !outcome.completed(), port.calls + " " + outcome);
            String said = CompanionDialogue.summarize(List.of(OBTAIN_HELMET, equip, follow), outcome.report());
            h.assertTrue(said.contains("Остальное сделал") && said.contains(CompanionDialogue.itemName("minecraft:iron_helmet")) && said.contains("руды") && !said.contains("Пропустил"), said);
        });
    }

    /** A wood search that finds nothing goes on to the craft in an ordinary plan; inside obtain_item it must not be searched again and again. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void obtainStopsWhenNoTreeIsFoundAgain(GameTestHelper h) {
        var port = new BagPort();
        port.noTrees = true;
        var future = CompanionPlanRunner.run(List.of(OBTAIN_HELMET), port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            h.assertTrue(port.calls.equals(List.of("mine_ore:2", "gather_wood:1", "gather_wood:1")) && outcome.report().contains("План остановлен: Деревьев рядом нет."),
                    port.calls + " " + outcome);
        });
    }

    /** A step that succeeds and changes nothing twice in a row stops the order, with a reason of its own, not the success message. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void obtainStopsWhenASuccessfulStepChangesNothing(GameTestHelper h) {
        var port = new BagPort();
        port.mineChangesNothing = true;
        var future = CompanionPlanRunner.run(List.of(OBTAIN_HELMET), port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            h.assertTrue(port.calls.equals(List.of("mine_ore:2", "mine_ore:2")) && outcome.report().contains("План остановлен: Два раза подряд ничего не прибавилось."), port.calls.size() + " " + outcome);
        });
    }

    /** Game 28.10 idea: a cow that drops no leather is a successful step with an unchanged bag; one such step must not give the part up. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void obtainGoesOnAfterOneStepThatGainedNothing(GameTestHelper h) {
        var port = new BagPort();
        port.mineGainsNothingOnce = true;
        var future = CompanionPlanRunner.run(List.of(OBTAIN_HELMET), port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            h.assertTrue(port.calls.size() >= 2 && port.calls.subList(0, 2).equals(List.of("mine_ore:2", "mine_ore:2")) && port.helmets == 1 && outcome.skipped().isEmpty()
                    && !outcome.report().contains("План остановлен"), port.calls + " " + outcome);
        });
    }

    /** A step that gains nothing, a step that gains, and a step that gains nothing again are not «twice in a row». */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aGainBetweenTwoEmptyStepsResetsTheCount(GameTestHelper h) {
        var port = new BagPort();
        port.need = 4;
        port.emptyHalfEmpty = true;
        var future = CompanionPlanRunner.run(List.of(OBTAIN_HELMET), port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            h.assertTrue(port.helmets == 1 && port.calls.subList(0, 4).equals(List.of("mine_ore:4", "mine_ore:4", "mine_ore:2", "mine_ore:2")) && outcome.skipped().isEmpty()
                    && !outcome.report().contains("План остановлен"), port.calls + " " + outcome);
        });
    }

    /** The last part given up is named too, with the reason once: no stop line, no «rest done». */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theLastGivenUpPartIsNamedAndTheReasonSaidOnce(GameTestHelper h) {
        var port = new BagPort();
        port.neverMines = true;
        var chest = new PlannedAction("obtain_item", 0, 1, "minecraft:iron_chestplate");
        var plan = List.of(OBTAIN_HELMET, chest);
        var future = CompanionPlanRunner.run(plan, port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            String said = CompanionDialogue.summarize(plan, outcome.report());
            h.assertTrue(said.equals("Не вышло: «" + CompanionDialogue.itemName("minecraft:iron_helmet") + "», «" + CompanionDialogue.itemName("minecraft:iron_chestplate")
                    + "» — больше доступной руды поблизости не нашёл."), port.calls + " " + outcome + " | " + said);
            // A single obtain that fails stays the old stop line.
            h.assertTrue(!outcome.report().startsWith("План остановлен"), outcome.report());
        });
    }

    /** The search for a tree found none: it is no chance to try again, and the other parts that need wood are not tried either. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void noTreeEndsEveryPartThatNeedsWoodAfterOneSearch(GameTestHelper h) {
        var port = new TreelessPort();
        var plan = List.of(new PlannedAction("obtain_item", 0, 1, "minecraft:crafting_table"), new PlannedAction("obtain_item", 0, 8, "minecraft:stick"),
                new PlannedAction("obtain_item", 0, 4, "minecraft:oak_planks"));
        var future = CompanionPlanRunner.run(plan, port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            long searches = port.calls.stream().filter("gather_wood"::equals).count();
            h.assertTrue(searches == 1 && !port.calls.contains("craft_item"), "Wood was searched " + searches + " times: " + port.calls);
            h.assertTrue(outcome.report().contains("Не нашёл доступного дерева") && outcome.skipped().size() == 3, outcome.report() + " " + outcome.skipped());
        });
    }

    /**
     * A search for a species found none (birch in an oak forest): the later parts for that species are given up, but a plain wood part is
     * not: oaks stand there, and it gets its wood.
     */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void noBirchDoesNotMeanNoWoodForThePartsAfterIt(GameTestHelper h) {
        var port = new BirchlessPort();
        var plan = List.of(new PlannedAction("obtain_item", 0, 4, "minecraft:birch_log"), new PlannedAction("obtain_item", 0, 1, "minecraft:crafting_table"),
                new PlannedAction("obtain_item", 0, 2, "minecraft:birch_log"));
        var future = CompanionPlanRunner.run(plan, port);
        h.succeedWhen(() -> {
            Outcome outcome = future.join();
            h.assertTrue(port.gathers.stream().filter(log -> log.contains("birch")).count() == 1 && port.gathers.contains(""), "Wood was searched for " + port.gathers + " | " + outcome.report());
        });
    }

    /** Every obtain is wood, then the craft; a gather finds no tree. */
    private static final class TreelessPort implements CompanionPlanRunner.Port {
        final List<String> calls = new ArrayList<>();
        @Override public String trace() { return "gametest-treeless"; }
        @Override public boolean cancelled() { return false; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(IDLE); }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action) {
            return CompletableFuture.completedFuture(new CompanionPlanRunner.Expansion(List.of(new PlannedAction("gather_wood", 0, 1),
                    new PlannedAction("craft_item", 0, action.count(), action.item()), new PlannedAction("verify_item", 0, action.count(), action.item())), null));
        }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            calls.add(action.type());
            return CompletableFuture.completedFuture(new Attempt(action.type().equals("gather_wood")
                    ? CompanionActionResult.noTree("Не нашёл доступного дерева для подготовки. Вещи сохранил.") : CompanionActionResult.ok("Готово."), true));
        }
    }

    /** Birch is wanted by the first and third obtain, a plain tree by the second; of the gathers only the plain one finds a tree. */
    private static final class BirchlessPort implements CompanionPlanRunner.Port {
        final List<String> calls = new ArrayList<>();
        final List<String> gathers = new ArrayList<>();
        @Override public String trace() { return "gametest-birchless"; }
        @Override public boolean cancelled() { return false; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(IDLE); }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<CompanionPlanRunner.Expansion> expand(PlannedAction action) {
            String log = action.item().contains("birch") ? action.item() : "";
            return CompletableFuture.completedFuture(new CompanionPlanRunner.Expansion(List.of(new PlannedAction("gather_wood", 0, 1, log),
                    new PlannedAction("craft_item", 0, action.count(), action.item()), new PlannedAction("verify_item", 0, action.count(), action.item())), null));
        }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            calls.add(action.type());
            if (action.type().equals("gather_wood")) gathers.add(action.item());
            return CompletableFuture.completedFuture(new Attempt(action.type().equals("gather_wood") && !action.item().isEmpty()
                    ? CompanionActionResult.noTree("Берёзы рядом не нашёл.") : CompanionActionResult.ok("Готово."), true));
        }
    }
}
