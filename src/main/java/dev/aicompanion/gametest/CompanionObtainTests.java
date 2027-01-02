package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionReach;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * the player 23.10: one general «добыть» instead of code for every item («не поставь факел, а просто функции — поставить, добыть…»).
 * obtain_item plans the item down to the skills Oleg has, from the game's recipes and drops, and succeeds only by the bag.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionObtainTests {
    private static final int GROUND = 5;

    @GameTest(template = "empty")
    public static void chainsArePlannedFromTheGameData(GameTestHelper h) {
        var torch = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:torch", 4);
        h.assertTrue(!torch.refused() && new java.util.HashSet<>(types(torch)).equals(java.util.Set.of("gather_wood", "mine_ore", "craft_item"))
                && torch.steps().stream().anyMatch(step -> step.item().equals("minecraft:coal_ore")) && torch.steps().getLast().count() == 4
                && torch.steps().getLast().type().equals("craft_item"), "Torch: " + torch);
        var ingots = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:iron_ingot", 3);
        h.assertTrue(types(ingots).equals(List.of("mine_ore", "smelt_items")) && ingots.steps().get(0).count() == 3
                && ingots.steps().get(1).item().equals("minecraft:iron_ingot"), "Ingots: " + ingots);
        var leather = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:leather", 2);
        h.assertTrue(types(leather).equals(List.of("hunt_animals")) && leather.steps().get(0).item().equals("minecraft:cow"), "Leather: " + leather);
        var carried = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.COAL, 2), new ItemStack(Items.STICK, 2)), false, "minecraft:torch", 8);
        h.assertTrue(types(carried).equals(List.of("craft_item")), "Coal and sticks in the bag, yet: " + carried);
        var had = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.TORCH, 5)), false, "minecraft:torch", 3);
        h.assertTrue(!had.refused() && had.steps().isEmpty(), "Already carried: " + had);
        var pearl = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:ender_pearl", 1);
        h.assertTrue(pearl.refused() && pearl.steps().isEmpty(), "Ender pearl: " + pearl);
        var glass = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:glass", 1);
        int sand = indexOf(glass, "gather_loose", "minecraft:sand"), melt = indexOf(glass, "smelt_items", "minecraft:glass");
        h.assertTrue(!glass.refused() && sand >= 0 && melt > sand, "Glass is dug sand, then smelted: " + glass);
        h.succeed();
    }

    /**
     * Plan only: the plan ends in the item asked for or says it cannot. A wood block is logs of its species and a craft, a stripped
     * log and a named stone of the cobblestone family are refused (they used to be planned as any log and any stone); white wool is
     * found among the sixteen wools a dyeing recipe takes.
     */
    @GameTest(template = "empty")
    public static void aPlanEndsInTheItemAskedFor(GameTestHelper h) {
        var wood = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:birch_wood", 3);
        h.assertTrue(!wood.refused() && wood.steps().size() == 2 && wood.steps().get(0).equals(new CompanionObtain.Step("gather_wood", "minecraft:birch_log", 4))
                && wood.steps().get(1).equals(new CompanionObtain.Step("craft_item", "minecraft:birch_wood", 3)), "Birch wood: " + wood);
        for (String item : List.of("minecraft:blackstone", "minecraft:cobbled_deepslate")) {
            var plan = CompanionObtain.plan(h.getLevel(), List.of(), false, item, 1);
            h.assertTrue(plan.refused() && plan.steps().isEmpty(), item + " is not what chopping or digging gives: " + plan);
        }
        // What he already carries is his: «набери и дай» goes on to the giving.
        for (Item item : List.of(Items.STRIPPED_OAK_LOG, Items.STRIPPED_BIRCH_WOOD, Items.BLACKSTONE, Items.COBBLED_DEEPSLATE)) {
            var plan = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(item, 10)), false, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(), 5);
            h.assertTrue(!plan.refused() && plan.steps().isEmpty(), "Ten carried, five asked: " + item + " " + plan);
        }
        var hyphae = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.CRIMSON_STEM, 3)), false, "minecraft:crimson_hyphae", 4);
        h.assertTrue(hyphae.steps().equals(List.of(new CompanionObtain.Step("gather_wood", "minecraft:crimson_stem", 5), new CompanionObtain.Step("craft_item", "minecraft:crimson_hyphae", 4))), "Hyphae: " + hyphae);
        // Acacia wood carried is no acacia log: the logs asked for are still to be cut (a village temple needs both).
        var logs = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.ACACIA_WOOD, 6), new ItemStack(Items.ACACIA_LOG, 1)), false, "minecraft:acacia_log", 4);
        h.assertTrue(logs.steps().equals(List.of(new CompanionObtain.Step("gather_wood", "minecraft:acacia_log", 3))), "Wood counted as logs: " + logs);
        var cobble = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:cobblestone", 5);
        h.assertTrue(types(cobble).equals(List.of("gather_stone")), "Cobblestone: " + cobble);
        var wool = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:blue_wool", 1);
        h.assertTrue(!wool.refused() && indexOf(wool, "hunt_animals", "minecraft:sheep") >= 0 && indexOf(wool, "mine_ore", "minecraft:lapis_ore") >= 0
                && wool.steps().getLast().equals(new CompanionObtain.Step("craft_item", "minecraft:blue_wool", 1)), "Blue wool: " + wool);
        h.succeed();
    }

    /**
     * A long goal's top-up has to hold the stock in all: fifteen cobblestone in the bag and a goal asking for thirty-two leaves
     * seventeen to dig, ending with thirty-two, not forty-seven (review).
     */
    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void aGoalTopUpNeedsOnlyTheCobblestoneTheBagLacks(GameTestHelper h) {
        ground(h);
        for (int x = 5; x <= 24; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 15));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        var future = runGoal(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":32}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == 32, "The goal top-up overshot the stock: " + count(companion, Items.COBBLESTONE) + ", " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /**
     * A heard «добудь 32» counts new ones: fifteen cobblestone in the bag and thirty-two dug gives forty-seven; the carried bag is
     * no answer for the new order (review).
     */
    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void aHeardOrderForCobblestoneBringsNewOnesOverTheBag(GameTestHelper h) {
        ground(h);
        for (int x = 5; x <= 24; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 15));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":32}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == 47, "A new order counted the old bag: " + count(companion, Items.COBBLESTONE) + ", " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /**
     * An interrupted «добудь 8» keeps the three cobblestone it mined before «стой»: after «продолжай» it brings five more and
     * ends with eight, never eight more (review).
     */
    @GameTest(template = "tall_tree", batch = "obtain_stopped_empty", timeoutTicks = 4000)
    public static void aStoppedObtainOrderKeepsItsMinedCountWhenResumed(GameTestHelper h) {
        interruptedObtainEndsWith(h, 0, 8);
    }

    /** The same with two cobblestone carried before the order: the paused order still ends with ten, its old bag included. */
    @GameTest(template = "tall_tree", batch = "obtain_stopped_bag", timeoutTicks = 4000)
    public static void aStoppedObtainOrderKeepsTheBagItStartedWith(GameTestHelper h) {
        interruptedObtainEndsWith(h, 2, 10);
    }

    private static void interruptedObtainEndsWith(GameTestHelper h, int carriedAtStart, int expected) {
        ground(h);
        for (int x = 5; x <= 24; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        if (carriedAtStart > 0) companion.setItem(1, new ItemStack(Items.COBBLESTONE, carriedAtStart));
        CompanionParkLink link = CompanionMultitaskSupport.link(h, companion);
        link.submit(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":8}]")),
                "gametest-obtain-stop", () -> false);
        long[] at = {-1, -1};
        var resumed = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        h.onEachTick(() -> {
            if (at[0] < 0 && count(companion, Items.COBBLESTONE) >= carriedAtStart + 3) {
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-obtain-stay", () -> false);
                at[0] = h.getTick();
            } else if (at[0] >= 0 && at[1] < 0 && h.getTick() - at[0] >= 40) {
                resumed.set(link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-obtain-resume", () -> false));
                at[1] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(at[1] >= 0 && resumed.get() != null && resumed.get().isDone(), "The resumed order is not done: " + companion.getLastTaskResult());
            String report = resumed.get().join();
            h.assertTrue(count(companion, Items.COBBLESTONE) == expected,
                    "A stopped order began again: " + count(companion, Items.COBBLESTONE) + ", expected " + expected + ", " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
            link.close();
        });
    }

    /** Plan only: a flint and steel from an empty bag is iron ore, the furnace, flint dug out of gravel, then the craft. */
    @GameTest(template = "empty")
    public static void flintAndSteelIsPlannedFromOreAndGravel(GameTestHelper h) {
        var plan = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:flint_and_steel", 1);
        int ore = indexOf(plan, "mine_ore", "minecraft:iron_ore"), ingot = indexOf(plan, "smelt_items", "minecraft:iron_ingot");
        int flint = indexOf(plan, "gather_loose", "minecraft:flint"), craft = indexOf(plan, "craft_item", "minecraft:flint_and_steel");
        h.assertTrue(!plan.refused() && ore >= 0 && ingot > ore && flint >= 0 && craft > flint && craft > ingot && craft == plan.steps().size() - 1, "Flint and steel: " + plan);
        h.assertTrue(plan.steps().get(flint).count() == 1, "One flint for one flint and steel: " + plan);
        var many = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:flint", 20);
        h.assertTrue(!many.refused() && many.steps().stream().allMatch(step -> step.type().equals("gather_loose") && step.item().equals("minecraft:flint") && step.count() <= 8)
                && many.steps().stream().mapToInt(CompanionObtain.Step::count).sum() == 20, "Twenty flint come in steps of at most eight: " + many);
        h.succeed();
    }

    /** Plan only: nuggets are an ingot taken apart. Nobody who asks for a lantern wants iron tools made for the furnace, or his own melted. */
    @GameTest(template = "empty")
    public static void nuggetsComeOfAnIngotNotOfTools(GameTestHelper h) {
        var lantern = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.IRON_INGOT, 10), new ItemStack(Items.COAL, 3), new ItemStack(Items.OAK_LOG, 5),
                new ItemStack(Items.IRON_PICKAXE)), true, "minecraft:lantern", 1);
        var chain = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.IRON_PICKAXE)), true, "minecraft:chain", 1);
        var nugget = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.IRON_PICKAXE)), true, "minecraft:iron_nugget", 1);
        var carrot = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.GOLD_INGOT, 3), new ItemStack(Items.CARROT), new ItemStack(Items.GOLDEN_SHOVEL)), true, "minecraft:golden_carrot", 1);
        for (var plan : List.of(lantern, chain, nugget, carrot))
            h.assertTrue(!plan.refused() && plan.steps().stream().allMatch(step -> step.type().equals("craft_item") && !step.item().matches(".*_(shovel|pickaxe|axe|hoe|sword|helmet|chestplate|leggings|boots)")), "Gear for the furnace: " + plan);
        h.succeed();
    }

    /** A chain with ingots and sticks in the bag: no pickaxe is made for the furnace, and his own stays his. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aChainDoesNotMeltHisPickaxe(GameTestHelper h) {
        CompanionEntity companion = workshop(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.COAL, 4)); companion.setItem(1, new ItemStack(Items.IRON_INGOT, 4)); companion.setItem(2, new ItemStack(Items.STICK, 4));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:chain\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.CHAIN) == 1 && count(companion, Items.IRON_PICKAXE) == 1 && count(companion, Items.IRON_INGOT) == 2 && count(companion, Items.STICK) == 4,
                    future.join().report() + " " + companion.getStoredItemsSummary());
        });
    }

    /** Plan only: a lever, a piston or the stone for bricks take cobblestone and no deepslate; a furnace takes either. */
    @GameTest(template = "empty")
    public static void cobbledDeepslateIsNoCobblestone(GameTestHelper h) {
        var bag = List.of(new ItemStack(Items.COBBLED_DEEPSLATE, 40), new ItemStack(Items.COBBLESTONE, 3), new ItemStack(Items.OAK_LOG, 3));
        var lever = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.COBBLED_DEEPSLATE, 30), new ItemStack(Items.OAK_LOG, 3)), true, "minecraft:lever", 1);
        var bricks = CompanionObtain.plan(h.getLevel(), bag, true, "minecraft:stone_bricks", 8);
        var cobble = CompanionObtain.plan(h.getLevel(), bag, true, "minecraft:cobblestone", 32);
        h.assertTrue(stone(lever) == 1 && stone(bricks) == 5 && stone(cobble) == 29, "Stone dug: " + lever + " " + bricks + " " + cobble);
        // The other way round: cobblestone in the bag, or dug, is no blackstone.
        var black = CompanionObtain.plan(h.getLevel(), bag, true, "minecraft:blackstone_stairs", 4);
        h.assertTrue(black.refused(), "Blackstone out of cobblestone: " + black);
        // In the Nether the digging brings blackstone, so there it is dug.
        var nether = CompanionObtain.plan(h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER), bag, true, "minecraft:blackstone_stairs", 4);
        h.assertTrue(!nether.refused() && stone(nether) == 6, "Blackstone in the Nether: " + nether);
        var furnace = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.COBBLED_DEEPSLATE, 5), new ItemStack(Items.COBBLESTONE, 3)), true, "minecraft:furnace", 1);
        var polished = CompanionObtain.plan(h.getLevel(), bag, true, "minecraft:polished_deepslate", 4);
        h.assertTrue(types(furnace).equals(List.of("craft_item")) && types(polished).equals(List.of("craft_item")), "Had it all: " + furnace + " " + polished);
        h.succeed();
    }

    private static int stone(CompanionObtain.Plan plan) {
        return plan.steps().stream().filter(step -> step.type().equals("gather_stone")).mapToInt(CompanionObtain.Step::count).sum();
    }

    /** Back from the deep with deepslate only: the cobblestone of the lever is dug. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aLeverAfterADeepMineDigsItsCobblestone(GameTestHelper h) {
        CompanionEntity companion = workshop(h);
        for (int z = 14; z <= 18; z++) h.setBlock(new BlockPos(20, GROUND + 1, z), Blocks.STONE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(0, new ItemStack(Items.COBBLED_DEEPSLATE, 30)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        var future = run(h, companion, "[{\"action\":\"craft_item\",\"item\":\"minecraft:lever\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.LEVER) == 1 && count(companion, Items.COBBLED_DEEPSLATE) == 30, future.join().report() + " " + companion.getStoredItemsSummary());
        });
    }

    /** Plan only: short of stone, he smelts cobblestone. The step names it, for by the name of the stone the furnace melts the stone he has. */
    @GameTest(template = "empty")
    public static void missingStoneIsSmeltedOfCobblestone(GameTestHelper h) {
        var stone = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.STONE, 20), new ItemStack(Items.COBBLESTONE, 10)), true, "minecraft:stone", 30);
        h.assertTrue(stone.steps().equals(List.of(new CompanionObtain.Step("smelt_items", "minecraft:cobblestone", 10))), "Stone: " + stone);
        // Smooth stone is stone melted, and any log makes charcoal: those steps are named by what comes out, as before.
        var smooth = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.STONE, 4)), true, "minecraft:smooth_stone", 4);
        var charcoal = CompanionObtain.plan(h.getLevel(), List.of(new ItemStack(Items.OAK_LOG, 2)), true, "minecraft:charcoal", 2);
        h.assertTrue(smooth.steps().equals(List.of(new CompanionObtain.Step("smelt_items", "minecraft:smooth_stone", 4)))
                && charcoal.steps().equals(List.of(new CompanionObtain.Step("smelt_items", "minecraft:charcoal", 2))), "Named by the result: " + smooth + " " + charcoal);
        h.succeed();
    }

    /** Eight stone bricks with five stone in the bag: three cobblestone go into the furnace, no stone becomes smooth stone. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void stoneBricksKeepTheStoneHeHas(GameTestHelper h) {
        CompanionEntity companion = workshop(h);
        companion.setItem(0, new ItemStack(Items.STONE, 5)); companion.setItem(1, new ItemStack(Items.COBBLESTONE, 16)); companion.setItem(2, new ItemStack(Items.COAL, 8));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:stone_bricks\",\"count\":8}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.STONE_BRICKS) == 8 && count(companion, Items.SMOOTH_STONE) == 0 && count(companion, Items.COBBLESTONE) == 13,
                    future.join().report() + " " + companion.getStoredItemsSummary());
        });
    }

    /** The first evening: trees about, no coal ore in sight, planks in the bag and no log. The torches are made with charcoal. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void torchesWithoutCoalAreMadeWithCharcoal(GameTestHelper h) { torches(h, workshop(h)); }

    /** The only coal lies on lava, and he leaves it alone: charcoal again. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void torchesWithCoalOutOfReachAreMadeWithCharcoal(GameTestHelper h) {
        CompanionEntity companion = workshop(h);
        h.setBlock(new BlockPos(26, GROUND, 26), Blocks.LAVA); h.setBlock(new BlockPos(26, GROUND + 1, 26), Blocks.COAL_ORE);
        torches(h, companion);
    }

    /** Neither coal ore nor a tree about: both are said, for either would do. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void torchesWithNeitherCoalNorTreesNameBoth(GameTestHelper h) {
        CompanionEntity companion = workshop(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_AXE));
        companion.setItem(0, new ItemStack(Items.WOODEN_PICKAXE)); companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 12));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:torch\",\"count\":8}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(report.contains("Не вижу рядом руды «угольная руда»") && report.contains("Не нашёл доступного дерева") && count(companion, Items.OAK_PLANKS) == 12, report);
        });
    }

    /** The coal is walled in and there is no tree: no torches. The player opens the wall and asks again at once: he looks anew and mines it. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void torchesAskedAgainWithTheCoalInSight(GameTestHelper h) {
        CompanionEntity companion = workshop(h);
        for (int x = 19; x <= 21; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) for (int z = 14; z <= 17; z++)
            h.setBlock(new BlockPos(x, y, z), x == 20 && y == GROUND + 1 && (z == 15 || z == 16) ? Blocks.COAL_ORE : Blocks.STONE);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_AXE));
        companion.setItem(0, new ItemStack(Items.WOODEN_PICKAXE)); companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 12));
        String order = "[{\"action\":\"obtain_item\",\"item\":\"minecraft:torch\",\"count\":8}]";
        var first = run(h, companion, order);
        var second = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome>>();
        h.succeedWhen(() -> {
            h.assertTrue(first.isDone() && !first.isCompletedExceptionally(), "First order still running: " + companion.getLastTaskResult());
            if (second.get() == null) {
                h.assertTrue(first.join().report().contains("Не вижу рядом руды «угольная руда»") && count(companion, Items.TORCH) == 0, first.join().report());
                for (int z = 15; z <= 16; z++) h.setBlock(new BlockPos(19, GROUND + 1, z), Blocks.AIR);
                second.set(run(h, companion, order));
            }
            h.assertTrue(second.get().isDone() && !second.get().isCompletedExceptionally(), "Second order still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.TORCH) == 8, second.get().join().report() + " " + companion.getStoredItemsSummary());
        });
    }

    private static void torches(GameTestHelper h, CompanionEntity companion) {
        for (int y = GROUND + 1; y <= GROUND + 5; y++) { h.setBlock(new BlockPos(20, y, 12), Blocks.OAK_LOG); h.setBlock(new BlockPos(20, y, 20), Blocks.OAK_LOG); }
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_AXE));
        companion.setItem(0, new ItemStack(Items.WOODEN_PICKAXE)); companion.setItem(1, new ItemStack(Items.OAK_PLANKS, 12));
        var future = run(h, companion, "[{\"action\":\"craft_item\",\"item\":\"minecraft:torch\",\"count\":8}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.TORCH) == 8, future.join().report() + " " + companion.getStoredItemsSummary());
        });
    }

    /** A bench and a furnace beside him, nothing else. */
    private static CompanionEntity workshop(GameTestHelper h) {
        ground(h);
        h.setBlock(new BlockPos(13, GROUND + 1, 19), Blocks.FURNACE);
        h.setBlock(new BlockPos(15, GROUND + 1, 19), Blocks.CRAFTING_TABLE);
        return spawn(h);
    }

    /**
     * A real flint and steel: the ingot is in the bag, the flint is dug out of a gravel patch, the craft follows. A gravel block dug is
     * one gravel or one flint item, and the craft eats one flint, so blocks plus items plus the flint inside the steel stay constant.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void flintAndSteelFromAnIngotAndGravel(GameTestHelper h) {
        ground(h);
        for (int x = 18; x <= 22; x++) for (int z = 19; z <= 23; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.GRAVEL);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT));
        ItemStack shovel = new ItemStack(Items.STONE_SHOVEL);
        shovel.enchant(h.getLevel().registryAccess().holderOrThrow(Enchantments.FORTUNE), 3);
        companion.setItem(1, shovel);
        int units = gravelUnits(h, companion);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:flint_and_steel\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.FLINT_AND_STEEL) == 1 && count(companion, Items.IRON_INGOT) == 0 && !future.join().report().contains("План остановлен"), future.join().report());
            h.assertTrue(gravelUnits(h, companion) == units, "Gravel units " + units + " became " + gravelUnits(h, companion) + ": " + companion.getStoredItemsSummary());
        });
    }

    private static int gravelUnits(GameTestHelper h, CompanionEntity companion) {
        int total = count(companion, Items.GRAVEL) + count(companion, Items.FLINT) + count(companion, Items.FLINT_AND_STEEL);
        for (int x = 0; x < 32; x++) for (int y = 1; y <= GROUND + 6; y++) for (int z = 0; z < 32; z++) if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.GRAVEL)) total++;
        for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds().inflate(3), found -> found.getItem().is(Items.GRAVEL) || found.getItem().is(Items.FLINT)))
            total += item.getItem().getCount();
        return total + h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class, h.getBounds().inflate(3)).size();
    }

    /** Torches from an empty bag: wood, a pickaxe for the coal, the coal, sticks, the torches — all real. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void torchesFromNothing(GameTestHelper h) {
        ground(h);
        for (int y = GROUND + 1; y <= GROUND + 5; y++) { h.setBlock(new BlockPos(20, y, 12), Blocks.OAK_LOG); h.setBlock(new BlockPos(20, y, 20), Blocks.OAK_LOG); }
        h.setBlock(new BlockPos(10, GROUND + 1, 20), Blocks.COAL_ORE); h.setBlock(new BlockPos(11, GROUND + 1, 20), Blocks.COAL_ORE);
        CompanionEntity companion = spawn(h);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:torch\",\"count\":4}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            var outcome = future.join();
            h.assertTrue(count(companion, Items.TORCH) >= 4 && outcome.skipped().isEmpty() && outcome.report().contains("Готово"), outcome.report());
        });
    }

    /** Wool: sheep are hunted for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void woolFromSheep(GameTestHelper h) {
        ground(h);
        for (int i = 0; i < 4; i++) h.spawn(EntityType.SHEEP, 20 + i * 2, GROUND + 1, 12 + i * 3);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:white_wool\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.WHITE_WOOL) >= 2, future.join().report());
        });
    }

    /**
     * Iron ingots: the ore mined, the raw iron smelted in the furnace nearby; an ingot then leaves the bag after the smelting
     * (a pickaxe upgrade in the game): the missing ore is dug up and smelted too.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void ingotsLostOnTheWayAreMinedAgain(GameTestHelper h) {
        ground(h);
        for (int z = 16; z <= 18; z++) h.setBlock(new BlockPos(20, GROUND + 1, z), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(13, GROUND + 1, 19), Blocks.FURNACE);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.COAL, 2));
        var server = h.getLevel().getServer();
        var real = new CompanionServerPlanPort(new CompanionPlanScheduler(server), companion.getOwnerId(), "gametest-obtain", () -> false);
        boolean[] eaten = {false};
        var port = new CompanionPlanRunner.Port() {
            @Override public String trace() { return real.trace(); }
            @Override public boolean cancelled() { return false; }
            @Override public java.util.concurrent.CompletableFuture<CompanionPlanRunner.State> state(dev.aicompanion.client.PlannedAction a) { return real.state(a); }
            @Override public java.util.concurrent.CompletableFuture<Void> pause(int seconds) { return real.pause(seconds); }
            @Override public java.util.concurrent.CompletableFuture<CompanionPlanRunner.Expansion> expand(dev.aicompanion.client.PlannedAction a) { return real.expand(a); }
            @Override public java.util.concurrent.CompletableFuture<CompanionPlanRunner.Attempt> run(dev.aicompanion.client.PlannedAction a) {
                var out = new java.util.concurrent.CompletableFuture<CompanionPlanRunner.Attempt>();
                real.run(a).thenAccept(attempt -> server.execute(() -> {
                    if (a.type().equals("smelt_items") && !eaten[0]) {
                        for (int slot = 0; slot < companion.getContainerSize() && !eaten[0]; slot++)
                            if (companion.getItem(slot).is(Items.IRON_INGOT)) { companion.getItem(slot).shrink(1); eaten[0] = true; }
                    }
                    out.complete(attempt);
                }));
                return out;
            }
        };
        var future = CompanionPlanRunner.run(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"obtain_item\",\"item\":\"minecraft:iron_ingot\",\"count\":2}]")), port);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(eaten[0] && count(companion, Items.IRON_INGOT) >= 2, future.join().report());
        });
    }

    /** «Скрафтить» with no materials is turned into digging them up, like obtain_item. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void craftWithoutMaterialsIsObtained(GameTestHelper h) {
        CompanionEntity companion = craftArena(h);
        var future = run(h, companion, "[{\"action\":\"craft_item\",\"item\":\"minecraft:shears\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.SHEARS) == 1 && !future.join().report().contains("План остановлен"), future.join().report());
        });
    }

    /** The craft count is new ones: 1 carried + 1 asked = 2. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void craftCountsNewOnesOnTopOfTheBag(GameTestHelper h) {
        CompanionEntity companion = craftArena(h);
        companion.setItem(1, new ItemStack(Items.SHEARS));
        var future = run(h, companion, "[{\"action\":\"craft_item\",\"item\":\"minecraft:shears\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.SHEARS) == 2 && !future.join().report().contains("План остановлен"), future.join().report());
        });
    }

    /** A full bag is not a shortage: the craft is refused as before, nothing is dug. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void craftWithAFullBagIsNotObtained(GameTestHelper h) {
        CompanionEntity companion = craftArena(h);
        for (int slot = 0; slot < companion.getContainerSize(); slot++) companion.setItem(slot, new ItemStack(Items.WOODEN_SWORD));
        companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 5));
        var future = run(h, companion, "[{\"action\":\"craft_item\",\"item\":\"minecraft:oak_button\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            var outcome = future.join();
            h.assertTrue(outcome.report().contains("нет места") && count(companion, Items.OAK_PLANKS) == 5 && count(companion, Items.OAK_BUTTON) == 0
                    && count(companion, Items.IRON_INGOT) == 0, outcome.report());
        });
    }

    /** Ore for the shears only: the bucket cannot be got, so its steps are skipped and the shears are still taken in hand. */
    @GameTest(template = "tall_tree", timeoutTicks = 3600)
    public static void aPartMissingDoesNotDropTheRestOfThePlan(GameTestHelper h) {
        CompanionEntity companion = craftArena(h);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:shears\",\"count\":1},"
                + "{\"action\":\"obtain_item\",\"item\":\"minecraft:bucket\",\"count\":1},"
                + "{\"action\":\"equip_item\",\"item\":\"minecraft:shears\",\"slot\":\"mainhand\"},"
                + "{\"action\":\"give_items\",\"item\":\"minecraft:bucket\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            var outcome = future.join();
            h.assertTrue(companion.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.SHEARS) && count(companion, Items.BUCKET) == 0
                    && outcome.report().contains(dev.aicompanion.client.CompanionDialogue.PARTIAL_PREFIX) && !outcome.report().contains("План остановлен")
                    && outcome.skipped().stream().anyMatch(a -> a.type().equals("give_items")) && outcome.skipped().stream().anyMatch(a -> a.type().equals("obtain_item")), outcome.toString());
        });
    }

    /** Iron ore, a furnace and coal at hand, an empty bag: shears take two ingots. */
    private static CompanionEntity craftArena(GameTestHelper h) {
        ground(h);
        for (int z = 16; z <= 18; z++) h.setBlock(new BlockPos(20, GROUND + 1, z), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(13, GROUND + 1, 19), Blocks.FURNACE);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.COAL, 2));
        return companion;
    }

    /** What none of his skills gets is said at once, and nothing is started. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void anUnobtainableItemIsRefusedAtOnce(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:nether_star\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Plan still running");
            var outcome = future.join();
            h.assertTrue(outcome.report().contains("Не знаю, где взять") && !companion.isWorking() && !companion.isGatheringTask(), outcome.report());
        });
    }

    /** A block of clay is balls no way leads to: the answer says that, not that he cannot craft. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aClayBlockOutOfReachSaysItsBallsAreNotComeAt(GameTestHelper h) {
        clayOutOfReach(h, false, "«Clay Ball» вижу, но не достать: ");
    }

    /** The same with the clay out of his sight: no distance to name, and still no word of a craft he does not know. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aClayBlockOutOfSightSaysItsBallsAreNotSeen(GameTestHelper h) {
        clayOutOfReach(h, true, "Рядом не вижу: Clay Ball.");
    }

    private static void clayOutOfReach(GameTestHelper h, boolean screened, String answer) {
        ground(h);
        h.setBlock(new BlockPos(22, GROUND + 14, 16), Blocks.CLAY);
        if (screened) for (int x = 19; x <= 25; x++) for (int z = 13; z <= 19; z++) h.setBlock(new BlockPos(x, GROUND + 12, z), Blocks.BEDROCK);
        // A pen about him: the way search has few cells to try and answers at once, as it did in the game.
        for (int x = 11; x <= 17; x++) for (int z = 13; z <= 19; z++) for (int y = GROUND + 1; y <= GROUND + 3; y++)
            if (x == 11 || x == 17 || z == 13 || z == 19) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        CompanionEntity companion = spawn(h);
        String json = "[{\"action\":\"obtain_item\",\"item\":\"minecraft:clay\",\"count\":1}]";
        var future = run(h, companion, json);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone(), "Plan still running");
            String report = future.join().report(), said = CompanionDialogue.summarize(CompanionPlanCodec.parsePlan(JsonParser.parseString(json)),
                    report.replace("Clay Ball", "Комок глины").replace("Clay", "Глина"));
            h.assertTrue(report.contains(answer) && !report.contains("не умею") && said.contains(answer.replace("Clay Ball", "Комок глины")), report + " | said: " + said);
        });
    }

    /** A bench in plain sight but beyond arm's reach, never stood next to: the plan walks to it (found once, in a fight's wake it was «no bench» and the tree hunt began). */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aBenchInSightBeyondReachIsNotAReasonToGatherWood(GameTestHelper h) {
        ground(h);
        h.setBlock(new BlockPos(20, GROUND + 1, 16), Blocks.CRAFTING_TABLE);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 3)); companion.setItem(1, new ItemStack(Items.STICK, 2));
        h.runAfterDelay(5, () -> {
            var plan = companion.obtainPlan("minecraft:iron_pickaxe", 1);
            h.assertTrue(!plan.refused() && types(plan).equals(List.of("craft_item")), "A bench six blocks off, in sight, yet: " + plan);
            h.succeed();
        });
    }

    /** An old pumpkin in the bag is no answer for a new «добудь тыкву»: the empty arena gives none, so the order refuses. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void anOldPumpkinDoesNotMeetANewOrderInAnEmptyArena(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.PUMPKIN, 1));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.PUMPKIN) == 1, "The old pumpkin was counted as a new one: " + report);
            h.assertTrue(report.contains("не вижу") || report.contains("не нашёл"), "The empty arena did not refuse honestly: " + report);
        });
    }

    /** With one pumpkin already in the bag and another lying nearby, the order brings one new pumpkin and ends with two. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void anOldPumpkinPlusOneNearbyBringsOneNewPumpkin(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.PUMPKIN, 1));
        BlockPos pumpkin = new BlockPos(15, GROUND + 1, 16);
        h.setBlock(pumpkin, Blocks.PUMPKIN);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.PUMPKIN) == 2, "The order did not bring one new pumpkin: " + future.join().report());
            h.assertBlockPresent(Blocks.AIR, pumpkin);
        });
    }

    /** Three pumpkins around and one asked: taking one ends the order, never asking for a second. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void anOrderWithExtraPumpkinsAroundEndsAfterOne(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        for (int x = 14; x <= 16; x++) h.setBlock(new BlockPos(x, GROUND + 1, 16), Blocks.PUMPKIN);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(report.contains("Готово"), "The order that gathered one of the three failed: " + report);
            h.assertTrue(count(companion, Items.PUMPKIN) == 1, "Not one pumpkin: " + count(companion, Items.PUMPKIN) + ", " + report);
        });
    }

    /** An old pumpkin and one nearby with two asked: only one is new, so the order says one of two. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void anOldPumpkinAndTwoAskedWithOneNearbyIsOneOfTwo(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.PUMPKIN, 1));
        h.setBlock(new BlockPos(15, GROUND + 1, 16), Blocks.PUMPKIN);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:pumpkin\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.PUMPKIN) == 2, "The bag does not hold the old and the new pumpkin: " + report);
            h.assertTrue(report.contains("1 из 2"), "One new of two asked was not reported as one of two: " + future.join());
        });
    }

    /** «Добудь землю» planning through the search: measured for the review (410). */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void dirtOrderIsPlannedInOneTick(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.obtainPlan("minecraft:string", 1);
        long start = System.nanoTime();
        var plan = companion.obtainPlan("minecraft:dirt", 64);
        double ms = (System.nanoTime() - start) / 1e6;
        h.assertTrue(!plan.refused(), "Dirt: " + plan);
        h.assertTrue(ms < 250, "«добудь землю» took " + Math.round(ms * 10) / 10.0 + " ms: " + plan);
        System.out.println("[410] dirt plan ms=" + Math.round(ms * 100) / 100.0);
        h.succeed();
    }

    /** A search that has not finished this tick is «ещё ищу», not a refusal: the gather step stays planned. */
    @GameTest(template = "empty")
    public static void aPendingSearchStillPlansTheGather(GameTestHelper h) {
        var pending = CompanionObtain.plan(h.getLevel(), List.of(), false, "minecraft:pumpkin", 1, null, null,
                new CompanionObtain.Trip(null, false), stack -> true,
                item -> new CompanionReach.Available(0, 0, false, true, false), item -> "вижу");
        h.assertTrue(!pending.refused(), "A pending search refused the order: " + pending);
        h.assertTrue(types(pending).contains("gather_block"), "A pending search lost the gather step: " + pending);
        h.succeed();
    }

    /** A new order for four fences on top of four carried brings new ones, not «готово» after chopping wood. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void newOrderForFourFencesBringsNewOnes(GameTestHelper h) {
        ground(h);
        for (int y = GROUND + 1; y <= GROUND + 5; y++) { h.setBlock(new BlockPos(20, y, 12), Blocks.OAK_LOG); h.setBlock(new BlockPos(20, y, 20), Blocks.OAK_LOG); }
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.OAK_FENCE, 4));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:oak_fence\",\"count\":4}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.OAK_FENCE) >= 8, "The old four fences answered for the new order: " + count(companion, Items.OAK_FENCE) + ", " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Standing planks are somebody's build, on record or not: an order for planks leaves them (432). */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void planksBlocksAboutHimAreLeft(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(15, GROUND + 1, 16), Blocks.OAK_PLANKS);
        h.setBlock(new BlockPos(16, GROUND + 1, 16), Blocks.OAK_PLANKS);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:oak_planks\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(h.getBlockState(new BlockPos(15, GROUND + 1, 16)).is(Blocks.OAK_PLANKS)
                    && h.getBlockState(new BlockPos(16, GROUND + 1, 16)).is(Blocks.OAK_PLANKS), "Standing planks were broken: " + report);
        });
    }

    /** Review 6481785237 (1): one baseline for the whole split order: 70 is seventy new, never 64 + 70. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void seventyBlocksOfStoneAreSeventyCobblestone(GameTestHelper h) {
        bigOrderOfCobblestone(h, Blocks.STONE, 70);
    }

    /** Review 6481785237 (1): the second split target of 128 is 128 in all, never 64 + 128. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void aHundredAndTwentyEightStoneBlocksAreOneHundredTwentyEight(GameTestHelper h) {
        bigOrderOfCobblestone(h, Blocks.STONE, 128);
    }

    /** Review 6481785237 (4): the search promises 24 standing blocks at a time; a bag that grew is progress, not «ничего не прибавилось». */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void aHundredAndTwentyEightStandingCobblestoneBlocksAreCountedByTheBag(GameTestHelper h) {
        bigOrderOfCobblestone(h, Blocks.COBBLESTONE, 128);
    }

    /** Review Oleg (bc8f4d5e): two independent cobblestone orders, 2 then 3, bring five; the second has its own baseline. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void twoIndependentCobblestoneOrdersOfTwoAndThreeBringFive(GameTestHelper h) {
        independentCobblestoneOrders(h, 2, 3);
    }

    /** The same in the other order: 3 then 2 is five as well. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void twoIndependentCobblestoneOrdersOfThreeAndTwoBringFive(GameTestHelper h) {
        independentCobblestoneOrders(h, 3, 2);
    }

    private static void independentCobblestoneOrders(GameTestHelper h, int first, int second) {
        ground(h);
        stoneRows(h, Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":" + first
                + "},{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":" + second + "}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == first + second,
                    "Independent orders " + first + " then " + second + " ended with " + count(companion, Items.COBBLESTONE) + ": " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    private static void bigOrderOfCobblestone(GameTestHelper h, Block block, int count) {
        ground(h);
        stoneRows(h, block);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":" + count + "}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == count, "Order " + count + " ended with " + count(companion, Items.COBBLESTONE) + ": " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review 6481785237 (1): one starting count and mode even across stop and resume of an order above 64. */
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aStoppedSeventyBlockOrderEndsWithSeventy(GameTestHelper h) {
        ground(h);
        stoneRows(h, Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        CompanionParkLink link = CompanionMultitaskSupport.link(h, companion);
        link.submit(CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":70}]")),
                "gametest-obtain-seventy-stop", () -> false);
        long[] at = {-1, -1};
        var resumed = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        h.onEachTick(() -> {
            if (at[0] < 0 && count(companion, Items.COBBLESTONE) >= 20) {
                link.cancelAll(false, false, true);
                link.submit(List.of(new PlannedAction("wait", 1, 1)), "gametest-obtain-seventy-stay", () -> false);
                at[0] = h.getTick();
            } else if (at[0] >= 0 && at[1] < 0 && h.getTick() - at[0] >= 40) {
                resumed.set(link.submit(List.of(new PlannedAction("goal_resume", 0, 1)), "gametest-obtain-seventy-resume", () -> false));
                at[1] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(at[1] >= 0 && resumed.get() != null && resumed.get().isDone(), "The resumed order is not done: " + companion.getLastTaskResult());
            String report = resumed.get().join();
            h.assertTrue(count(companion, Items.COBBLESTONE) == 70, "A stopped split order ended with " + count(companion, Items.COBBLESTONE) + ": " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
            link.close();
        });
    }

    /** No tree about: the player's plank wall still stands, and he says the planks are only in builds (432). */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void planksOfAPlayersWallStandWhenNoTreeIsAbout(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        placedByPlayer(h, companion, new BlockPos(13, GROUND + 1, 15), Blocks.CHEST);
        placedByPlayer(h, companion, new BlockPos(17, GROUND + 1, 14), Blocks.OAK_PLANKS);
        placedByPlayer(h, companion, new BlockPos(18, GROUND + 1, 14), Blocks.OAK_PLANKS);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:oak_planks\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(h.getBlockState(new BlockPos(17, GROUND + 1, 14)).is(Blocks.OAK_PLANKS)
                    && h.getBlockState(new BlockPos(18, GROUND + 1, 14)).is(Blocks.OAK_PLANKS), "The wall was broken: " + report);
            h.assertTrue(report.contains("постройк"), "The build is not named: " + report);
        });
    }

    /** Review 6481785237 (2, 5): a player's wall of planks is not broken while there are trees to saw. */
    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void planksOfTheWoodAreSawedBeforeAPlayersPlankWall(GameTestHelper h) {
        planksComeFromWoodNotWall(h, true);
    }

    /** The same for a wall no player placed: a house built before the companion was called is no source of planks. */
    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void planksOfTheWoodAreSawedBeforeAForeignPlankWall(GameTestHelper h) {
        planksComeFromWoodNotWall(h, false);
    }

    private static void planksComeFromWoodNotWall(GameTestHelper h, boolean playerPlaced) {
        ground(h);
        CompanionEntity companion = spawn(h);
        BlockPos chest = new BlockPos(23, GROUND + 1, 20);
        List<BlockPos> wall = new java.util.ArrayList<>();
        for (int x = 18; x <= 29; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) wall.add(new BlockPos(x, y, 22));
        if (playerPlaced) placedByPlayer(h, companion, chest, Blocks.CHEST); else h.setBlock(chest, Blocks.CHEST);
        for (BlockPos cell : wall) if (playerPlaced) placedByPlayer(h, companion, cell, Blocks.OAK_PLANKS); else h.setBlock(cell, Blocks.OAK_PLANKS);
        for (BlockPos tree : List.of(new BlockPos(8, GROUND + 1, 6), new BlockPos(11, GROUND + 1, 5),
                new BlockPos(14, GROUND + 1, 5), new BlockPos(17, GROUND + 1, 5), new BlockPos(20, GROUND + 1, 6),
                new BlockPos(12, GROUND + 1, 8), new BlockPos(10, GROUND + 1, 9), new BlockPos(8, GROUND + 1, 10)))
            h.setBlock(tree, Blocks.OAK_LOG);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:oak_planks\",\"count\":16}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.OAK_PLANKS) >= 16, "Not sixteen planks: " + count(companion, Items.OAK_PLANKS) + ", " + report);
            for (BlockPos cell : wall) h.assertBlockPresent(Blocks.OAK_PLANKS, cell);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review 6481785237 (3): without Silk Touch the standing glass block is not gathered; sand is smelted as on main. */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void glassIsSmeltedWithoutSilkTouch(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        BlockPos glass = new BlockPos(15, GROUND + 1, 16);
        h.setBlock(glass, Blocks.GLASS);
        companion.setItem(0, new ItemStack(Items.FURNACE, 1));
        companion.setItem(1, new ItemStack(Items.COAL, 2));
        companion.setItem(2, new ItemStack(Items.SAND, 2));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:glass\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.GLASS) == 1, "Not one glass: " + count(companion, Items.GLASS) + ", " + report);
            h.assertBlockPresent(Blocks.GLASS, glass);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /**
     * Review 6490526051 (1): a cobblestone wall of the player is not broken while stone lies about: the order digs the
     * natural stone, and the goal's own top-up never takes the player's building.
     */
    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void aDirectCobblestoneOrderLeavesThePlayersWallStanding(GameTestHelper h) {
        cobblestoneOrderAndAPlayersWall(h, false);
    }

    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void aGoalCobblestoneTopUpLeavesThePlayersWallStanding(GameTestHelper h) {
        cobblestoneOrderAndAPlayersWall(h, true);
    }

    private static void cobblestoneOrderAndAPlayersWall(GameTestHelper h, boolean goal) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        List<BlockPos> wall = new java.util.ArrayList<>();
        placedByPlayer(h, companion, new BlockPos(12, GROUND + 1, 20), Blocks.CHEST);
        for (int x = 8; x <= 27; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) {
            BlockPos cell = new BlockPos(x, y, 22);
            placedByPlayer(h, companion, cell, Blocks.COBBLESTONE);
            wall.add(cell);
        }
        // The review's 24x2 row, nineteen blocks from the wall: outside the player's build site.
        for (int x = 4; x <= 27; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
        var future = goal ? runGoal(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":32}]")
                : run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":32}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == 32, "Not thirty-two cobblestone: " + count(companion, Items.COBBLESTONE) + ", " + report);
            for (BlockPos cell : wall) h.assertBlockPresent(Blocks.COBBLESTONE, cell);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review 6490526051 (1): fences of the player's pen stay whole while trees give the planks and sticks. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void fencesOfAPlayersPenAreCraftedNotBroken(GameTestHelper h) {
        fencePenAndTrees(h, true);
    }

    /** Review 6490526051 (1): a pen without a chest is no build site, and its fences are still left standing. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void fencesOfAPenWithoutAChestAreCraftedNotBroken(GameTestHelper h) {
        fencePenAndTrees(h, false);
    }

    private static void fencePenAndTrees(GameTestHelper h, boolean withChest) {
        ground(h);
        CompanionEntity companion = spawn(h);
        List<BlockPos> pen = new java.util.ArrayList<>();
        for (int x = 8; x <= 13; x++) for (int z = 22; z <= 27; z++) {
            if (x != 8 && x != 13 && z != 22 && z != 27) continue;
            BlockPos cell = new BlockPos(x, GROUND + 1, z);
            placedByPlayer(h, companion, cell, Blocks.OAK_FENCE);
            pen.add(cell);
        }
        if (withChest) placedByPlayer(h, companion, new BlockPos(10, GROUND + 1, 24), Blocks.CHEST);
        // Five blocks from the pen or nearer: inside a house site, still the trees the wood gathering itself chops.
        for (BlockPos tree : List.of(new BlockPos(15, GROUND + 1, 23), new BlockPos(16, GROUND + 1, 25),
                new BlockPos(17, GROUND + 1, 22), new BlockPos(18, GROUND + 1, 24), new BlockPos(15, GROUND + 1, 26),
                new BlockPos(12, GROUND + 1, 19), new BlockPos(10, GROUND + 1, 18), new BlockPos(14, GROUND + 1, 20)))
            h.setBlock(tree, Blocks.OAK_LOG);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:oak_fence\",\"count\":4}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.OAK_FENCE) >= 4, "Not four fences: " + count(companion, Items.OAK_FENCE) + ", " + report);
            for (BlockPos cell : pen) h.assertBlockPresent(Blocks.OAK_FENCE, cell);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review 6490526051 (1): a door of the player's house is crafted from trees, not taken out of its frame. */
    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void aPlayersDoorIsCraftedNotBroken(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        BlockPos door = new BlockPos(18, GROUND + 1, 20);
        placedByPlayer(h, companion, new BlockPos(17, GROUND + 1, 20), Blocks.CHEST);
        placedByPlayer(h, companion, door, Blocks.OAK_DOOR);
        for (BlockPos tree : List.of(new BlockPos(8, GROUND + 1, 2), new BlockPos(11, GROUND + 1, 3),
                new BlockPos(14, GROUND + 1, 2), new BlockPos(17, GROUND + 1, 3), new BlockPos(20, GROUND + 1, 2),
                new BlockPos(12, GROUND + 1, 3)))
            h.setBlock(tree, Blocks.OAK_LOG);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:oak_door\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.OAK_DOOR) >= 1, "No door crafted: " + count(companion, Items.OAK_DOOR) + ", " + report);
            h.assertBlockPresent(Blocks.OAK_DOOR, door);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /**
     * Review 6490526051 (2): a block that enters the plan through identity (cobblestone) asks for the pickaxe it wants;
     * an empty bag with trees and stone makes the pickaxe first and brings all eight.
     */
    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void oneCobblestoneBlockAndStoneAndTreesBringEightWithAPickaxe(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        h.setBlock(new BlockPos(15, GROUND + 1, 18), Blocks.COBBLESTONE);
        for (int x = 4; x <= 27; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.STONE);
        for (BlockPos tree : List.of(new BlockPos(8, GROUND + 1, 6), new BlockPos(11, GROUND + 1, 5),
                new BlockPos(14, GROUND + 1, 5), new BlockPos(17, GROUND + 1, 5), new BlockPos(20, GROUND + 1, 6),
                new BlockPos(12, GROUND + 1, 8)))
            h.setBlock(tree, Blocks.OAK_LOG);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":8}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == 8, "Not eight cobblestone: " + count(companion, Items.COBBLESTONE) + ", " + report);
            h.assertTrue(count(companion, Items.WOODEN_PICKAXE) + count(companion, Items.STONE_PICKAXE)
                    + count(companion, Items.IRON_PICKAXE) + count(companion, Items.DIAMOND_PICKAXE) >= 1, "No pickaxe was made: " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review (1): a small wall of the player's without a chest is no build site, and stays whole while stone lies about. */
    @GameTest(template = "empty", timeoutTicks = 5000)
    public static void aSmallCobblestoneWallWithoutAChestIsNotBroken(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        List<BlockPos> wall = new java.util.ArrayList<>();
        for (int x = 8; x <= 22; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) {
            BlockPos cell = new BlockPos(x, y, 22);
            placedByPlayer(h, companion, cell, Blocks.COBBLESTONE);
            wall.add(cell);
        }
        for (int x = 4; x <= 27; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) h.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":16}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == 16, "Not sixteen cobblestone: " + count(companion, Items.COBBLESTONE) + ", " + report);
            for (BlockPos cell : wall) h.assertBlockPresent(Blocks.COBBLESTONE, cell);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review (1): a player's track is not taken: rails are crafted from the iron, stick and bench in the bag. */
    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void railsOfAPlayersTrackAreNotTaken(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        companion.setItem(1, new ItemStack(Items.STICK, 1));
        companion.setItem(2, new ItemStack(Items.CRAFTING_TABLE, 1));
        List<BlockPos> track = new java.util.ArrayList<>();
        for (int x = 8; x <= 23; x++) {
            BlockPos cell = new BlockPos(x, GROUND + 1, 22);
            placedByPlayer(h, companion, cell, Blocks.RAIL);
            track.add(cell);
        }
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:rail\",\"count\":16}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.RAIL) >= 16, "Not sixteen rails: " + count(companion, Items.RAIL) + ", " + report);
            for (BlockPos cell : track) h.assertBlockPresent(Blocks.RAIL, cell);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review (2): sand nearby is dug for a sandstone house, not the house's own sandstone blocks. */
    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void sandstoneOfAHouseIsCraftedFromSand(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.IRON_SHOVEL));
        placedByPlayer(h, companion, new BlockPos(12, GROUND + 1, 20), Blocks.CHEST);
        List<BlockPos> house = new java.util.ArrayList<>();
        for (int x = 8; x <= 17; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) {
            BlockPos cell = new BlockPos(x, y, 22);
            placedByPlayer(h, companion, cell, Blocks.SANDSTONE);
            house.add(cell);
        }
        for (int x = 8; x <= 11; x++) for (int z = 13; z <= 16; z++) h.setBlock(new BlockPos(x, GROUND + 1, z), Blocks.SAND);
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:sandstone\",\"count\":4}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.SANDSTONE) >= 4, "Not four sandstone: " + count(companion, Items.SANDSTONE) + ", " + report);
            for (BlockPos cell : house) h.assertBlockPresent(Blocks.SANDSTONE, cell);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review (3): an order for an item without a block counts only the new ones, like every other direct order. */
    @GameTest(template = "empty", timeoutTicks = 1500)
    public static void anOrderForTorchesCountsOnlyNewOnes(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.TORCH, 5));
        companion.setItem(1, new ItemStack(Items.COAL, 1));
        companion.setItem(2, new ItemStack(Items.STICK, 1));
        companion.setItem(3, new ItemStack(Items.CRAFTING_TABLE, 1));
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:torch\",\"count\":4}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.TORCH) == 9, "Old torches answered for the new order: " + count(companion, Items.TORCH) + ", " + report);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review 2 (1): stone six blocks below a sand base, with a stair down to it, is mined before the player's wall. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void stoneSixBlocksBelowASandBaseIsMinedBeforeTheWall(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            for (int y = 0; y <= GROUND + 6; y++) {
                if (y == 0) h.setBlock(new BlockPos(x, y, z), border ? Blocks.BEDROCK : Blocks.STONE);
                else if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), border ? Blocks.BEDROCK : y == GROUND ? Blocks.SAND : Blocks.SANDSTONE);
                else if (border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            }
        }
        coverOutside(h);
        for (int x = 9; x <= 11; x++) for (int z = 18; z <= 21; z++) for (int y = GROUND + 1 - (z - 17); y <= GROUND + 6; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 8; x <= 15; x++) for (int z = 22; z <= 28; z++) for (int y = 1; y <= GROUND + 6; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 8; x <= 15; x++) for (int z = 22; z <= 28; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.SANDSTONE);
        for (int x = 8; x <= 15; x++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, 28), Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        List<BlockPos> wall = new java.util.ArrayList<>();
        for (int x = 8; x <= 22; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++) {
            BlockPos cell = new BlockPos(x, y, 30);
            placedByPlayer(h, companion, cell, Blocks.COBBLESTONE);
            wall.add(cell);
        }
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cobblestone\",\"count\":16}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.COBBLESTONE) == 16, "Not sixteen cobblestone: " + count(companion, Items.COBBLESTONE) + ", " + report);
            for (BlockPos cell : wall) h.assertBlockPresent(Blocks.COBBLESTONE, cell);
            h.assertTrue(report.contains("Готово"), "No success report: " + report);
        });
    }

    /** Review 2 (4): the fallback breaks only the order's own items: an iron pickaxe leaves the player's iron blocks whole. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void ironPickaxeOrderLeavesThePlayersIronBlocksAlone(GameTestHelper h) {
        ground(h);
        CompanionEntity companion = spawn(h);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(1, new ItemStack(Items.STICK, 2));
        companion.setItem(2, new ItemStack(Items.CRAFTING_TABLE, 1));
        List<BlockPos> blocks = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) {
            BlockPos cell = new BlockPos(8 + i, GROUND + 1, 22);
            placedByPlayer(h, companion, cell, Blocks.IRON_BLOCK);
            blocks.add(cell);
        }
        var future = run(h, companion, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:iron_pickaxe\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + companion.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(companion, Items.IRON_PICKAXE) == 0, "A pickaxe was made without ore: " + report);
            for (BlockPos cell : blocks) h.assertBlockPresent(Blocks.IRON_BLOCK, cell);
            h.assertTrue(report.toLowerCase(java.util.Locale.ROOT).contains("руд"), "No word about the ore: " + report);
        });
    }

    private static int indexOf(CompanionObtain.Plan plan, String type, String item) {
        for (int i = 0; i < plan.steps().size(); i++) if (plan.steps().get(i).type().equals(type) && plan.steps().get(i).item().equals(item)) return i;
        return -1;
    }
    private static List<String> types(CompanionObtain.Plan plan) { return plan.steps().stream().map(CompanionObtain.Step::type).toList(); }

    private static java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity companion, String json) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString(json));
        return CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-obtain", () -> false));
    }

    private static java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome> runGoal(GameTestHelper h, CompanionEntity companion, String json) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString(json));
        return CompanionPlanRunner.run(plan, CompanionServerPlanPort.forGoal(new CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-obtain-goal", () -> false));
    }

    private static void stoneRows(GameTestHelper h, Block block) {
        for (int row = 0; row < 4; row++) for (int x = 4; x <= 27; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++)
            h.setBlock(new BlockPos(x, y, 18 + row * 4), block);
    }

    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos cell, Block block) {
        h.setBlock(cell, block);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)),
                Blocks.GRASS_BLOCK.defaultBlockState(), player));
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            else if (border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        coverOutside(h);
    }

    /** The GameTest world's own stone lies a block under the arena floor: cover it, or a search about him sees stone no way reaches. */
    private static void coverOutside(GameTestHelper h) {
        for (int x = -18; x <= 50; x++) for (int z = -18; z <= 50; z++) {
            if (x >= 0 && x < 32 && z >= 0 && z < 32) continue;
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, -1, z), Blocks.BEDROCK);
        }
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 14, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(12, GROUND + 1, 14));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(32);
        return companion;
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
