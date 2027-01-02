package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionSampleOrder;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSampleOrderTests {
    @GameTest(template = "empty")
    public static void samplePhrasesFreezeTheExactItemAndQuantity(GameTestHelper h) {
        for (String phrase : List.of("принеси таких же столькоже", "Олег, принеси еще таких!",
                "принеси столько же", "принеси тогоже", "принеси такоеже", "Можешь принести ещё столько же?",
                "йоу принеси такихже", "Бро, принеси ещё таких!", "Принеси мне, пожалуйста, такую же")) {
            h.assertTrue(CompanionSampleOrder.matches(phrase), "Not recognized: " + phrase);
        }
        for (String phrase : List.of("не принеси таких же", "принеси еще таких же брёвен",
                "ты говорил «принеси таких же»", "принеси таких же и выкопай землю")) {
            h.assertTrue(!CompanionSampleOrder.matches(phrase), "Captured an unrelated order: " + phrase);
        }
        h.assertTrue(!CompanionPlanCodec.ACTIONS.contains(CompanionSampleOrder.ACTION), "The model can start a sample order");
        var stack = new ItemStack(Items.OAK_LOG, 2);
        var action = CompanionSampleOrder.action(stack);
        stack.setCount(1);
        h.assertTrue(action.item().equals("minecraft:oak_log") && action.count() == 2, "The action lost the original sample");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void twoLogsInTheBagAreDeliveredWithoutChopping(GameTestHelper h) {
        Scene scene = scene(h);
        scene.companion.setItem(0, new ItemStack(Items.OAK_LOG, 9));
        scene.companion.setItem(1, new ItemStack(Items.BIRCH_LOG, 4));
        BlockPos trunk = new BlockPos(22, 3, 11);
        for (int height = 0; height < 6; height++) h.setBlock(trunk.above(height), Blocks.OAK_LOG);
        var order = run(h, scene, Items.OAK_LOG, 2, new AtomicBoolean());
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.OAK_LOG, 2, 2);
            h.assertTrue(!scene.companion.autonomyLine().contains("Пойду добуду"), "He announced a harvest with enough in his bag");
            for (int height = 0; height < 6; height++)
                h.assertTrue(h.getBlockState(trunk.above(height)).is(Blocks.OAK_LOG), "He cut wood he already had");
            h.assertTrue(scene.companion.carriedCount("minecraft:oak_log") == 7, "The bag did not lose exactly two logs");
            h.assertTrue(scene.companion.carriedCount("minecraft:birch_log") == 4, "The other wood was used");
            h.assertTrue(scene.player.getInventory().countItem(Items.OAK_LOG) == 2, "The work waited for pickup");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void sampleUsesBagThenHomeThenPlayerChests(GameTestHelper h) {
        Scene scene = scene(h);
        ChestBlockEntity home = chest(h, 5, Items.ENDER_PEARL, 3);
        ChestBlockEntity nearPlayer = chest(h, 25, Items.ENDER_PEARL, 6);
        scene.companion.setItem(0, new ItemStack(Items.ENDER_PEARL, 2));
        var order = run(h, scene, Items.ENDER_PEARL, 8, new AtomicBoolean());
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.ENDER_PEARL, 8, 8);
            h.assertTrue(home.getItem(0).isEmpty() && nearPlayer.getItem(0).getCount() == 3, "Storage order or amount was wrong");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1400)
    public static void sampleDeliversAndReportsOnlyWhatWasFound(GameTestHelper h) {
        Scene scene = scene(h);
        chest(h, 7, Items.ENDER_PEARL, 5);
        var order = run(h, scene, Items.ENDER_PEARL, 8, new AtomicBoolean());
        h.succeedWhen(() -> verifyDelivery(h, scene, order, Items.ENDER_PEARL, 5, 8));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1400)
    public static void sampleDoesNotChopASimilarTree(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos other = new BlockPos(23, 3, 12);
        BlockPos wanted = new BlockPos(18, 3, 12);
        h.setBlock(other, Blocks.BIRCH_LOG);
        h.setBlock(wanted, Blocks.OAK_LOG);
        var order = run(h, scene, Items.OAK_LOG, 1, new AtomicBoolean());
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.OAK_LOG, 1, 1);
            h.assertTrue(h.getBlockState(other).is(Blocks.BIRCH_LOG) && h.getBlockState(wanted).isAir(), "Wrong tree or no real harvest");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1400)
    public static void stoppedSampleDoesNotDeliverAfterCancellation(GameTestHelper h) {
        Scene scene = scene(h);
        ChestBlockEntity home = chest(h, 5, Items.ENDER_PEARL, 5);
        AtomicBoolean cancelled = new AtomicBoolean();
        var order = run(h, scene, Items.ENDER_PEARL, 5, cancelled);
        h.runAfterDelay(2, () -> {
            cancelled.set(true);
            scene.companion.stopGathering();
        });
        h.succeedWhen(() -> {
            h.assertTrue(order.result.isDone() && order.result.join().cancelled(), "The plan kept going after cancellation");
            h.assertTrue(home.getItem(0).getCount() == 5, "A cancelled walk took things anyway");
            h.assertTrue(delivered(h, scene, Items.ENDER_PEARL) == 0, "A cancelled order still delivered an item");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2000)
    public static void sampleSearches32BlocksAroundThePlayerForHay(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos player = h.absolutePos(new BlockPos(3, 3, 3));
        scene.player.teleportTo(player.getX() + .5, player.getY(), player.getZ() + .5);
        BlockPos near = new BlockPos(19, 3, 18);
        BlockPos inside = new BlockPos(25, 3, 26);
        BlockPos outside = new BlockPos(27, 3, 26);
        for (BlockPos pos : List.of(near, inside, outside)) h.setBlock(pos, Blocks.HAY_BLOCK);
        BlockPos tree = new BlockPos(24, 3, 12);
        BlockPos soil = new BlockPos(25, 2, 13);
        h.setBlock(tree, Blocks.OAK_LOG);
        h.setBlock(tree.above(), Blocks.OAK_LOG);
        h.setBlock(soil, Blocks.DIRT);
        var order = run(h, scene, Items.HAY_BLOCK, 2, new AtomicBoolean());
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.HAY_BLOCK, 2, 2);
            h.assertTrue(scene.companion.autonomyLine().startsWith("Пойду добуду") && scene.companion.autonomyLine().contains("×2"),
                    "He did not announce the missing item count: " + scene.companion.autonomyLine());
            h.assertTrue(h.getBlockState(near).isAir() && h.getBlockState(inside).isAir(), "No real hay was harvested inside 32 blocks");
            h.assertTrue(h.getBlockState(outside).is(Blocks.HAY_BLOCK), "The bale outside the radius was harvested");
            h.assertTrue(h.getBlockState(tree).is(Blocks.OAK_LOG) && h.getBlockState(tree.above()).is(Blocks.OAK_LOG), "The hay order cut a tree");
            h.assertTrue(h.getBlockState(soil).is(Blocks.DIRT), "The hay order dug dirt");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void sampleLeavesAnythingOutsideThePlayersRadius(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos player = h.absolutePos(new BlockPos(3, 3, 3));
        scene.player.teleportTo(player.getX() + .5, player.getY(), player.getZ() + .5);
        BlockPos outside = new BlockPos(27, 3, 26);
        h.setBlock(outside, Blocks.HAY_BLOCK);
        var order = run(h, scene, Items.HAY_BLOCK, 1, new AtomicBoolean());
        h.onEachTick(() -> {
            long question = scene.companion.sampleCraftQuestion();
            if (question != 0) CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(), question, false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(order.result.isDone() && !order.result.isCompletedExceptionally(), "Search unfinished");
            h.assertTrue(order.result.join().report().contains("крафт отменил"), "He should ask rather than collect the out-of-range bale");
            h.assertTrue(h.getBlockState(outside).is(Blocks.HAY_BLOCK) && delivered(h, scene, Items.HAY_BLOCK) == 0,
                    "An item outside the radius was used");
            h.assertTrue(scene.companion.isFollowing(), "The companion did not resume following after a miss");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1400)
    public static void sampleMinesOnlyTheShortfallAfterTheChest(GameTestHelper h) {
        Scene scene = scene(h);
        scene.companion.setItem(0, new ItemStack(Items.OAK_LOG));
        ChestBlockEntity storage = chest(h, 23, Items.OAK_LOG, 1);
        BlockPos trunk = new BlockPos(19, 3, 12);
        for (int height = 0; height < 5; height++) h.setBlock(trunk.above(height), Blocks.OAK_LOG);
        h.setBlock(trunk.above(5), Blocks.OAK_LEAVES);
        var order = run(h, scene, Items.OAK_LOG, 3, new AtomicBoolean());
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.OAK_LOG, 3, 3);
            h.assertTrue(storage.getItem(0).isEmpty(), "The chest was skipped");
            long logs = java.util.stream.IntStream.range(0, 5).filter(height -> h.getBlockState(trunk.above(height)).is(Blocks.OAK_LOG)).count();
            h.assertTrue(logs == 4 && scene.companion.autonomyLine().contains("×1"), "More than the single missing log was cut");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sampleBringsTheSameAmountOfWheatAndReplants(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos first = new BlockPos(20, 3, 14);
        BlockPos second = new BlockPos(19, 3, 14);
        BlockPos growing = new BlockPos(22, 3, 14);
        var wheat = (net.minecraft.world.level.block.CropBlock) Blocks.WHEAT;
        var wet = Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7);
        for (BlockPos crop : List.of(first, second, growing)) h.setBlock(crop.below(), wet);
        h.setBlock(first, wheat.getStateForAge(wheat.getMaxAge()));
        h.setBlock(second, wheat.getStateForAge(wheat.getMaxAge()));
        h.setBlock(growing, wheat.getStateForAge(2));
        h.setBlock(new BlockPos(21, 2, 15), Blocks.WATER);
        scene.companion.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 2));
        var order = run(h, scene, Items.WHEAT, 2, new AtomicBoolean());
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.WHEAT, 2, 2);
            h.assertTrue(h.getBlockState(first).is(wheat) && !wheat.isMaxAge(h.getBlockState(first))
                    && h.getBlockState(second).is(wheat) && !wheat.isMaxAge(h.getBlockState(second)), "Ripe wheat was not replanted");
            h.assertTrue(h.getBlockState(growing).is(wheat) && wheat.getAge(h.getBlockState(growing)) >= 2, "The young wheat was broken");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void samplePicksUpOnlyTheMissingAmountOfAnExactLooseItem(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos pos = h.absolutePos(new BlockPos(16, 3, 14));
        ItemEntity loose = new ItemEntity(h.getLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5, new ItemStack(Items.ROTTEN_FLESH, 4));
        h.getLevel().addFreshEntity(loose);
        var order = run(h, scene, Items.ROTTEN_FLESH, 2, new AtomicBoolean());
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.ROTTEN_FLESH, 2, 2);
            h.assertTrue(loose.isAlive() && loose.getItem().getCount() == 2, "The unused part of the loose stack was taken");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void sampleOrderUsesTheSelectedSlotForEachRequest(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos flower = new BlockPos(20, 3, 12);
        h.setBlock(flower.below(), Blocks.GRASS_BLOCK);
        h.setBlock(flower, Blocks.DANDELION);
        var inventory = scene.player.getInventory();
        inventory.setItem(0, new ItemStack(Items.DANDELION));
        inventory.setItem(1, new ItemStack(Items.HAY_BLOCK, 2));
        inventory.setItem(2, new ItemStack(Items.ROTTEN_FLESH, 3));
        inventory.selected = 0;
        PlannedAction first = CompanionSampleOrder.action(inventory.getSelected());
        var port = new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), scene.player.getUUID(), "gametest-sample-order-switch", () -> false);
        var firstResult = CompanionPlanRunner.run(List.of(first), port);
        inventory.selected = 1;
        PlannedAction second = CompanionSampleOrder.action(inventory.getSelected());
        inventory.selected = 2;
        PlannedAction third = CompanionSampleOrder.action(inventory.getSelected());
        h.assertTrue(first.item().equals("minecraft:dandelion") && first.count() == 1, "First slot was not captured");
        h.assertTrue(second.item().equals("minecraft:hay_block") && second.count() == 2, "Second slot kept the first sample");
        h.assertTrue(third.item().equals("minecraft:rotten_flesh") && third.count() == 3, "Third slot kept a previous sample");
        scene.companion.setItem(3, new ItemStack(Items.HAY_BLOCK, 2));
        scene.companion.setItem(4, new ItemStack(Items.ROTTEN_FLESH, 3));
        var secondResult = firstResult.thenCompose(outcome -> {
            verifyDelivery(h, scene, new Order(first, firstResult), Items.DANDELION, 1, 1);
            h.assertTrue(h.getBlockState(flower).isAir(), "The original order did not harvest the flower");
            return CompanionPlanRunner.run(List.of(second), port);
        });
        var thirdResult = secondResult.thenCompose(outcome -> {
            verifyDelivery(h, scene, new Order(second, secondResult), Items.HAY_BLOCK, 2, 2);
            return CompanionPlanRunner.run(List.of(third), port);
        });
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, new Order(third, thirdResult), Items.ROTTEN_FLESH, 3, 3);
            h.assertTrue(scene.player.getMainHandItem().is(Items.ROTTEN_FLESH), "A sample order changed the selected slot");
        });
    }

    @GameTest(template = "empty")
    public static void sampleCraftAnswerRecognizesConsentRefusalAndOtherOrders(GameTestHelper h) {
        for (String text : List.of("да", "Да, скрафти их.", "Олег, давай", "крафти"))
            h.assertTrue(CompanionSampleOrder.craftAnswer(text, "Олег") == CompanionSampleOrder.CraftAnswer.YES, text);
        for (String text : List.of("Не надо.", "нет, спасибо", "Олег, не крафти"))
            h.assertTrue(CompanionSampleOrder.craftAnswer(text, "Олег") == CompanionSampleOrder.CraftAnswer.NO, text);
        for (String text : List.of("да?", "да и выкопай землю", "принеси таких же"))
            h.assertTrue(CompanionSampleOrder.craftAnswer(text, "Олег") == CompanionSampleOrder.CraftAnswer.OTHER, text);
        h.assertTrue(CompanionWorkCommands.asksToCollectWithoutItem("Олег, собери!", "Олег"), "An ambiguous order could start logging");
        h.assertTrue(!CompanionWorkCommands.asksToCollectWithoutItem("собери дубовые брёвна", "Олег"), "A named collection should stay available");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void sampleCraftWaitsAndGivesOnlyTheRequestedAmount(GameTestHelper h) {
        Scene scene = scene(h);
        scene.companion.setItem(0, new ItemStack(Items.OAK_LOG, 2));
        scene.companion.setItem(1, new ItemStack(Items.OAK_PLANKS));
        var order = run(h, scene, Items.OAK_PLANKS, 4, new AtomicBoolean());

        h.startSequence().thenWaitUntil(() -> {
            long id = scene.companion.sampleCraftQuestion();
            h.assertTrue(id != 0, "Craft permission was not requested");
            h.assertTrue(scene.companion.autonomyLine().contains("Oak Planks")
                    && scene.companion.autonomyLine().contains("3 шт."), "He did not identify the missing amount");
            h.assertTrue(!order.result.isDone(), "Delivery completed before the answer");
        }).thenExecuteAfter(25, () -> {
            long id = scene.companion.sampleCraftQuestion();
            h.assertTrue(scene.companion.carriedCount("minecraft:oak_log") == 2
                    && scene.companion.carriedCount("minecraft:oak_planks") == 1, "Materials were used before consent");
            h.assertTrue(!CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(), id + 1, true),
                    "An answer to another order authorized this one");
            scene.player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BIRCH_PLANKS, 2));
            h.assertTrue(CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(), id, true), "Consent was ignored");
            h.assertTrue(!CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(), id, true), "Consent could be used twice");
        }).thenWaitUntil(() -> {
            verifyDelivery(h, scene, order, Items.OAK_PLANKS, 4, 4);
            h.assertTrue(scene.companion.carriedCount("minecraft:oak_log") == 1
                    && scene.companion.carriedCount("minecraft:oak_planks") == 1, "Recipe did not keep the real leftover");
            h.assertTrue(scene.player.getMainHandItem().is(Items.BIRCH_PLANKS), "Craft used the sample after the slot change");
        }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void sampleCraftRefusalKeepsTheMaterials(GameTestHelper h) {
        Scene scene = scene(h);
        scene.companion.setItem(0, new ItemStack(Items.OAK_LOG, 2));
        var order = run(h, scene, Items.OAK_PLANKS, 2, new AtomicBoolean());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion.sampleCraftQuestion() != 0, "No craft question"))
                .thenExecute(() -> h.assertTrue(CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(),
                        scene.companion.sampleCraftQuestion(), false), "No did not close the question"))
                .thenWaitUntil(() -> {
                    h.assertTrue(order.result.isDone() && order.result.join().report().contains("крафт отменил"), "Refusal did not finish the order");
                    h.assertTrue(scene.companion.isFollowing() && scene.companion.sampleCraftQuestion() == 0, "The question survived refusal");
                    h.assertTrue(scene.companion.carriedCount("minecraft:oak_log") == 2
                            && delivered(h, scene, Items.OAK_PLANKS) == 0, "Refusal still spent logs or delivered items");
                }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sampleCraftCollectsOneOakLogForTwoPlanks(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos oak = new BlockPos(19, 3, 12);
        BlockPos birch = new BlockPos(22, 3, 12);
        for (int height = 0; height < 5; height++) {
            h.setBlock(oak.above(height), Blocks.OAK_LOG);
            h.setBlock(birch.above(height), Blocks.BIRCH_LOG);
        }
        h.setBlock(oak.above(5), Blocks.OAK_LEAVES);
        h.setBlock(birch.above(5), Blocks.BIRCH_LEAVES);
        var order = run(h, scene, Items.OAK_PLANKS, 2, new AtomicBoolean());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion.sampleCraftQuestion() != 0, "No craft question"))
                .thenExecute(() -> h.assertTrue(CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(),
                        scene.companion.sampleCraftQuestion(), true), "Consent was lost"))
                .thenWaitUntil(() -> {
                    verifyDelivery(h, scene, order, Items.OAK_PLANKS, 2, 2);
                    int oakLeft = 0;
                    for (int height = 0; height < 5; height++) {
                        if (h.getBlockState(oak.above(height)).is(Blocks.OAK_LOG)) oakLeft++;
                        h.assertTrue(h.getBlockState(birch.above(height)).is(Blocks.BIRCH_LOG), "The wrong species was cut");
                    }
                    h.assertTrue(oakLeft == 4 && scene.companion.carriedCount("minecraft:oak_log") == 0,
                            "The order used more than one oak log");
                    h.assertTrue(scene.companion.carriedCount("minecraft:oak_planks") == 2, "The other planks from the recipe were lost");
                }).thenSucceed();
    }

    /**
     * Review of 127 (08.12): a bench short of wood went looking for «Дубовое бревно» alone — the first planks of the tag — and in a
     * birch wood came back with nothing. Any log makes a bench, so the nearest log of any kind is cut.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sampleCraftOfABenchCutsWhateverLogGrowsNear(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos birch = new BlockPos(19, 3, 12);
        for (int height = 0; height < 5; height++) h.setBlock(birch.above(height), Blocks.BIRCH_LOG);
        h.setBlock(birch.above(5), Blocks.BIRCH_LEAVES);
        var order = run(h, scene, Items.CRAFTING_TABLE, 1, new AtomicBoolean());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion.sampleCraftQuestion() != 0, "No craft question"))
                .thenExecute(() -> h.assertTrue(CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(),
                        scene.companion.sampleCraftQuestion(), true), "Consent was lost"))
                .thenWaitUntil(() -> {
                    verifyDelivery(h, scene, order, Items.CRAFTING_TABLE, 1, 1);
                    int birchLeft = 0;
                    for (int height = 0; height < 5; height++) if (h.getBlockState(birch.above(height)).is(Blocks.BIRCH_LOG)) birchLeft++;
                    h.assertTrue(birchLeft == 4, "Not one birch log was cut: " + birchLeft);
                }).thenSucceed();
    }

    /** Oak planks want the oak itself: in a birch wood the birch stays standing, however many logs the order is short of. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sampleCraftOfOakPlanksLeavesABirchWoodStanding(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos birch = new BlockPos(19, 3, 12);
        for (int height = 0; height < 5; height++) h.setBlock(birch.above(height), Blocks.BIRCH_LOG);
        h.setBlock(birch.above(5), Blocks.BIRCH_LEAVES);
        var order = run(h, scene, Items.OAK_PLANKS, 8, new AtomicBoolean());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion.sampleCraftQuestion() != 0, "No craft question"))
                .thenExecute(() -> h.assertTrue(CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(),
                        scene.companion.sampleCraftQuestion(), true), "Consent was lost"))
                .thenWaitUntil(() -> h.assertTrue(order.result.isDone()
                        && order.result.join().report().contains("не нашёл доступный материал «Oak Log»"), "The oak was not asked for: "
                        + scene.companion.getLastTaskResult()))
                .thenExecute(() -> {
                    for (int height = 0; height < 5; height++)
                        h.assertTrue(h.getBlockState(birch.above(height)).is(Blocks.BIRCH_LOG), "A birch was cut for oak planks");
                }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void sampleCraftTakesOnlyTheRecipeMaterialsFromStorage(GameTestHelper h) {
        Scene scene = scene(h);
        ChestBlockEntity storage = chest(h, 24, Items.OAK_LOG, 7);
        storage.setItem(1, new ItemStack(Items.BIRCH_LOG, 3));
        BlockPos oak = new BlockPos(22, 3, 12);
        h.setBlock(oak, Blocks.OAK_LOG);
        var order = run(h, scene, Items.OAK_PLANKS, 5, new AtomicBoolean());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion.sampleCraftQuestion() != 0, "No craft question"))
                .thenExecute(() -> h.assertTrue(CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(),
                        scene.companion.sampleCraftQuestion(), true), "Consent was lost"))
                .thenWaitUntil(() -> {
                    verifyDelivery(h, scene, order, Items.OAK_PLANKS, 5, 5);
                    h.assertTrue(storage.getItem(0).getCount() == 5 && storage.getItem(1).getCount() == 3,
                            "He did not take exactly two of the right material");
                    h.assertTrue(h.getBlockState(oak).is(Blocks.OAK_LOG), "He cut a tree despite the available logs");
                    h.assertTrue(scene.companion.carriedCount("minecraft:oak_planks") == 3, "The extra crafted planks were lost");
                }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void sampleCraftExplainsMissingRealIngredients(GameTestHelper h) {
        Scene scene = scene(h);
        var order = run(h, scene, Items.OAK_PLANKS, 2, new AtomicBoolean());
        scene.player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.OAK_LOG, 2));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion.sampleCraftQuestion() != 0, "No craft question"))
                .thenExecute(() -> CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(),
                        scene.companion.sampleCraftQuestion(), true))
                .thenWaitUntil(() -> {
                    h.assertTrue(order.result.isDone() && order.result.join().report().contains("не нашёл доступный материал"), "Missing materials were not explained");
                    h.assertTrue(scene.player.getOffhandItem().getCount() == 2 && delivered(h, scene, Items.OAK_PLANKS) == 0,
                            "He took logs from the player's hand or spawned an uncrafted gift");
                }).thenSucceed();
    }

    /**
     * Two coal ores in a row in a wall, he on the far side from the player: the back one, nearer the player, is open only to the player's
     * side, hidden from him behind the front one when the search starts. Mined, the front one opens it to him: hidden ore is looked at again
     * by the next look, so both are brought.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1400)
    public static void oreHiddenBehindTheFirstIsSeenOnceTheFirstIsMined(GameTestHelper h) {
        Scene scene = scene(h);
        for (int x = 19; x <= 21; x++) for (int y = 3; y <= 5; y++) for (int z = 10; z <= 18; z++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        BlockPos front = new BlockPos(19, 3, 14), back = new BlockPos(20, 3, 14);
        h.setBlock(front, Blocks.COAL_ORE); h.setBlock(back, Blocks.COAL_ORE);
        h.setBlock(new BlockPos(19, 4, 14), Blocks.AIR); h.setBlock(new BlockPos(21, 3, 14), Blocks.AIR);
        BlockPos stand = h.absolutePos(new BlockPos(16, 3, 14));
        scene.companion.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        scene.companion.setFollowing(false);
        scene.companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var order = run(h, scene, Items.COAL, 2, new AtomicBoolean());
        h.onEachTick(() -> {
            long question = scene.companion.sampleCraftQuestion();
            if (question != 0) CompanionEvents.answerSampleCraft(scene.player, scene.companion.getUUID(), question, false);
        });
        h.succeedWhen(() -> {
            verifyDelivery(h, scene, order, Items.COAL, 2, 2);
            h.assertTrue(h.getBlockState(front).isAir() && h.getBlockState(back).isAir(), "Not both ores mined: " + h.getBlockState(front) + " " + h.getBlockState(back));
        });
    }

    private record Scene(CompanionEntity companion, ServerPlayer player) { }
    private record Order(PlannedAction sample, CompletableFuture<CompanionPlanRunner.Outcome> result) { }

    private static Scene scene(GameTestHelper h) {
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 24, 3, 14);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        movePlayer(h, player, 5);
        h.assertTrue(CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home setup failed");
        movePlayer(h, player, 25);
        return new Scene(companion, player);
    }

    private static void movePlayer(GameTestHelper h, ServerPlayer player, int x) {
        BlockPos stand = h.absolutePos(new BlockPos(x, 3, 14));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
    }

    private static ChestBlockEntity chest(GameTestHelper h, int x, Item item, int count) {
        BlockPos pos = new BlockPos(x, 3, 17);
        h.setBlock(pos, Blocks.CHEST);
        ChestBlockEntity chest = (ChestBlockEntity) h.getBlockEntity(pos);
        chest.setItem(0, new ItemStack(item, count));
        return chest;
    }

    private static Order run(GameTestHelper h, Scene scene, Item item, int count, AtomicBoolean cancelled) {
        scene.player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item, count));
        PlannedAction sample = CompanionSampleOrder.action(scene.player.getMainHandItem());
        var port = new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), scene.player.getUUID(), "gametest-sample-order", cancelled::get);
        return new Order(sample, CompanionPlanRunner.run(List.of(sample), port));
    }

    private static void verifyDelivery(GameTestHelper h, Scene scene, Order order, Item item, int given, int wanted) {
        h.assertTrue(order.result.isDone() && !order.result.isCompletedExceptionally(), "Plan unfinished: " + scene.companion.getLastTaskResult());
        String report = CompanionDialogue.summarize(List.of(order.sample), order.result.join().report());
        h.assertTrue(report.contains("Вот, держи «") && report.contains("» ×" + given + "."), "Wrong delivery: " + report);
        if (given < wanted) h.assertTrue(report.contains("Нашёл " + given + " из " + wanted), "Missing partial result: " + report);
        h.assertTrue(scene.companion.isFollowing() && !scene.companion.hasActiveWorkOrder(), "Work still active after the throw");
        h.assertTrue(delivered(h, scene, item) == given, "No matching physical gift reached the player: " + report);
    }

    private static int delivered(GameTestHelper h, Scene scene, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, scene.player.getBoundingBox().inflate(4),
                drop -> drop.getItem().is(item) && drop.getPersistentData().getBoolean("aicompanion:gift")
                        && scene.player.getUUID().equals(drop.getTarget()))
                .stream().mapToInt(drop -> drop.getItem().getCount()).sum();
    }
}
