package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * «Всё» of one thing: a count of 0 on craft_item, give_items and take_items. A craft of all the bag allows is made a stack
 * a step and gathers nothing; a hand-over and a take move all of that thing and say the true number.
 * Every test with a bench or a chest has a batch of its own: the tests of one batch run side by side and within reach.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWholeStockTests {
    private static final int EVERY = PlannedAction.ALL_CARRIED;

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void zeroIsEverythingForCraftGiveAndTakeOnly(GameTestHelper h) {
        String[][] taken = {{"craft_item", "minecraft:oak_planks"}, {"give_items", "minecraft:iron_ingot"}, {"give_items", "food"},
                {"give_items", "logs"}, {"give_items", "all"}, {"take_items", "minecraft:iron_ingot"}, {"take_items", "logs"},
                {"take_items", "stone"}, {"take_items", "food"}, {"take_items", "all"}};
        for (String[] step : taken) {
            var plan = decode(step[0], step[1], EVERY);
            h.assertTrue(plan != null && plan.size() == 1 && plan.getFirst().count() == ("all".equals(step[1]) && "give_items".equals(step[0]) ? 1 : EVERY),
                    "Zero refused or changed: " + step[0] + " " + step[1] + " " + plan);
        }
        String[][] refused = {{"gather_wood", ""}, {"mine_ore", "minecraft:iron_ore"}, {"equip_item", "minecraft:iron_sword"}, {"take_items", ""},
                {"place_block", "minecraft:chest"}};
        for (String[] step : refused) h.assertTrue(decode(step[0], step[1], EVERY) == null, "Zero taken for " + step[0] + " " + step[1]);
        h.assertTrue(decode("craft_item", "minecraft:oak_planks", -1) == null, "A negative count was taken");
        // No number is one piece, as it was; food is all there is up to a stack.
        for (String type : List.of("craft_item", "give_items", "take_items"))
            h.assertTrue(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"" + type + "\",\"item\":\"minecraft:oak_planks\"}]"))
                    .getFirst().count() == 1, type + " without a number is not one");
        h.assertTrue(OpenRouterClient.planTool().toString().contains("0 — всё"), "The schema does not say what zero is");
        h.succeed();
    }

    /** Only the player's «всё», said of this step, makes it everything: a craft must not eat things for a number that was not said. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyTheWordsMakeItEverything(GameTestHelper h) {
        expect(h, "из всех брёвен сделай доски", "craft_item", "minecraft:oak_planks", 1, EVERY);
        expect(h, "Переработай все брёвна в доски", "craft_item", "minecraft:oak_planks", 64, EVERY);
        expect(h, "сделай из всего дерева палки", "craft_item", "minecraft:stick", 4, EVERY);
        expect(h, "Олег, отдай всё железо", "give_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "отдай мне всю еду", "give_items", "food", 64, EVERY);
        expect(h, "железо отдай всё", "give_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "забери всё железо из сундука", "take_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "забери железо из сундука, всё, что есть", "take_items", "minecraft:iron_ingot", 1, EVERY);
        expect(h, "принеси мне весь уголь", "give_items", "minecraft:coal", 1, EVERY);
        // A zero from the model with no such word is the ordinary count of a missing number.
        expect(h, "сделай доски", "craft_item", "minecraft:oak_planks", EVERY, 1);
        expect(h, "дай еды", "give_items", "food", EVERY, 64);
        // «Всё» that is not about this step.
        for (String words : List.of("всё, сделай мне кирку", "Олег, всё. Сделай мне кирку", "сделай кирку и всё", "сделай кирку, это всё",
                "всё равно сделай кирку", "сделай мне всё что нужно для кирки", "сделай мне всё, что надо для кирки", "сделай всё-таки кирку",
                "сделай кирку для всех", "весь день прошу: сделай кирку", "всё, теперь сделай кирку", "мы все ждём, сделай кирку", "сделай кирку, сделай всё сам"))
            expect(h, words, "craft_item", "minecraft:stone_pickaxe", 1, 1);
        expect(h, "отдай 5 железа, и всё", "give_items", "minecraft:iron_ingot", 5, 5);
        expect(h, "не отдавай всё железо", "give_items", "minecraft:iron_ingot", 1, 1);
        // The «всё» of the take is not the craft's beside it.
        var both = apply("забери всё из сундука и сделай кирку", List.of(step("take_items", "all", 1), step("craft_item", "minecraft:stone_pickaxe", 1)));
        h.assertTrue(both.get(1).count() == 1, "The take's «всё» made the craft everything: " + both);
        // Two such steps: which one «всё» is of is left to the model, and its zeros are kept.
        var two = apply("сделай все доски и все палки", List.of(step("craft_item", "minecraft:oak_planks", EVERY), step("craft_item", "minecraft:stick", EVERY)));
        h.assertTrue(two.stream().allMatch(action -> action.count() == EVERY), "The model's zeros were lost: " + two);
        var one = apply("сделай доски и все палки", List.of(step("craft_item", "minecraft:oak_planks", 4), step("craft_item", "minecraft:stick", 4)));
        h.assertTrue(one.stream().allMatch(action -> action.count() == 4), "One of two steps was chosen for him: " + one);
        h.succeed();
    }

    /** «Из всех брёвен сделай доски»: every log of the bag, the model's one piece notwithstanding, and not one new log. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_planks")
    public static void everyLogInTheBagBecomesPlanks(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 20));
        BlockPos tree = new BlockPos(12, 1, 8);
        h.setBlock(tree, Blocks.OAK_LOG);
        var steps = apply("из всех брёвен сделай доски", List.of(step("craft_item", "minecraft:oak_planks", 1)));
        var run = run(h, companion, steps, "planks");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 80 && count(companion, Items.OAK_LOG) == 0,
                    "Not 80 planks of 20 logs: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertBlockPresent(Blocks.OAK_LOG, tree);
            String said = CompanionDialogue.summarize(steps, report);
            h.assertTrue(report.contains("Скрафтил всего 80") && said.contains("80"), "The number is not said: " + said + " / " + report);
        });
    }

    /**
     * Ten stacks are the most, and they are not planned in one tick: at most a stack appears in a tick, a few ticks apart.
     * The worst tick of the craft is written to the log.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "wholestock_pace")
    public static void theStacksAreMadeOneAtATime(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        for (int slot = 0; slot < 3; slot++) companion.setItem(slot, new ItemStack(Items.OAK_LOG, 64));
        companion.setItem(3, new ItemStack(Items.OAK_LOG, 8));
        var pace = new Pace(h, companion, Items.OAK_PLANKS, "planks to the cap");
        var run = run(h, companion, List.of(step("craft_item", "minecraft:oak_planks", EVERY)), "pace");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 640 && count(companion, Items.OAK_LOG) == 40,
                    "Not ten stacks of 160 logs: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(report.contains("Скрафтил всего 640") && report.contains("640 не делаю"), "The limit is not said: " + report);
            pace.check(10);
        });
    }

    /** 400 planks are 50 chests: the stack of 64 does not come out, and smaller ones are tried a tick each, down to the last chest. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "wholestock_chests")
    public static void whatAStackCannotMakeIsMadeInSmallerOnes(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 64));
        companion.setItem(1, new ItemStack(Items.OAK_LOG, 36));
        var pace = new Pace(h, companion, Items.CHEST, "chests of 100 logs");
        var run = run(h, companion, List.of(step("craft_item", "minecraft:chest", EVERY)), "chests");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.CHEST) == 50 && count(companion, Items.OAK_LOG) == 0 && count(companion, Items.OAK_PLANKS) == 0,
                    "Not 50 chests of 100 logs: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(report.contains("Скрафтил всего 50"), "The number is not said: " + report);
            pace.check(3);
        });
    }

    /** Nothing to make it of is an ordinary refusal: not the shortage the runner answers by going to gather. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_nothing")
    public static void nothingToCraftIsAnOrdinaryRefusal(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        BlockPos tree = new BlockPos(12, 1, 8);
        h.setBlock(tree, Blocks.OAK_LOG);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        var order = CompanionEvents.executeAction(owner, "craft_item", "minecraft:oak_planks", EVERY);
        h.assertTrue(order.success(), "Not accepted as work: " + order.message());
        long work = companion.activeWorkId();
        h.succeedWhen(() -> {
            var result = companion.workResult(work);
            h.assertTrue(result != null, "Still working: " + companion.getLastTaskResult());
            h.assertTrue(!result.success() && result.status() == CompanionActionResult.Status.FAILED, "Not a plain refusal: " + result.status() + " " + result.message());
            h.assertBlockPresent(Blocks.OAK_LOG, tree);
            h.assertTrue(count(companion, Items.OAK_PLANKS) == 0 && count(companion, Items.OAK_LOG) == 0, "Something appeared: " + companion.getStoredItemsSummary());
        });
    }

    /** «Всё» of an iron tool is made of the ingots carried: no ore is dug for it, unlike «сделай меч». */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_iron_none")
    public static void everySwordIsNoReasonToMine(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        BlockPos ore = new BlockPos(12, 1, 8);
        h.setBlock(ore, Blocks.IRON_ORE);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(1, new ItemStack(Items.STICK, 4));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:iron_sword", EVERY)), "no-iron");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(run.join().report().contains("План остановлен"), "Not refused: " + run.join().report());
            h.assertBlockPresent(Blocks.IRON_ORE, ore);
            h.assertTrue(count(companion, Items.IRON_SWORD) == 0 && count(companion, Items.STICK) == 4, "Something was made: " + companion.getStoredItemsSummary());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "wholestock_iron_swords")
    public static void everyIngotCarriedBecomesSwords(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(9, 1, 8), Blocks.CRAFTING_TABLE);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        companion.setItem(1, new ItemStack(Items.STICK, 4));
        var run = run(h, companion, List.of(step("craft_item", "minecraft:iron_sword", EVERY)), "swords");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            h.assertTrue(carried(companion, Items.IRON_SWORD) == 2 && count(companion, Items.IRON_INGOT) == 1,
                    "Not two swords of five ingots: " + companion.getStoredItemsSummary() + " / " + run.join().report());
        });
    }

    /** «Отдай всё железо»: every ingot of the bag, nothing else. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_give")
    public static void everyIngotIsHandedOver(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 10));
        companion.setItem(2, new ItemStack(Items.IRON_INGOT, 30));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var steps = apply("отдай всё железо", List.of(step("give_items", "minecraft:iron_ingot", 1)));
        var run = run(h, companion, steps, "give-iron");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 0 && count(companion, Items.OAK_PLANKS) == 10
                    && companion.getMainHandItem().is(Items.STONE_SWORD), "Not the iron alone: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(received(h, companion, Items.IRON_INGOT) == 94, "Not 94 at the player: " + received(h, companion, Items.IRON_INGOT));
            h.assertTrue(CompanionDialogue.summarize(steps, report).contains("94"), "The number is not said: " + CompanionDialogue.summarize(steps, report));
        });
    }

    /** «Отдай все кирки»: the bag's pickaxes; the one he works with stays in his hand while the bag had one to give. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "wholestock_tools")
    public static void theWorkingToolInHandStays(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        var first = run(h, companion, List.of(step("give_items", "minecraft:iron_pickaxe", EVERY)), "give-picks");
        var second = new java.util.ArrayList<CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.succeedWhen(() -> {
            h.assertTrue(first.isDone(), "The plan still runs: " + companion.getLastTaskResult());
            if (second.isEmpty()) {
                h.assertTrue(count(companion, Items.IRON_PICKAXE) == 0 && companion.getMainHandItem().is(Items.IRON_PICKAXE),
                        "The hand's pickaxe was given, or the bag's kept: " + companion.getStoredItemsSummary() + " / " + first.join().report());
                // With none left in the bag the order is of the one in hand, as «отдай кирку» is.
                second.add(run(h, companion, List.of(step("give_items", "minecraft:iron_pickaxe", EVERY)), "give-last-pick"));
            }
            h.assertTrue(second.getFirst().isDone(), "The second plan still runs");
            h.assertTrue(companion.getMainHandItem().isEmpty() && received(h, companion, Items.IRON_PICKAXE) == 3,
                    "Not the last pickaxe too: " + second.getFirst().join().report());
        });
    }

    /** «Забери всё железо из сундука»: every stack of it, the rest stays, the number is said. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_take")
    public static void everyIngotIsTakenFromTheChest(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(10, 1, 8), Blocks.CHEST);
        Container chest = (Container) h.getBlockEntity(new BlockPos(10, 1, 8));
        for (int slot = 0; slot < 3; slot++) chest.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
        chest.setItem(3, new ItemStack(Items.IRON_INGOT, 8));
        chest.setItem(4, new ItemStack(Items.GOLD_INGOT, 10));
        var steps = apply("забери всё железо из сундука", List.of(step("take_items", "minecraft:iron_ingot", 1)));
        var run = run(h, companion, steps, "take-iron");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 200 && count(companion, Items.GOLD_INGOT) == 0 && chest.getItem(4).getCount() == 10,
                    "Not all the iron alone: " + companion.getStoredItemsSummary() + " / " + report);
            h.assertTrue(!report.contains("План остановлен") && CompanionDialogue.summarize(steps, report).contains("200"),
                    "The number is not said: " + CompanionDialogue.summarize(steps, report) + " / " + report);
        });
    }

    /** One free cell for 200 ingots in a double chest: a stack is taken, and what stayed is said once, not once a half. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_take_full")
    public static void whatDidNotFitIsSaid(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        BlockPos left = new BlockPos(10, 1, 8), right = left.east();
        var state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        h.setBlock(left, state.setValue(ChestBlock.TYPE, ChestType.LEFT));
        h.setBlock(right, state.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        Container chest = (Container) h.getBlockEntity(left);
        for (int slot = 0; slot < 3; slot++) chest.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
        chest.setItem(3, new ItemStack(Items.IRON_INGOT, 8));
        for (int slot = 1; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        var steps = List.of(step("take_items", "minecraft:iron_ingot", EVERY));
        var run = run(h, companion, steps, "take-full");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 64, "Not the stack that fits: " + companion.getStoredItemsSummary() + " / " + report);
            String said = CompanionDialogue.summarize(steps, report);
            h.assertTrue(!report.contains("План остановлен") && said.contains("Забрал 64") && said.contains("136") && !said.contains("272"),
                    "What stayed is not said: " + said + " / " + report);
        });
    }

    /** «Всё» is not all there is while a chest with more of it stays shut: it is named with its reason. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "wholestock_take_shut")
    public static void theShutChestIsSaid(GameTestHelper h) {
        CompanionEntity companion = spawn(h);
        BlockPos open = new BlockPos(10, 1, 8), shut = new BlockPos(10, 1, 11);
        h.setBlock(open, Blocks.CHEST);
        h.setBlock(shut, Blocks.CHEST);
        h.setBlock(shut.above(), Blocks.STONE);
        ((Container) h.getBlockEntity(open)).setItem(0, new ItemStack(Items.IRON_INGOT, 12));
        ((Container) h.getBlockEntity(shut)).setItem(0, new ItemStack(Items.IRON_INGOT, 30));
        var run = run(h, companion, List.of(step("take_items", "minecraft:iron_ingot", EVERY)), "take-shut");
        h.succeedWhen(() -> {
            h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "The plan still runs: " + companion.getLastTaskResult());
            String report = run.join().report();
            h.assertTrue(count(companion, Items.IRON_INGOT) == 12 && report.contains("Забрал 12") && report.contains("сверху блок"),
                    "The shut chest is not said: " + companion.getStoredItemsSummary() + " / " + report);
        });
    }

    /** At most a stack of the product appears in one tick, a few ticks apart; the worst server tick of the craft goes to the log. */
    private static final class Pace {
        private final String what;
        private final GameTestHelper h;
        private int have, rises;
        private long lastRise = -100, closest = Long.MAX_VALUE, worstNanos;
        private int most;

        Pace(GameTestHelper h, CompanionEntity companion, Item product, String what) {
            this.h = h;
            this.what = what;
            var server = h.getLevel().getServer();
            h.onEachTick(() -> {
                int now = count(companion, product);
                // The tick just ended, and only while the craft goes on.
                if (companion.isGatheringTask()) worstNanos = Math.max(worstNanos, server.getTickTimesNanos()[Math.floorMod(server.getTickCount() - 1, 100)]);
                if (now > have) {
                    most = Math.max(most, now - have);
                    if (rises > 0) closest = Math.min(closest, h.getTick() - lastRise);
                    rises++;
                    lastRise = h.getTick();
                    have = now;
                }
            });
        }

        void check(int stacks) {
            com.mojang.logging.LogUtils.getLogger().info("Whole stock craft, {}: worst tick {} ms, {} stacks, closest {} ticks",
                    what, worstNanos / 1_000_000.0, rises, closest);
            h.assertTrue(most <= 64 && rises >= stacks && closest >= 4, "Not a stack at a time: most " + most + ", " + rises + " rises, closest " + closest);
        }
    }

    private static PlannedAction step(String type, String item, int count) { return new PlannedAction(type, 0, count, item); }

    private static List<PlannedAction> apply(String words, List<PlannedAction> steps) {
        return CompanionPlanRequirements.apply(words, new CompanionReply("Ок", steps)).actions();
    }

    /** The plan of one step after the words: its count. A «give it to me» step a rule added is not looked at. */
    private static void expect(GameTestHelper h, String words, String type, String item, int fromModel, int expected) {
        var plan = apply(words, List.of(step(type, item, fromModel)));
        var found = plan.stream().filter(action -> action.type().equals(type) && action.item().equals(item)).findFirst();
        h.assertTrue(found.isPresent() && found.get().count() == expected, "«" + words + "»: " + fromModel + " became " + plan + ", not " + expected);
    }

    private static List<PlannedAction> decode(String type, String item, int count) {
        try {
            return CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"" + type + "\",\"item\":\"" + item + "\",\"count\":" + count + "}]"));
        } catch (IllegalStateException refused) {
            return null;
        }
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity companion, List<PlannedAction> steps, String trace) {
        return CompanionPlanRunner.run(steps, new CompanionServerPlanPort(h.getLevel().getServer(), companion.getOwnerId(), "gametest-wholestock-" + trace, () -> false));
    }

    /** What reached the player: in his inventory or lying by him as a gift. */
    private static int received(GameTestHelper h, CompanionEntity companion, Item item) {
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        return owner.getInventory().countItem(item) + h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(8),
                e -> e.getItem().is(item) && e.getPersistentData().getBoolean("aicompanion:gift")).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static int count(CompanionEntity companion, Item item) {
        int total = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) total += companion.getItem(slot).getCount();
        return total;
    }

    /** The bag and the hands: a tool just made is taken into the hand. */
    private static int carried(CompanionEntity companion, Item item) {
        return count(companion, item) + (companion.getMainHandItem().is(item) ? 1 : 0) + (companion.getOffhandItem().is(item) ? 1 : 0);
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
