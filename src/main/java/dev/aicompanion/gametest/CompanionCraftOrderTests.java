package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/** «Создай ведро», «скрафти 3 факела»: a thing by its name in the game is made without the model (stream 20.12). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCraftOrderTests {
    /** The game's Russian names of what the phrases are about; the test server runs en_us. */
    private static final Map<String, String> RU = Map.ofEntries(Map.entry("bucket", "Ведро"), Map.entry("water_bucket", "Ведро воды"),
            Map.entry("furnace", "Печь"), Map.entry("torch", "Факел"), Map.entry("stick", "Палка"), Map.entry("chest", "Сундук"),
            Map.entry("crafting_table", "Верстак"), Map.entry("compass", "Компас"), Map.entry("composter", "Компостница"),
            Map.entry("stone_sword", "Каменный меч"), Map.entry("wooden_axe", "Деревянный топор"), Map.entry("stone_pickaxe", "Каменная кирка"), Map.entry("iron_pickaxe", "Железная кирка"),
            Map.entry("oak_door", "Дубовая дверь"), Map.entry("spruce_door", "Еловая дверь"), Map.entry("oak_planks", "Дубовые доски"),
            Map.entry("glass", "Стекло"), Map.entry("saddle", "Седло"), Map.entry("brick", "Кирпич"), Map.entry("bricks", "Кирпичи"),
            Map.entry("stonecutter", "Камнерез"), Map.entry("bow", "Лук"), Map.entry("obsidian", "Обсидиан"),
            Map.entry("tripwire_hook", "Крюк"), Map.entry("bowl", "Миска"), Map.entry("anvil", "Наковальня"), Map.entry("cauldron", "Котёл"),
            Map.entry("stone", "Камень"), Map.entry("rail", "Рельсы"), Map.entry("shield", "Щит"), Map.entry("iron_sword", "Железный меч"),
            Map.entry("iron_boots", "Железные ботинки"), Map.entry("shears", "Ножницы"), Map.entry("coal", "Уголь"), Map.entry("clock", "Часы"),
            Map.entry("music_disc_5", "Пластинка"), Map.entry("music_disc_13", "Пластинка"),
            Map.entry("iron_ingot", "Железный слиток"), Map.entry("firework_rocket", "Фейерверк"), Map.entry("red_dye", "Красный краситель"),
            Map.entry("light_gray_carpet", "Светло-серый ковёр"), Map.entry("light_gray_stained_glass", "Светло-серое стекло"),
            Map.entry("light_gray_dye", "Светло-серый краситель"), Map.entry("shulker_box", "Шалкеровый ящик"), Map.entry("bread", "Хлеб"));

    private static String route(String phrase) {
        return CompanionLocalCommands.route(phrase, "Олег", item -> RU.getOrDefault(BuiltInRegistries.ITEM.getKey(item).getPath(), "?"));
    }

    @GameTest(template = "empty")
    public static void aThingByItsNameIsMadeWithoutTheModel(GameTestHelper h) {
        for (String[] said : new String[][]{
                {"создай ведро", "1 minecraft:bucket"}, {"Олег, скрафти 3 факела!", "3 minecraft:torch"}, {"сделай два ведра", "2 minecraft:bucket"},
                {"изготовь 5 вёдер", "5 minecraft:bucket"}, {"сделай 8 палок", "8 minecraft:stick"}, {"сделай печку", "1 minecraft:furnace"},
                {"создай новую печь", "1 minecraft:furnace"}, {"сделай ещё 2 печи, пожалуйста", "2 minecraft:furnace"},
                {"сделай верстак", "1 minecraft:crafting_table"}, {"сделай себе кирку каменную", "1 minecraft:stone_pickaxe"},
                {"скрафти стак факелов", "64 minecraft:torch"}, {"сделай факелы", "1 minecraft:torch"}, {"сделай палки", "1 minecraft:stick"}, {"сделай рельсы", "1 minecraft:rail"},
                {"сделай уголь", "1 minecraft:coal"}, {"сделай камень", "1 minecraft:stone"}, {"сделай 2 железных меча", "2 minecraft:iron_sword"},
                {"сделай щит", "1 minecraft:shield"}, {"сделай 2 щита", "2 minecraft:shield"}, {"сделай пару факелов", "2 minecraft:torch"},
                {"сделай железные ботинки", "1 minecraft:iron_boots"}, {"сделай часы", "1 minecraft:clock"},
                {"сделай мне факелы", "-1 minecraft:torch give"}, {"сделай мне ещё один железный меч", "1 minecraft:iron_sword give"},
                {"сделай мне новый железный меч", "-1 minecraft:iron_sword give"}, {"сделай мне ещё железный меч", "-1 minecraft:iron_sword give"}, {"сделай мне каменную кирку", "-1 minecraft:stone_pickaxe give"},
                {"сделай 3 штуки стекла", "3 minecraft:glass"}, {"сделай луки", "1 minecraft:bow"},
                {"сделай 2 наковальни", "2 minecraft:anvil"}, {"сделай 3 котла", "3 minecraft:cauldron"},
                {"сделай кирпич", "1 minecraft:brick"}, {"сделай кирпичи", "1 minecraft:bricks"},
                {"сделай мне ведро", "-1 minecraft:bucket give"}, {"скрафти для меня железную кирку", "-1 minecraft:iron_pickaxe give"},
                {"Сделай каменный меч и дай его мне", "-1 minecraft:stone_sword give"}, {"создай 2 факела, отдай мне", "2 minecraft:torch give"}, {"сделай мне один факел", "1 minecraft:torch give"},
                {"сделай светло-серый ковёр", "1 minecraft:light_gray_carpet"}, {"сделай светло-серое стекло", "1 minecraft:light_gray_stained_glass"},
                {"сделай мне светло-серый краситель", "-1 minecraft:light_gray_dye give"}}) {
            String command = route(said[0]);
            h.assertTrue(("companion work craft_item " + said[1]).equals(command), "«" + said[0] + "» became " + command);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void whatIsNoPlainOrderStaysWithTheModel(GameTestHelper h) {
        for (String phrase : List.of("сделай дверь", "сделай доски", "сделай меч", "сделай кирку", "сделай маску", "сделай полку", "сделай седло", "сделай компот",
                "сделай пластинку", "сделай крюк", "сделай угол", "сделай углы", "сделай 4 угла", "сделай час", "сделай ещё один щит", "сделай новый щит", "сделай пару железных ботинок", "сделай пару ножниц",
                "сделай красивый сундук", "сделай ведро воды", "сделай печь и верстак", "создай печь и приготовь в ней мясо", "сделай ведро, потом сходи за водой",
                "сделай 0 вёдер", "сделай светло-серый ковёр?", "сделай -серый краситель", "скрафти 100 факелов", "сделай все факелы", "сделай 2 ведра и 3 факела", "сделай ведро?", "не делай ведро",
                "сделай сундук у дома", "сделай что-нибудь", "ты сделал ведро", "сделай", "сделай мне")) {
            String command = route(phrase);
            h.assertTrue(command == null || !command.contains("craft_item"), "«" + phrase + "» became " + command);
        }
        // The grammars that read «сделай» before this one keep their phrases.
        h.assertTrue("companion work obtain_item 10 minecraft:obsidian".equals(route("сделай обсидиан")), "Obsidian: " + route("сделай обсидиан"));
        h.assertTrue("companion work obtain_item 1 minecraft:bed".equals(route("сделай кровать")), "Bed: " + route("сделай кровать"));
        h.succeed();
    }

    /** The stream's own order, from the words to the thing: the ingots of his bag become a bucket, and «мне» puts it at the player's feet. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theBucketOfTheStreamIsMade(GameTestHelper h) { run(h, "создай ведро", 1); }

    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theBucketForThePlayerIsHandedOver(GameTestHelper h) { run(h, "сделай мне ведро", 0); }

    /** One craft makes four, and all four go to the player: with the count of one he kept three. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void aWholeCraftOfTorchesIsHandedOver(GameTestHelper h) {
        run(h, "сделай мне факелы", Items.TORCH, 0, 4, new ItemStack(Items.COAL), new ItemStack(Items.STICK));
    }

    /** No number said: all one craft of the recipe the materials allow makes, not the count of the thing's usual recipe (review of #495). */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void allTheIngotsOfABlockAreHandedOverAndTheOldOnesStay(GameTestHelper h) {
        run(h, "Сделай мне железные слитки", Items.IRON_INGOT, 2, 9, new ItemStack(Items.IRON_BLOCK), new ItemStack(Items.IRON_INGOT, 2));
    }

    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void allTheRocketsOfACraftAreHandedOver(GameTestHelper h) {
        run(h, "Сделай мне фейерверки", Items.FIREWORK_ROCKET, 0, 3, new ItemStack(Items.PAPER), new ItemStack(Items.GUNPOWDER));
    }

    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void allTheDyeOfARoseBushIsHandedOver(GameTestHelper h) {
        run(h, "Сделай мне красный краситель", Items.RED_DYE, 0, 2, new ItemStack(Items.ROSE_BUSH));
    }

    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void twoBambooMakeTheStickWithNoTreeSought(GameTestHelper h) {
        run(h, "Сделай мне палки", Items.STICK, 0, 1, new ItemStack(Items.BAMBOO, 2));
    }

    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void aNumberSaidStaysExact(GameTestHelper h) {
        run(h, "сделай мне три факела", Items.TORCH, 1, 3, new ItemStack(Items.COAL), new ItemStack(Items.STICK));
    }

    /** No recipe fits the bag: the craft becomes «get it», here a smelt, and what that made is handed over. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void anIngotSmeltedForWantOfABlockIsHandedOver(GameTestHelper h) {
        h.setBlock(new BlockPos(3, 1, 6), Blocks.FURNACE);
        run(h, "Сделай мне железные слитки", Items.IRON_INGOT, 2, 1,
                new ItemStack(Items.RAW_IRON), new ItemStack(Items.COAL), new ItemStack(Items.IRON_INGOT, 2));
    }

    /** An urgent order put the plan aside before the craft: «продолжай» still hands over the whole craft. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void aPlanPutAsideStillHandsTheWholeCraft(GameTestHelper h) {
        run(h, "сделай мне факелы", true, 0, 0, Items.TORCH, 2, 4, new ItemStack(Items.COAL), new ItemStack(Items.STICK), new ItemStack(Items.TORCH, 2));
    }

    /** His own worn pickaxe lies first in the bag: the player gets the new one. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theNewToolIsHandedOverNotHisWornOne(GameTestHelper h) {
        run(h, "сделай мне каменную кирку", Items.STONE_PICKAXE, 1, 1, worn(Items.STONE_PICKAXE), new ItemStack(Items.COBBLESTONE, 3), new ItemStack(Items.STICK, 2));
    }

    /** His own named bucket lies first in the bag: the player gets the new one, by its components and not by its kind (third review of #495). */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theNewBucketIsHandedOverNotHisNamedOne(GameTestHelper h) {
        run(h, "Сделай мне ведро", Items.BUCKET, 1, 1, named(Items.BUCKET), new ItemStack(Items.IRON_INGOT, 3));
    }

    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void allTheNewTorchesAreHandedOverAndNotHisNamedOne(GameTestHelper h) {
        run(h, "Сделай мне факелы", Items.TORCH, 1, 4, named(Items.TORCH), new ItemStack(Items.COAL), new ItemStack(Items.STICK));
    }

    /** The full box of the same colour is his: it would go with all that is in it. */
    @GameTest(template = "large_search", timeoutTicks = 800)
    public static void theNewShulkerBoxIsHandedOverNotHisFullOne(GameTestHelper h) {
        ItemStack full = new ItemStack(Items.SHULKER_BOX);
        full.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 5))));
        run(h, "Сделай мне шалкеровый ящик", Items.SHULKER_BOX, 1, 1, full, new ItemStack(Items.CHEST), new ItemStack(Items.SHULKER_SHELL, 2));
    }

    /** The sword made for the player got worn before the hand-over: his own whole named one does not pass for it when the order is said again. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void hisNamedSwordDoesNotPassForTheOneMadeForThePlayer(GameTestHelper h) {
        Scene s = scene(h, TABLE, named(Items.IRON_SWORD), new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STICK, 2));
        CompanionEntity c = s.c();
        var order = CompanionLocalCommands.actions(route("сделай мне железный меч"));
        var future = play(h, c, order, () -> count(c, Items.IRON_SWORD) >= 2).thenCompose(stopped -> {
            for (int slot = -1; slot < c.getContainerSize(); slot++) {
                ItemStack stack = slot < 0 ? c.getMainHandItem() : c.getItem(slot);
                if (stack.is(Items.IRON_SWORD) && !stack.has(DataComponents.CUSTOM_NAME)) stack.setDamageValue(50);
            }
            return play(h, c, order, () -> false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            check(h, s, Items.IRON_SWORD, 2, 1, future.join().report());
        });
    }

    /** The first sword is given away, so the second order right after it makes another and does not take his own. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void theSameOrderAgainMakesAnotherAndLeavesHisOwn(GameTestHelper h) {
        run(h, "сделай мне железный меч; сделай мне железный меч", Items.IRON_SWORD, 1, 2, worn(Items.IRON_SWORD), new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STICK, 2));
    }

    /** «Себе», then «мне»: «I have just made it» is about his own order, the player's gets a new one (review of #495). */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aSwordForThePlayerRightAfterHisOwnIsANewOne(GameTestHelper h) {
        run(h, "сделай себе железный меч; сделай мне железный меч", Items.IRON_SWORD, 1, 1, new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STICK, 2));
    }

    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aPickaxeForThePlayerRightAfterHisOwnIsANewOne(GameTestHelper h) {
        run(h, "сделай себе каменную кирку; сделай мне каменную кирку", Items.STONE_PICKAXE, 1, 1, new ItemStack(Items.COBBLESTONE, 6), new ItemStack(Items.STICK, 4));
    }

    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void oneSwordSaidByNumberIsANewOneToo(GameTestHelper h) {
        run(h, "сделай себе железный меч; сделай мне один железный меч", Items.IRON_SWORD, 1, 1, new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STICK, 2));
    }

    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void hisOwnSwordRightAfterThePlayersIsMade(GameTestHelper h) {
        run(h, "сделай мне железный меч; сделай себе железный меч", Items.IRON_SWORD, 1, 1, new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STICK, 2));
    }

    /** Each craft says whom the latest one is for: the sword made «себе» in between stays with him. */
    @GameTest(template = "large_search", timeoutTicks = 1800)
    public static void hisOwnSwordBetweenTwoForThePlayerStaysWithHim(GameTestHelper h) {
        run(h, "сделай мне железный меч; сделай себе железный меч; сделай мне железный меч", Items.IRON_SWORD, 1, 2,
                new ItemStack(Items.IRON_INGOT, 6), new ItemStack(Items.STICK, 3));
    }

    /** The second sword needs its ingots smelted first: the craft becomes «get it», whose own craft is for the player too. */
    @GameTest(template = "large_search", timeoutTicks = 1800)
    public static void aSwordSmeltedForThePlayerRightAfterHisOwnIsANewOne(GameTestHelper h) {
        h.setBlock(new BlockPos(3, 1, 6), Blocks.FURNACE);
        run(h, "сделай себе железный меч; сделай мне железный меч", Items.IRON_SWORD, 1, 1,
                new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.RAW_IRON, 2), new ItemStack(Items.COAL), new ItemStack(Items.STICK, 2));
    }

    @GameTest(template = "large_search", timeoutTicks = 1800)
    public static void withNothingForANewSwordHisOwnStays(GameTestHelper h) {
        run(h, "сделай себе железный меч; сделай мне железный меч", Items.IRON_SWORD, 1, 0, new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.STICK));
    }

    /** «Стой» right after the craft and «продолжай»: only the hand-over is left, the second set of materials stays in the bag. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void stoppedBetweenTheCraftAndTheHandOverHeKeepsOnlyTheOldOnes(GameTestHelper h) {
        run(h, "сделай мне факелы", false, 3, 1, Items.TORCH, 2, 4, new ItemStack(Items.COAL, 2), new ItemStack(Items.STICK, 2), new ItemStack(Items.TORCH, 2));
    }

    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void stoppedAfterTheOnlyCraftThereIsHeJustHandsItOver(GameTestHelper h) {
        run(h, "сделай мне факелы", false, 3, 0, Items.TORCH, 2, 4, new ItemStack(Items.COAL), new ItemStack(Items.STICK), new ItemStack(Items.TORCH, 2));
    }

    /**
     * The game's port reads a walk's result once a second: a «стой» heard after the craft at the bench must not lose that it was done.
     * A chest stacks, so no «I have just made it» hides a second craft.
     */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void stoppedAsTheCraftAtAFarBenchEndsHeDoesNotMakeASecond(GameTestHelper h) {
        Scene s = scene(h, new BlockPos(12, 1, 12), new ItemStack(Items.OAK_PLANKS, 16));
        var order = CompanionLocalCommands.actions(route("сделай мне сундук"));
        var port = CompanionServerPlanPort.forGoal(new CompanionPlanScheduler(h.getLevel().getServer()), s.c().getOwnerId(), "gametest-craft-order", () -> count(s.c(), Items.CHEST) >= 1);
        var future = CompanionPlanRunner.run(order, port).thenCompose(stopped -> {
            s.c().deferPlan(stopped.rest(), s.c().planDeferToken());
            return play(h, s.c(), GO_ON, () -> false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            check(h, s, Items.CHEST, 0, 1, future.join().report());
            h.assertTrue(count(s.c(), Items.OAK_PLANKS) == 8, "A second craft: " + s.c().getStoredItemsSummary());
        });
    }

    /** «Стой» before the hand-over, then the order again instead of «продолжай»: the sword made for the player is the one he gets. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void theOrderSaidAgainAfterAStopHandsOverTheSwordMadeForThePlayer(GameTestHelper h) {
        Scene s = scene(h, TABLE, worn(Items.IRON_SWORD), new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.STICK));
        var order = CompanionLocalCommands.actions(route("сделай мне железный меч"));
        var future = play(h, s.c(), order, () -> count(s.c(), Items.IRON_SWORD) >= 2).thenCompose(stopped -> play(h, s.c(), order, () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            check(h, s, Items.IRON_SWORD, 1, 1, future.join().report());
        });
    }

    /** He could not get to the player with it: asked again, he hands that one over. */
    @GameTest(template = "large_search", timeoutTicks = 2000)
    public static void theOrderSaidAgainAfterAFailedHandOverGivesThatSword(GameTestHelper h) {
        Scene s = scene(h, TABLE, new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.STICK));
        box(h, Blocks.BEDROCK);
        var order = CompanionLocalCommands.actions(route("сделай мне железный меч"));
        var future = play(h, s.c(), order, () -> false).thenCompose(failed -> {
            h.assertTrue(count(s.c(), Items.IRON_SWORD) == 1, "Handed through a wall: " + failed.report());
            box(h, Blocks.AIR);
            return play(h, s.c(), order, () -> false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            check(h, s, Items.IRON_SWORD, 0, 1, future.join().report());
        });
    }

    /** The order is over with the hand-over: the sword he then makes for his own work is not «already made» for the player. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void whatHeMakesForHisWorkAfterTheHandOverIsHis(GameTestHelper h) {
        Scene s = scene(h, TABLE, new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STICK, 2));
        var future = play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне железный меч")), () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            if (count(s.c(), Items.IRON_SWORD) == 0) h.assertTrue(s.c().craftItemResult("minecraft:iron_sword", 1).success(), "No sword of his own");
            check(h, s, Items.IRON_SWORD, 1, 1, future.join().report());
            h.assertTrue(s.c().owed("minecraft:iron_sword") == 0, "His own sword is taken for the player's");
        });
    }

    /** The way to the player is dark: he does not light it with the torches he brings, nor makes them up with his named one (fourth review of #495). */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void inTheDarkAllTheNewTorchesReachThePlayer(GameTestHelper h) {
        inTheDark(h, "сделай мне факелы", new BlockPos(18, 1, 18), 0, 1, new ItemStack(Items.COAL), new ItemStack(Items.STICK), named(Items.TORCH));
    }

    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void inTheDarkTheNumberSaidIsOfNewTorches(GameTestHelper h) {
        inTheDark(h, "сделай мне 4 факела", new BlockPos(18, 1, 18), 0, 1, new ItemStack(Items.COAL), new ItemStack(Items.STICK), named(Items.TORCH));
    }

    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void inTheDarkWithNoTorchOfHisOwnHeSetsNone(GameTestHelper h) {
        inTheDark(h, "сделай мне факелы", new BlockPos(18, 1, 18), 0, 0, new ItemStack(Items.COAL), new ItemStack(Items.STICK));
    }

    /** His own torches burn on the way to the coal: the craft made four all the same. */
    @GameTest(template = "large_search", timeoutTicks = 3600)
    public static void hisTorchesSetOnTheWayToTheCoalAreNotTakenOffTheGift(GameTestHelper h) {
        for (int z = 1; z <= 4; z++) h.setBlock(new BlockPos(18, 1, z), Blocks.COAL_ORE);
        inTheDark(h, "сделай мне факелы", new BlockPos(6, 1, 3), 0, 3, new ItemStack(Items.TORCH, 4), new ItemStack(Items.STICK, 4), new ItemStack(Items.STONE_PICKAXE));
    }

    /** His own iron pickaxe breaks on the ore for the new one: one before, one after, and that one is the player's. */
    @GameTest(template = "large_search", timeoutTicks = 3600)
    public static void hisOldPickaxeBrokenOnTheWayDoesNotKeepTheNewOne(GameTestHelper h) {
        h.setBlock(new BlockPos(3, 1, 6), Blocks.FURNACE);
        for (int x = 9; x <= 11; x++) h.setBlock(new BlockPos(x, 1, 9), Blocks.IRON_ORE);
        ItemStack last = new ItemStack(Items.IRON_PICKAXE);
        last.setDamageValue(last.getMaxDamage() - 1);
        Scene s = scene(h, TABLE, last, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.COAL, 2), new ItemStack(Items.STICK, 2));
        ends(h, s, Items.IRON_PICKAXE, 0, 1, play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне железную кирку")), () -> false));
    }

    /** Wounded, he eats one of his loaves once the new one is made and before it is handed over. */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void aLoafEatenOnTheWayDoesNotKeepTheNewOne(GameTestHelper h) {
        Scene s = scene(h, new BlockPos(12, 1, 12), new ItemStack(Items.BREAD, 2), new ItemStack(Items.WHEAT, 3));
        s.c().setHealth(s.c().getMaxHealth() - 6);
        var plan = play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне хлеб")), () -> false);
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            check(h, s, Items.BREAD, 1, 1, plan.join().report());
        });
    }

    /** Wounded and with no other food: the loaf made for the player is not his meal on the way (review of 24.12). */
    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void theLoafMadeForThePlayerIsNotHisMeal(GameTestHelper h) { bread(h, "сделай мне хлеб", 1); }

    @GameTest(template = "large_search", timeoutTicks = 1600)
    public static void theLoavesMadeForThePlayerAreNotHisMeal(GameTestHelper h) { bread(h, "сделай мне 3 хлеба", 3); }

    private static void bread(GameTestHelper h, String phrase, int loaves) {
        Scene s = scene(h, TABLE, new ItemStack(Items.WHEAT, loaves * 3));
        for (int x = 0; x < 30; x++) for (int z = 0; z < 30; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        BlockPos far = h.absolutePos(new BlockPos(28, 1, 28));
        s.owner().teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        s.c().setHealth(s.c().getMaxHealth() - 6);
        ends(h, s, Items.BREAD, 0, loaves, play(h, s.c(), CompanionLocalCommands.actions(route(phrase)), () -> false));
    }

    /** The axe he makes for himself to fell the tree for the ordered one is his. */
    @GameTest(template = "large_search", timeoutTicks = 3600)
    public static void theAxeHeMakesToFellTheTreeStaysHis(GameTestHelper h) {
        Scene s = scene(h, TABLE);
        for (int x : new int[]{10, 12}) {
            for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(x, y, 10), Blocks.OAK_LOG);
            for (BlockPos leaf : BlockPos.betweenClosed(new BlockPos(x - 1, 5, 9), new BlockPos(x + 1, 6, 11)))
                if (h.getBlockState(leaf).isAir()) h.setBlock(leaf, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1));
        }
        ends(h, s, Items.WOODEN_AXE, 1, 1, play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне деревянный топор")), () -> false));
    }

    /** «2 ведра» with an empty one lying near: one is picked up, one made, and both are the player's. */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void aBucketPickedUpForTheNumberSaidIsHandedOverToo(GameTestHelper h) {
        Scene s = scene(h, TABLE, new ItemStack(Items.IRON_INGOT, 3));
        h.spawnItem(Items.BUCKET, 9.5F, 1, 9.5F);
        ends(h, s, Items.BUCKET, 0, 2, play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне 2 ведра")), () -> false));
    }

    /** «Стой», then a sword for himself, then the player's order again: that in his bag was the player's, so he made his own. */
    @GameTest(template = "large_search", timeoutTicks = 2000)
    public static void aSwordForHimselfInThePauseIsMade(GameTestHelper h) {
        Scene s = scene(h, TABLE, new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STICK, 2));
        ends(h, s, Items.IRON_SWORD, 1, 1, play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне железный меч")), () -> count(s.c(), Items.IRON_SWORD) >= 1).thenCompose(stopped -> {
            s.c().deferPlan(stopped.rest(), s.c().planDeferToken());
            return play(h, s.c(), CompanionLocalCommands.actions(route("сделай себе железный меч")), () -> false);
        }).thenCompose(own -> play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне железный меч")), () -> false)));
    }

    /** Not only the single things: the bucket that did not reach the player is handed over, and no iron is sought for another. */
    @GameTest(template = "large_search", timeoutTicks = 2000)
    public static void theOrderSaidAgainAfterAFailedHandOverGivesThatBucket(GameTestHelper h) { againAfterAWall(h, "сделай мне ведро", Items.BUCKET, 0, 1, new ItemStack(Items.IRON_INGOT, 3)); }

    @GameTest(template = "large_search", timeoutTicks = 2000)
    public static void theNumberSaidAgainAfterAFailedHandOverIsOfThoseTorches(GameTestHelper h) {
        againAfterAWall(h, "сделай мне 3 факела", Items.TORCH, 1, 3, new ItemStack(Items.COAL), new ItemStack(Items.STICK));
    }

    /** «Стой», then a bucket for himself, then «продолжай»: his own stays with him. */
    @GameTest(template = "large_search", timeoutTicks = 2000)
    public static void theBucketMadeForHimselfInThePauseStaysHis(GameTestHelper h) {
        Scene s = scene(h, TABLE, new ItemStack(Items.IRON_INGOT, 6));
        ends(h, s, Items.BUCKET, 1, 1, play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне ведро")), () -> count(s.c(), Items.BUCKET) >= 1).thenCompose(stopped -> {
            s.c().deferPlan(stopped.rest(), s.c().planDeferToken());
            return play(h, s.c(), CompanionLocalCommands.actions(route("сделай себе ведро")), () -> false);
        }).thenCompose(own -> play(h, s.c(), GO_ON, () -> false)));
    }

    /** The order while the player is behind a wall, then the same one with the wall gone. */
    private static void againAfterAWall(GameTestHelper h, String phrase, Item made, int kept, int given, ItemStack... bag) {
        Scene s = scene(h, TABLE, bag);
        box(h, Blocks.BEDROCK);
        var order = CompanionLocalCommands.actions(route(phrase));
        ends(h, s, made, kept, given, play(h, s.c(), order, () -> false).thenCompose(failed -> {
            h.assertTrue(count(s.c(), made) == kept + given, "Handed through a wall: " + failed.report());
            box(h, Blocks.AIR);
            return play(h, s.c(), order, () -> false);
        }));
    }

    /** A dark hall with a light only where he stands. Four torches go to the player; of his own {@code least} to {@code most} are left. */
    private static void inTheDark(GameTestHelper h, String phrase, BlockPos stand, int least, int most, ItemStack... bag) {
        Scene s = scene(h, new BlockPos(3, 1, 5), bag);
        for (int x = 0; x < 30; x++) for (int z = 0; z < 30; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, 4, z), Blocks.BEDROCK);
            if (x == 0 || z == 0 || x == 29 || z == 29) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        h.setBlock(new BlockPos(4, 0, 4), Blocks.GLOWSTONE);
        BlockPos at = h.absolutePos(stand);
        s.owner().teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        s.c().setFollowing(false);
        var plan = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome>>();
        // The light of the hall is settled by then.
        h.runAfterDelay(40, () -> plan.set(play(h, s.c(), CompanionLocalCommands.actions(route(phrase)), () -> false)));
        h.succeedWhen(() -> {
            h.assertTrue(plan.get() != null && plan.get().isDone() && !plan.get().isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            int left = count(s.c(), Items.TORCH);
            h.assertTrue(left >= least && left <= most, "He has " + left + " torches: " + plan.get().join().report());
            check(h, s, Items.TORCH, left, 4, plan.get().join().report());
        });
    }

    private static void ends(GameTestHelper h, Scene s, Item made, int kept, int given, java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome> plan) {
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            check(h, s, made, kept, given, plan.join().report());
        });
    }

    /** Walls and a lid round the player's cell. */
    private static void box(GameTestHelper h, net.minecraft.world.level.block.Block block) {
        for (int x = 5; x <= 7; x++) for (int z = 3; z <= 5; z++) for (int y = 1; y <= 3; y++)
            if (x != 6 || z != 4 || y == 3) h.setBlock(new BlockPos(x, y, z), block);
    }

    /** What was made is gone by «продолжай»: nothing is handed over, and never «0», which is all he has. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void withTheNewTorchesGoneHisOldOnesStay(GameTestHelper h) {
        Scene s = scene(h, TABLE, new ItemStack(Items.TORCH, 2), new ItemStack(Items.COAL), new ItemStack(Items.STICK));
        var future = play(h, s.c(), CompanionLocalCommands.actions(route("сделай мне факелы")), () -> count(s.c(), Items.TORCH) >= 3).thenCompose(stopped -> {
            s.c().deferPlan(stopped.rest(), s.c().planDeferToken());
            for (int slot = 0; slot < s.c().getContainerSize(); slot++) if (s.c().getItem(slot).is(Items.TORCH)) s.c().setItem(slot, ItemStack.EMPTY);
            s.c().setItem(0, new ItemStack(Items.TORCH, 2));
            return play(h, s.c(), GO_ON, () -> false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + s.c().getLastTaskResult());
            String report = future.join().report();
            check(h, s, Items.TORCH, 2, 0, report);
            h.assertTrue(report.contains("своё не отдаю"), "No reason said: " + report);
        });
    }

    private static ItemStack worn(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue(50);
        return stack;
    }

    private static ItemStack named(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Старый"));
        return stack;
    }

    private static final BlockPos TABLE = new BlockPos(5, 1, 6);
    private static final List<PlannedAction> GO_ON = List.of(new PlannedAction("goal_resume", 0, 1, ""));

    private record Scene(CompanionEntity c, ServerPlayer owner, ItemStack[] bag) { }

    private static Scene scene(GameTestHelper h, BlockPos table, ItemStack... bag) {
        for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        BlockPos at = new BlockPos(4, 1, 4);
        h.setBlock(table, Blocks.CRAFTING_TABLE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(6, 1, 4));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot].copy());
        return new Scene(c, owner, bag);
    }

    private static void run(GameTestHelper h, String phrase, int kept) {
        run(h, phrase, Items.BUCKET, kept, 1 - kept, new ItemStack(Items.IRON_INGOT, 3));
    }

    private static void run(GameTestHelper h, String phrase, Item made, int kept, int given, ItemStack... bag) {
        run(h, phrase, false, 0, 0, made, kept, given, bag);
    }

    /** Orders said in a row have «; » between them. {@code aside}: the order is put aside first; {@code stopAt}: «стой» once he has so many of the thing, then «продолжай». {@code spare}: of each material left. */
    private static void run(GameTestHelper h, String phrase, boolean aside, int stopAt, int spare, Item made, int kept, int given, ItemStack... bag) {
        Scene s = scene(h, TABLE, bag);
        CompanionEntity c = s.c();
        var orders = java.util.Arrays.stream(phrase.split("; ")).map(said -> CompanionLocalCommands.actions(route(said))).toList();
        if (aside) c.deferPlan(orders.getFirst(), c.planDeferToken());
        var future = play(h, c, aside ? GO_ON : orders.getFirst(), () -> stopAt > 0 && count(c, made) >= stopAt);
        if (stopAt > 0) future = future.thenCompose(stopped -> {
            // The queue of orders puts the rest aside on «стой» (CompanionParkLink).
            c.deferPlan(stopped.rest(), c.planDeferToken());
            return play(h, c, GO_ON, () -> false);
        });
        for (var order : orders.subList(1, orders.size())) future = future.thenCompose(done -> play(h, c, order, () -> false));
        var last = future;
        h.succeedWhen(() -> {
            h.assertTrue(last.isDone() && !last.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            String report = last.join().report();
            for (ItemStack part : bag) h.assertTrue(part.is(made) || count(c, part.getItem()) == spare, "Materials: " + c.getStoredItemsSummary() + ", " + report);
            check(h, s, made, kept, given, report);
        });
    }

    private static void check(GameTestHelper h, Scene s, Item made, int kept, int given, String report) {
        // Also what still flies to the player: a worn one in the air is as much given away as in his bag.
        var gifts = java.util.stream.Stream.concat(s.owner().getInventory().items.stream(), h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                s.owner().getBoundingBox().inflate(6)).stream().map(net.minecraft.world.entity.item.ItemEntity::getItem)).filter(stack -> stack.is(made)).toList();
        h.assertTrue(gifts.stream().noneMatch(ItemStack::isDamaged), "The player got his worn one: " + report);
        h.assertTrue(gifts.stream().noneMatch(stack -> stack.has(DataComponents.CUSTOM_NAME) || !stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).equals(ItemContainerContents.EMPTY)),
                "The player got his own named or full one: " + gifts + ", " + report);
        h.assertTrue(count(s.c(), made) == kept, "Bag: " + s.c().getStoredItemsSummary() + ", " + report);
        int got = gifts.stream().mapToInt(ItemStack::getCount).sum();
        h.assertTrue(got == given, "The player got " + got + " of " + given + ": " + report);
    }

    private static java.util.concurrent.CompletableFuture<CompanionPlanRunner.Outcome> play(GameTestHelper h, CompanionEntity c, List<PlannedAction> plan, java.util.function.BooleanSupplier stop) {
        return CompanionPlanRunner.run(plan, new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-craft-order", stop));
    }

    private static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }
}
