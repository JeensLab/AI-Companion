package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.Expansion;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionCrafting;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Task 148: a craft that became «get it» and was given up names what is missing and how many, from a chain planned afresh. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCraftShortageTests {
    private static final State IDLE = new State(false, -1);
    private static final String TORCH = "minecraft:torch", COAL = "minecraft:coal", STRING = "minecraft:string", INGOT = "minecraft:iron_ingot";

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void craftShortageGivenUpSaysWhatAndHowMany(GameTestHelper h) {
        // Torches, no coal and no coal ore about: the chain's four ore blocks are the count.
        var torches = List.of(new PlannedAction("craft_item", 0, 16, TORCH));
        var port = new LackPort(TORCH_REFUSAL, new CompanionCrafting.Lack(Items.COAL, true, false),
                steps(new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore"), new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("verify_item", 0, 16, TORCH)), Map.of());
        String report = CompanionPlanRunner.run(torches, port).join().report();
        String line = "Не хватает «" + CompanionDialogue.itemName(COAL) + "»: нужно ещё 4.";
        String spoken = CompanionDialogue.summarize(torches, report);
        h.assertTrue(report.contains("План остановлен: " + line), report);
        h.assertTrue(spoken.startsWith(line) && !spoken.contains("материал") && !spoken.contains("у меня"), spoken);
        // Logs in the bag, so the chain makes charcoal: it does for the coal lacked and is its count.
        var charcoalPort = new LackPort(TORCH_REFUSAL, new CompanionCrafting.Lack(Items.COAL, true, false),
                steps(new PlannedAction("smelt_items", 0, 4, "minecraft:charcoal"), new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("verify_item", 0, 16, TORCH)), Map.of());
        String charcoalReport = CompanionPlanRunner.run(torches, charcoalPort).join().report();
        h.assertTrue(charcoalReport.contains("План остановлен: " + line), charcoalReport);
        // A bucket, five ingots in the bag: the smelt counts (it makes ingots), the iron ore does not (it drops raw iron), so one more, and the five are said.
        var buckets = List.of(new PlannedAction("craft_item", 0, 2, "minecraft:bucket"));
        var ironPort = new LackPort("Не могу сделать «Ведро»: не хватает «Железный слиток». Материалы сохранены.", new CompanionCrafting.Lack(Items.IRON_INGOT, true, false),
                steps(new PlannedAction("mine_ore", 0, 1, "minecraft:iron_ore"), new PlannedAction("smelt_items", 0, 1, INGOT),
                        new PlannedAction("craft_item", 0, 2, "minecraft:bucket"), new PlannedAction("verify_item", 0, 2, "minecraft:bucket")), Map.of(INGOT, 5));
        String ironSpoken = CompanionDialogue.summarize(buckets, CompanionPlanRunner.run(buckets, ironPort).join().report());
        String ironLine = "Не хватает «" + CompanionDialogue.itemName(INGOT) + "»: нужно ещё 1, у меня 5.";
        h.assertTrue(ironSpoken.startsWith(ironLine), ironSpoken);
        // The torches are got after all; a later obtain of the plan given up is not the craft's: the coal is not said of it.
        var then = List.of(new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("obtain_item", 0, 10, "minecraft:obsidian"));
        String thenReport = CompanionPlanRunner.run(then, new GotThenRefusedPort()).join().report();
        h.assertTrue(thenReport.contains("План остановлен: ") && !thenReport.contains("Не хватает"), thenReport);
        h.succeed();
    }

    /** The torches' chain is got (each plan after a step is what is left of it); any other obtain is refused by the planner. The coal is lacked if asked. */
    private static final class GotThenRefusedPort implements CompanionPlanRunner.Port {
        private boolean refused, mined, crafted;
        @Override public String trace() { return "gametest-lack-then"; }
        @Override public CompletableFuture<CompanionCrafting.Lack> craftLack(String requested, int count, List<PlannedAction> chain) {
            return CompletableFuture.completedFuture(new CompanionCrafting.Lack(Items.COAL, true, false));
        }
        @Override public boolean cancelled() { return false; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(IDLE); }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Expansion> expand(PlannedAction action) {
            var craft = new PlannedAction("craft_item", 0, 16, TORCH);
            var verify = new PlannedAction("verify_item", 0, 16, TORCH);
            return CompletableFuture.completedFuture(!TORCH.equals(action.item()) ? new Expansion(List.of(), "Рядом не вижу, где взять «Обсидиан».")
                    : crafted ? steps(verify) : mined ? steps(craft, verify) : steps(new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore"), craft, verify));
        }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            if (action.type().equals("craft_item") && !refused) { refused = true; return CompletableFuture.completedFuture(new Attempt(CompanionActionResult.shortage(TORCH_REFUSAL), false)); }
            mined |= action.type().equals("mine_ore");
            crafted |= action.type().equals("craft_item");
            return CompletableFuture.completedFuture(new Attempt(CompanionActionResult.ok("Готово."), true));
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void craftShortageSaysNoNumberNoStepCarries(GameTestHelper h) {
        // The planner refuses (no spider about for the string), nothing of it in the bag: the name alone, no count and no «не знаю, как сделать лук».
        var bow = List.of(new PlannedAction("craft_item", 0, 1, "minecraft:bow"));
        var refused = new LackPort("Не могу сделать «Лук»: не хватает «Нить». Материалы сохранены.", new CompanionCrafting.Lack(Items.STRING, false, false),
                new Expansion(List.of(), "Не знаю, где взять «Лук»: копать, охотиться, плавить и крафтить его я не умею."), Map.of());
        String spoken = CompanionDialogue.summarize(bow, CompanionPlanRunner.run(bow, refused).join().report());
        h.assertTrue(spoken.equals("Не хватает «" + CompanionDialogue.itemName(STRING) + "».") && !spoken.contains("Не знаю"), spoken);
        // The coal is lacked but no step of the chain brings it (it cuts wood now): the coal is named without a number, the old reason after it.
        var torches = List.of(new PlannedAction("craft_item", 0, 16, TORCH));
        var other = new LackPort(TORCH_REFUSAL, new CompanionCrafting.Lack(Items.COAL, true, false),
                steps(new PlannedAction("gather_wood", 0, 1, ""), new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("verify_item", 0, 16, TORCH)), Map.of(COAL, 1));
        String report = CompanionPlanRunner.run(torches, other).join().report();
        String said = CompanionDialogue.summarize(torches, report);
        h.assertTrue(report.contains("План остановлен: Не хватает «" + CompanionDialogue.itemName(COAL) + "». ") && !said.contains("нужно ещё") && !said.contains("у меня"), said + " | " + report);
        h.assertTrue(report.contains(CompanionPlanRunner.NO_TREE), "The wood search's mark is gone from the report: " + report);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void craftShortageReachesPartAndChainLines(GameTestHelper h) {
        // The plan goes on after the craft given up: «Не вышло» names what was missing.
        var plan = List.of(new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("follow", 0, 1));
        var port = new LackPort(TORCH_REFUSAL, new CompanionCrafting.Lack(Items.COAL, true, false),
                steps(new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore"), new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("verify_item", 0, 16, TORCH)), Map.of());
        String spoken = CompanionDialogue.summarize(plan, CompanionPlanRunner.run(plan, port).join().report());
        String part = "Не вышло: «" + CompanionDialogue.itemName(TORCH) + "» — не хватает «" + CompanionDialogue.itemName(COAL) + "»: нужно ещё 4.";
        h.assertTrue(spoken.contains(part) && !spoken.contains("материал"), spoken);
        // A craft refused inside a chain says what it lacked, as it is; the bare «не хватает материалов» is still the general line.
        var one = List.of(new PlannedAction("craft_item", 0, 16, TORCH));
        String chain = CompanionDialogue.summarize(one, "План остановлен: Не могу сделать «Факел»: не хватает «Уголь». Материалы сохранены.");
        h.assertTrue(chain.equals("Не могу сделать «Факел»: не хватает «Уголь»."), chain);
        String bare = CompanionDialogue.summarize(List.of(new PlannedAction("craft_item", 0, 1, "minecraft:iron_sword")), "План остановлен: Не хватает материалов.");
        h.assertTrue(bare.equals("На всё пока не хватает материалов."), bare);
        h.succeed();
    }

    /** The lookup of the lack fails (the player gone, a timeout): the plain reason is said, no prefix, and the plan ends as before. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void craftShortageLookupFailedSaysThePlainReason(GameTestHelper h) {
        var torches = List.of(new PlannedAction("craft_item", 0, 16, TORCH));
        var port = new LackPort(TORCH_REFUSAL, null,
                steps(new PlannedAction("mine_ore", 0, 4, "minecraft:coal_ore"), new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("verify_item", 0, 16, TORCH)), Map.of()) {
            @Override public CompletableFuture<CompanionCrafting.Lack> craftLack(String requested, int count, List<PlannedAction> chain) {
                return CompletableFuture.failedFuture(new IllegalStateException("Компаньон выгружен из мира."));
            }
        };
        var outcome = CompanionPlanRunner.run(torches, port).join();
        h.assertTrue(outcome.report().contains("План остановлен: Руды рядом нет.") && !outcome.report().contains("Не хватает"), outcome.report());
        h.succeed();
    }

    /** The real planner and the real craft: two logs, no trees, sixteen oak planks asked for. The logs are kept and the two missing oak logs are said, by name: no other log makes oak planks. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void planksShortOfLogsSayHowManyLogs(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        // Trees of the tests beside this one, walled off, are not to be looked at for twelve hundred ticks.
        companion.setSearchRadius(16);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 2));
        var plan = List.of(new PlannedAction("craft_item", 0, 16, "minecraft:oak_planks"));
        var run = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-craft-shortage", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            String line = OAK_LOG_SHORT + ": нужно ещё 2, у меня 2.";
            String spoken = CompanionDialogue.summarize(plan, report);
            h.assertTrue(report.contains(line) && report.contains(OAK_NONE), report);
            h.assertTrue(spoken.startsWith(line), spoken);
            h.assertTrue(count(companion, Items.OAK_LOG) == 2, "The logs were spent: " + companion.getStoredItemsSummary());
        });
    }

    /** Task 148, review of #397: a bench by, an empty bag, no trees, one fence gate: the four planks of one log are the sticks and the gate, so one log is the lack. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void gateShortOfLogsCountsLeftoverPlanks(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setSearchRadius(16);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        var plan = List.of(new PlannedAction("craft_item", 0, 1, "minecraft:oak_fence_gate"));
        var run = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-gate-shortage", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(report.contains(OAK_LOG_SHORT + ": нужно ещё 1.") && report.contains(OAK_NONE), report);
        });
    }

    /** The same gate with the one log in the bag is made, no tree needed. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void gateFromOneLogIsMade(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setSearchRadius(16);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 1));
        var plan = List.of(new PlannedAction("craft_item", 0, 1, "minecraft:oak_fence_gate"));
        var run = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-gate-one-log", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.OAK_FENCE_GATE) == 1, "No gate: " + companion.getStoredItemsSummary() + " | " + run.join().report());
        });
    }

    private static final String OAK_LOG_SHORT = "Не хватает «" + CompanionDialogue.itemName("minecraft:oak_log") + "»";
    /** A search for one wood says which it did not find, not the line of «no tree at all». */
    private static final String OAK_NONE = "Дуба рядом не нашёл.";

    /**
     * Review of #397: a bench by, no trees, four birch planks in the bag. An oak door takes oak planks, so the birch ones do not count:
     * two oak logs are lacking (task 153: the planner counts by the wood, so the number is said).
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void otherPlanksInTheBagDoNotCountForAnOakDoor(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"), "gametest-door-birch", counted(OAK_LOG_SHORT + ": нужно ещё 2."), new ItemStack(Items.BIRCH_PLANKS, 4));
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void otherPlanksInTheBagDoNotCountForOakPlanks(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 8, "minecraft:oak_planks"), "gametest-planks-birch", counted(OAK_LOG_SHORT + ": нужно ещё 2."), new ItemStack(Items.BIRCH_PLANKS, 4));
    }

    /** The control: four oak planks are oak planks, the door lacks two more, one log, and it is said. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void samePlanksInTheBagKeepTheCountOfLogs(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"), "gametest-door-oak", counted(OAK_LOG_SHORT + ": нужно ещё 1."), new ItemStack(Items.OAK_PLANKS, 4));
    }

    /**
     * A ladder is sticks, and sticks take any planks: two oak and one birch are three of the four a ladder wants, so one more, one log, whatever the kinds
     * (an axe in the bag: no tool to get first). A chest, sticks and wooden tools do not come here: a work of their own gets their wood.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void anyPlanksRecipeKeepsTheCountWithMixedPlanks(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:ladder"), "gametest-ladder-mixed", counted("Не хватает брёвен: нужно ещё 1."),
                new ItemStack(Items.OAK_PLANKS, 2), new ItemStack(Items.BIRCH_PLANKS, 1), new ItemStack(Items.WOODEN_AXE));
    }

    /** Oak wood is made of oak logs and no planks at all: planks carried by the way change nothing, a count of oak logs is still said. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void logOnlyRecipeKeepsTheCountWithPlanksCarried(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 3, "minecraft:oak_wood"), "gametest-wood-planks", counted(OAK_LOG_SHORT + ": нужно ещё "),
                new ItemStack(Items.BIRCH_PLANKS, 2));
    }

    /**
     * Logs of another kind in the bag: the chain for oak wood chops oak logs by name, four of them, and four oak logs make it, so four is said; the two
     * birch logs are not counted in it.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void otherLogsInTheBagAreNotCountedForOakWood(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 3, "minecraft:oak_wood"), "gametest-wood-birch", counted(OAK_LOG_SHORT + ": нужно ещё 4."),
                new ItemStack(Items.BIRCH_LOG, 2), new ItemStack(Items.WOODEN_AXE));
    }

    /**
     * Review of #397, round 3: a ladder takes any planks, so a birch log in the bag is a log that serves: the count is said (one more, the birch log is
     * four of the eight planks' worth), and the species the search tried first (oak) is not named.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void anyWoodRecipeKeepsTheCountWithALogOfAnotherKind(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 6, "minecraft:ladder"), "gametest-ladder-birch-log",
                (t, report) -> t.assertTrue(report.contains("План остановлен: Не хватает брёвен: нужно ещё 1.") && !report.contains(CompanionDialogue.itemName("minecraft:oak_log")), report),
                new ItemStack(Items.BIRCH_LOG, 1), new ItemStack(Items.WOODEN_AXE));
    }

    /** A barrel takes any planks (and slabs of any): planks of another kind do not unsay the count. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void barrelFromOtherPlanksKeepsTheCountOfLogs(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:barrel"), "gametest-barrel-birch",
                (t, report) -> t.assertTrue(report.contains("План остановлен: Не хватает брёвен: нужно ещё ") && !report.contains(CompanionDialogue.itemName("minecraft:oak_log")), report),
                new ItemStack(Items.BIRCH_PLANKS, 6), new ItemStack(Items.WOODEN_AXE));
    }

    /**
     * A furnace takes any of the stone family: blackstone and cobblestone in the bag and the two cobblestone a chain would dig make it, one does not.
     * A furnace short of stone never becomes «добудь» (the craft prepares and digs the stone itself), so the server's lookup is asked directly.
     */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void anyStoneRecipeIsMadeWithTheDugCobblestone(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.BLACKSTONE, 3));
        companion.setItem(1, new ItemStack(Items.COBBLESTONE, 3));
        var two = CompanionCrafting.lack(companion, "minecraft:furnace", 1, lacked -> List.of(new ItemStack(Items.COBBLESTONE, 2)));
        var one = CompanionCrafting.lack(companion, "minecraft:furnace", 1, lacked -> List.of(new ItemStack(Items.COBBLESTONE, 1)));
        h.assertTrue(two != null && two.item() == Items.COBBLESTONE && two.made() && one != null && !one.made(), "Lookup: " + two + " " + one);
        h.succeed();
    }

    /** The line the player hears for the wall: it takes cobblestone only, so all six are lacking whatever blackstone he has, through the plan runner. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void wallWithBlackstoneInTheBagCountsTheCobblestone(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:cobblestone_wall"), "gametest-wall-blackstone",
                counted("Не хватает булыжника: нужно ещё 6."), new ItemStack(Items.BLACKSTONE, 3));
    }

    /** No coal ore and no trees about: neither coal nor charcoal, and the coal is still what is named and counted. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void torchesWithNeitherCoalNorTreesCountTheCoal(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 8, TORCH), "gametest-torch-no-coal", counted("Не хватает «" + CompanionDialogue.itemName(COAL) + "»: нужно ещё 2."),
                new ItemStack(Items.OAK_PLANKS, 12), new ItemStack(Items.WOODEN_PICKAXE), new ItemStack(Items.WOODEN_AXE));
    }

    /** Stone is smelted of cobblestone, and he has no wood for the pickaxe: the stone is counted, though the smelt step names the cobblestone. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void stoneBricksWithNoPickaxeCountTheStone(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 16, "minecraft:stone_bricks"), "gametest-bricks-no-stone",
                counted("Не хватает «" + CompanionDialogue.itemName("minecraft:stone") + "»: нужно ещё 16."));
    }

    /** A blast furnace is eight cobblestone for the furnace in it and three for its smooth stone: the three are dug once, not counted again as they are smelted. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void blastFurnaceCountsItsCobblestoneOnce(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:blast_furnace"), "gametest-blast-no-stone",
                counted("Не хватает булыжника: нужно ещё 11."), new ItemStack(Items.IRON_INGOT, 5));
    }

    private static final String BLACKSTONE_LACK = "Не хватает «" + CompanionDialogue.itemName("minecraft:blackstone") + "».";

    /**
     * Review of #397, round 4: blackstone is in the stone family, but the chain digs cobblestone, which a blackstone wall does not take: the stone
     * is named, never «булыжника» and never a number, with the bag empty and with some blackstone in it.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void blackstoneWallWithAnEmptyBagNamesTheBlackstone(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 6, "minecraft:blackstone_wall"), "gametest-blackstone-empty",
                (t, report) -> t.assertTrue(report.contains("План остановлен: " + BLACKSTONE_LACK) && !report.contains("булыжника") && !report.contains("нужно ещё"), report));
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void blackstoneWallWithSomeBlackstoneNamesTheBlackstone(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 6, "minecraft:blackstone_wall"), "gametest-blackstone-some",
                (t, report) -> t.assertTrue(report.contains("План остановлен: " + BLACKSTONE_LACK) && !report.contains("булыжника") && !report.contains("нужно ещё"), report),
                new ItemStack(Items.BLACKSTONE, 3));
    }

    /**
     * One oak log and four birch planks: the birch ones are no oak, so one more oak log is lacking.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void oneKindOrderWithAMixedBagCountsItsOwnWood(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"), "gametest-door-mixed",
                counted(OAK_LOG_SHORT + ": нужно ещё 1, у меня 1."),
                new ItemStack(Items.OAK_LOG, 1), new ItemStack(Items.BIRCH_PLANKS, 4), new ItemStack(Items.WOODEN_AXE));
    }

    /** The nether's stems are logs of a kind no tree here gives: the stems are named and counted, never «брёвна». */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void crimsonDoorDoesNotCountOverworldLogs(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:crimson_door"), "gametest-door-crimson",
                (t, report) -> t.assertTrue(report.contains(CompanionDialogue.itemName("minecraft:crimson_stem") + "»: нужно ещё 2.") && !report.contains("брёвен"), report));
    }

    /**
     * Review of #397, round 4: the bag changes between the refusal and the give-up. An oak door, an empty bag, only a birch tree about: the chain chops
     * one birch log and finds no more. The count is judged against the bag then: a birch log is no log for this door, two oak logs are lacking.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void bagChangedByTheChainIsJudgedAtGiveUp(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setSearchRadius(16);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        var server = h.getLevel().getServer();
        var real = new CompanionServerPlanPort(new CompanionPlanScheduler(server), companion.getOwnerId(), "gametest-door-birch-chain", () -> false);
        var plan = List.of(new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"));
        var run = CompanionPlanRunner.run(plan, new CompanionPlanRunner.Port() {
            @Override public String trace() { return real.trace(); }
            @Override public boolean cancelled() { return real.cancelled(); }
            @Override public CompletableFuture<State> state(PlannedAction action) { return real.state(action); }
            @Override public CompletableFuture<Void> pause(int seconds) { return real.pause(seconds); }
            @Override public CompletableFuture<Integer> carried(String item) { return real.carried(item); }
            @Override public CompletableFuture<CompanionCrafting.Lack> craftLack(String requested, int count, List<PlannedAction> chain) { return real.craftLack(requested, count, chain); }
            @Override public CompletableFuture<Expansion> expand(PlannedAction action) { return real.expand(action); }
            @Override public CompletableFuture<Attempt> run(PlannedAction action) {
                if (!action.type().equals("gather_wood")) return real.run(action);
                return CompletableFuture.supplyAsync(() -> {
                    companion.setItem(0, new ItemStack(Items.BIRCH_LOG, 1));
                    return new Attempt(CompanionActionResult.noTree("Не нашёл доступного дерева рядом."), true);
                }, server);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(report.contains("План остановлен: " + OAK_LOG_SHORT + ": нужно ещё 2."), report);
            h.assertTrue(count(companion, Items.BIRCH_LOG) == 1, "The bag was spent: " + companion.getStoredItemsSummary());
        });
    }

    /**
     * Review of #397, round 5: no bench about, so the craft's refusal was the bench's (four planks of the first kind, oak) and not the door's. Two birch
     * planks and a birch door: the door's own material is the lack, never the oak log of a bench.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void noBenchByNamesTheOrdersOwnLog(GameTestHelper h) {
        shortageWith(h, false, new PlannedAction("craft_item", 0, 1, "minecraft:birch_door"), "gametest-door-no-bench",
                (t, report) -> t.assertTrue(report.contains("План остановлен: Не хватает «" + CompanionDialogue.itemName("minecraft:birch_log") + "»: нужно ещё 2.")
                        && !report.contains(CompanionDialogue.itemName("minecraft:oak_log")), report),
                new ItemStack(Items.BIRCH_PLANKS, 2));
    }

    /**
     * Review of #397, round 7: no bench by, six oak planks. They are the door's, so only the bench is lacking, and a log of any wood makes it
     * (task 153: the bench takes the spare wood).
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void noBenchSixOakPlanksLacksALogOfAnyWoodForTheBench(GameTestHelper h) {
        shortageWith(h, false, new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"), "gametest-door-no-bench-oak",
                counted("Не хватает брёвен: нужно ещё 1."), new ItemStack(Items.OAK_PLANKS, 6));
    }

    /**
     * Review of #397, round 6: a bench by, an empty bag, no trees, an oak door. The planner lacks oak logs, and no other log makes oak planks: the
     * species is named, never the «брёвен» of an order that takes any. The number is the chain's haul: the two logs of the six planks.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void emptyBagDoorNamesTheOakLog(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"), "gametest-door-empty",
                (t, report) -> t.assertTrue(report.contains("План остановлен: " + OAK_LOG_SHORT + ": нужно ещё 2.") && !report.contains("брёвен"), report));
    }

    /**
     * Review of #397, round 6: four oak planks and a bench by; the chain's wood brings the rest of the planks and then the search ends for want of a
     * tree. Nothing is missing then, so no «Не хватает» is said (the bench is not made again and does not stand for a lack).
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void giveUpForAnotherReasonWithTheMaterialInTheBagSaysNoLack(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setSearchRadius(16);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 4));
        var server = h.getLevel().getServer();
        var real = new CompanionServerPlanPort(new CompanionPlanScheduler(server), companion.getOwnerId(), "gametest-door-not-a-lack", () -> false);
        var plan = List.of(new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"));
        var run = CompanionPlanRunner.run(plan, new CompanionPlanRunner.Port() {
            @Override public String trace() { return real.trace(); }
            @Override public boolean cancelled() { return real.cancelled(); }
            @Override public CompletableFuture<State> state(PlannedAction action) { return real.state(action); }
            @Override public CompletableFuture<Void> pause(int seconds) { return real.pause(seconds); }
            @Override public CompletableFuture<Integer> carried(String item) { return real.carried(item); }
            @Override public CompletableFuture<CompanionCrafting.Lack> craftLack(String requested, int count, List<PlannedAction> chain) { return real.craftLack(requested, count, chain); }
            @Override public CompletableFuture<Expansion> expand(PlannedAction action) { return real.expand(action); }
            @Override public CompletableFuture<Attempt> run(PlannedAction action) {
                if (!action.type().equals("gather_wood")) return real.run(action);
                return CompletableFuture.supplyAsync(() -> {
                    companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 8));
                    return new Attempt(CompanionActionResult.noTree("Не нашёл доступного дерева рядом."), true);
                }, server);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(report.contains("План остановлен: ") && !report.contains("Не хватает"), report);
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 8, "The bag was spent: " + companion.getStoredItemsSummary());
        });
    }

    /** No bench about, an empty bag, a cobblestone wall: the six cobblestone are the lack, not the log of a bench. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void noBenchByNamesTheWallsStone(GameTestHelper h) {
        shortageWith(h, false, new PlannedAction("craft_item", 0, 6, "minecraft:cobblestone_wall"), "gametest-wall-no-bench",
                (t, report) -> t.assertTrue(report.contains("План остановлен: Не хватает булыжника") || report.contains("План остановлен: Не хватает «" + CompanionDialogue.itemName("minecraft:cobblestone") + "»"), report));
    }

    /** A stripped oak log is an oak log for oak planks: the door lacks one oak log more, and that is said. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void strippedLogOfTheSameKindKeepsTheCount(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:oak_door"), "gametest-door-stripped", counted(OAK_LOG_SHORT + ": нужно ещё 1."),
                new ItemStack(Items.STRIPPED_OAK_LOG, 1));
    }

    /** Redstone the chain gets by ore blocks, which give several each: no count is honest, the material is named. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void compassWithoutRedstoneNamesTheRedstone(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 1, "minecraft:compass"), "gametest-compass-redstone",
                named("Не хватает «" + CompanionDialogue.itemName("minecraft:redstone") + "»."), new ItemStack(Items.IRON_INGOT, 4));
    }

    /** A blackstone wall takes blackstone only: cobblestone in the bag, or dug, does not make it, so no number. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void blackstoneWallWithCobblestoneNamesTheBlackstone(GameTestHelper h) {
        shortageWith(h, new PlannedAction("craft_item", 0, 6, "minecraft:blackstone_wall"), "gametest-blackstone-cobble",
                (t, report) -> t.assertTrue(report.contains("План остановлен: " + BLACKSTONE_LACK) && !report.contains("булыжника") && !report.contains("нужно ещё"), report),
                new ItemStack(Items.COBBLESTONE, 6));
    }

    private static java.util.function.BiConsumer<GameTestHelper, String> named(String line) {
        return (h, report) -> h.assertTrue(report.contains("План остановлен: " + line) && !report.contains("нужно ещё"), report);
    }

    private static java.util.function.BiConsumer<GameTestHelper, String> counted(String line) {
        return (h, report) -> h.assertTrue(report.contains("План остановлен: " + line), report);
    }

    /** A bench by, no trees about, the bag as given: the craft is refused, gets nothing, and the report is judged; the bag is not spent (a tool is only there to be held). */
    private static void shortageWith(GameTestHelper h, PlannedAction craft, String trace, java.util.function.BiConsumer<GameTestHelper, String> judge, ItemStack... bag) {
        shortageWith(h, true, craft, trace, judge, bag);
    }

    private static void shortageWith(GameTestHelper h, boolean bench, PlannedAction craft, String trace, java.util.function.BiConsumer<GameTestHelper, String> judge, ItemStack... bag) {
        CompanionEntity companion = spawn(h);
        companion.setSearchRadius(16);
        if (bench) h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        for (int slot = 0; slot < bag.length; slot++) companion.setItem(slot, bag[slot].copy());
        var plan = List.of(craft);
        var run = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), trace, () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            judge.accept(h, report);
            h.assertTrue(CompanionDialogue.summarize(plan, report).toLowerCase().contains("не хватает"), "Not spoken: " + CompanionDialogue.summarize(plan, report));
            for (ItemStack kept : bag) if (kept.isStackable()) h.assertTrue(count(companion, kept.getItem()) == kept.getCount(), "The bag was spent: " + companion.getStoredItemsSummary());
        });
    }

    private static final String TORCH_REFUSAL = "Не могу сделать «Факел»: не хватает «Уголь». Материалы сохранены.";

    private static Expansion steps(PlannedAction... steps) { return new Expansion(List.of(steps), null); }

    /**
     * The first craft is refused for want of material with the given words (not started); every plan of the obtain is the same chain, the ore
     * and the trees are not there, the server names the given lack, and the bag holds what the map says.
     */
    private static class LackPort implements CompanionPlanRunner.Port {
        private final CompanionActionResult refusal;
        private final CompanionCrafting.Lack lack;
        private final Expansion chain;
        private final Map<String, Integer> bag;
        private boolean refused;
        LackPort(String refusal, CompanionCrafting.Lack lack, Expansion chain, Map<String, Integer> bag) {
            this.refusal = CompanionActionResult.shortage(refusal); this.lack = lack; this.chain = chain; this.bag = bag;
        }
        @Override public CompletableFuture<CompanionCrafting.Lack> craftLack(String requested, int count, List<PlannedAction> chain) { return CompletableFuture.completedFuture(lack); }
        @Override public String trace() { return "gametest-lack"; }
        @Override public boolean cancelled() { return false; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(IDLE); }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Integer> carried(String item) { return CompletableFuture.completedFuture(bag.getOrDefault(item, 0)); }
        @Override public CompletableFuture<Expansion> expand(PlannedAction action) { return CompletableFuture.completedFuture(chain); }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            if (action.type().equals("craft_item") && !refused) { refused = true; return CompletableFuture.completedFuture(new Attempt(refusal, false)); }
            CompanionActionResult result = switch (action.type()) {
                case "mine_ore" -> CompanionActionResult.failed("Руды рядом нет.");
                case "gather_wood" -> CompanionActionResult.noTree("Не нашёл доступного дерева рядом.");
                default -> CompanionActionResult.ok("Готово.");
            };
            return CompletableFuture.completedFuture(new Attempt(result, true));
        }
    }

    private static int count(CompanionEntity companion, Item item) {
        int total = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) total += companion.getItem(slot).getCount();
        return total;
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setFollowing(false);
        return companion;
    }
}
