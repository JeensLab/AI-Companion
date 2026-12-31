package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.gametest.CompanionDiamondGoalTests.Rig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.count;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.report;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.rig;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.start;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.state;

/** The charcoal for the torches of a mine trip cooks in his own furnace past the park limit: the goal waits for it and fells no second lot. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGoalCharcoalTests {
    private static final String DUSK = "Темнеет — спускаюсь, факелов хватит на начало.";
    private static final int NOON = 6000, NIGHT = 18000, TORCHES = 32;
    private static long clock;

    private CompanionGoalCharcoalTests() { }

    @BeforeBatch(batch = "goal_charcoal") public static void noon(ServerLevel level) { clock = level.getDayTime(); level.setDayTime(NOON); }
    @AfterBatch(batch = "goal_charcoal") public static void afterNoon(ServerLevel level) { level.setDayTime(clock); CompanionFixtureCleanup.afterAtomicTests(level); }
    @BeforeBatch(batch = "goal_charcoal_night") public static void night(ServerLevel level) { clock = level.getDayTime(); level.setDayTime(NIGHT); }
    @AfterBatch(batch = "goal_charcoal_night") public static void afterNight(ServerLevel level) { level.setDayTime(clock); CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * Sixteen logs, no torch, no coal, no stone pickaxe but the one in his hand, and no tree anywhere: before, the goal planned the same charcoal anew and
     * stopped for want of a tree with eight of the logs cooking beside him (seed 7, void, 26.12).
     */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void theGoalWaitsForTheCharcoalOfItsTorches(GameTestHelper h) {
        Rig r = rig(h, true, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 8), new ItemStack(Items.OAK_LOG, 16),
                new ItemStack(Items.COBBLESTONE, 50));
        start(h, r, 1);
        boolean[] cooked = {false};
        h.onEachTick(() -> {
            cooked[0] |= !r.c().batches().cookingOutputs(h.getLevel()).isEmpty();
            h.assertTrue(state(h, r) != CompanionAgenda.State.BLOCKED, "The goal stopped, cooked " + cooked[0] + ": " + report(h, r));
        });
        h.succeedWhen(() -> {
            h.assertTrue(cooked[0], "The charcoal did not cook as a batch of his own | " + report(h, r));
            h.assertTrue(r.c().mineSite().exists() && count(r.c(), Items.TORCH) >= TORCHES - 4, "No mine begun with the torches of that charcoal | " + report(h, r));
        });
    }

    /** Nine logs and no tree: eight to cook, the ninth as planks under six. The ready charcoal burns under the rest and the batch comes back, one short. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void readyCharcoalFinishesABatchWithNoWoodLeft(GameTestHelper h) {
        Rig r = rig(h, true, new ItemStack(Items.OAK_LOG, 9), new ItemStack(Items.FURNACE));
        h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", "charcoal", 8).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!r.c().hasActiveWorkOrder() && count(r.c(), Items.CHARCOAL) == 7, "Not seven of eight back: " + report(h, r));
            h.assertTrue(r.c().getLastTaskResult().contains("1 из готового ушло на растопку") && !r.c().getLastTaskResult().contains("забрали"), "The one burnt is not told of: " + r.c().getLastTaskResult());
        });
    }

    /** The same nine logs with a tree beside him: he fells it for the fire, and all eight come out. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void withATreeBesideHimNoReadyCharcoalIsBurnt(GameTestHelper h) {
        Rig r = rig(h, true, new ItemStack(Items.OAK_LOG, 9), new ItemStack(Items.FURNACE));
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) h.setBlock(new BlockPos(30 + x, 26, 24 + z), Blocks.OAK_LEAVES);
        for (int y = 22; y <= 25; y++) h.setBlock(new BlockPos(30, y, 24), Blocks.OAK_LOG);
        h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", "charcoal", 8).success(), "Smelt order not accepted");
        h.succeedWhen(() -> h.assertTrue(!r.c().hasActiveWorkOrder() && count(r.c(), Items.CHARCOAL) == 8 && !r.c().getLastTaskResult().contains("из готового"), "Not all eight back: " + report(h, r)));
    }

    /**
     * The bag of seed 7, mobs, 28.12, at the furnace: the spare logs went under the charcoal whole, then two of the sticks, and the torches it was made
     * for had neither sticks nor wood for them. Spare logs of the raw material's own kind are split into planks like any others.
     */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void spareLogsOfTheRawKindAreSplitAndTheSticksAreKept(GameTestHelper h) { woodKept(h, 9, 2, 3, 7, 1, 1, 3); }

    /** One log's planks and four sticks looked like fire enough together, but the slot takes one kind: six whole logs went in. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void planksEnoughByThemselvesAreSawnBeforeWholeLogsBurn(GameTestHelper h) { woodKept(h, 16, 0, 4, 8, 6, 2, 4); }

    /** Sticks enough to burn by themselves are still kept while there is a spare log to saw. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void manySticksAreNotBurntWhileALogCanBeSawn(GameTestHelper h) { woodKept(h, 9, 2, 8, 7, 1, 1, 8); }

    /** One spare log is four planks, six items of seven: they burn first, and two sticks finish the seventh. Before, fourteen sticks burnt and the planks lay. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void sawnPlanksShortOfTheWholeLoadBurnBeforeTheSticks(GameTestHelper h) { woodKept(h, 8, 0, 16, 7, 0, 0, 14); }

    /** Two furnaces: the second finds three of the eight planks sawn for the first, and they burn there before the sticks too. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void planksSawnForTheFirstFurnaceBurnInTheSecond(GameTestHelper h) { woodKept(h, 16, 0, 40, 14, 0, 0, 34); }

    /** «Всё»: the spare oak log is split, then birch planks do for the fire. The oak planks lie in the bag, so no log is told of as burnt. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 9000)
    public static void aSplitLogStillInTheBagIsNotCalledBurnt(GameTestHelper h) {
        Rig r = rig(h, true, new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG), new ItemStack(Items.BIRCH_LOG, 32), new ItemStack(Items.FURNACE, 3));
        h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", "minecraft:oak_log", PlannedAction.WHOLE_STOCK).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!r.c().hasActiveWorkOrder() && count(r.c(), Items.CHARCOAL) == 64 && count(r.c(), Items.OAK_PLANKS) == 4, "Not as meant: " + report(h, r));
            h.assertTrue(!r.c().getLastTaskResult().contains("на растопку"), "A log in the bag is called burnt: " + r.c().getLastTaskResult());
        });
    }

    /** The plank recipe takes any oak wood, first in the bag first: the log chosen to be sawn is sawn, not one set aside to cook (#675: five of six). */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void theStrippedLogIsSawnNotTheRawBeforeIt(GameTestHelper h) {
        variantSawn(h, 6, 12, 12, new ItemStack(Items.OAK_LOG, 6), new ItemStack(Items.STRIPPED_OAK_LOG), new ItemStack(Items.FURNACE));
    }

    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void theStrippedLogBeforeTheRawIsSawnToo(GameTestHelper h) {
        variantSawn(h, 6, 12, 12, new ItemStack(Items.STRIPPED_OAK_LOG), new ItemStack(Items.OAK_LOG, 6), new ItemStack(Items.FURNACE));
    }

    /** The same with wood for two furnaces: the second takes what is left of the planks, then the sticks. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void strippedWoodIsSawnForTwoFurnacesNotTheRawBeforeIt(GameTestHelper h) {
        variantSawn(h, 14, 40, 34, new ItemStack(Items.OAK_LOG, 14), new ItemStack(Items.STRIPPED_OAK_WOOD, 2), new ItemStack(Items.FURNACE, 2));
    }

    /** One spare log would not do for seven, and the block of coal burns after its planks all the same: the log stays whole. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void aLogIsNotSawnBesideABlockOfCoalThatBurnsAnyway(GameTestHelper h) { coalSpares(h, 7, 1, 0, 0, 0, new ItemStack(Items.OAK_LOG, 8), new ItemStack(Items.COAL_BLOCK)); }

    /** Two spare logs do for seven: they are sawn, and the block of coal is saved. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void twoSpareLogsSaveTheBlockOfCoal(GameTestHelper h) { coalSpares(h, 7, 0, 3, 0, 1, new ItemStack(Items.OAK_LOG, 9), new ItemStack(Items.COAL_BLOCK)); }

    /** Planks of other woods do not add up with those of the spare log: none lasts for ten, so the block burns and the log stays whole. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void planksOfOtherWoodsDoNotHaveTheLogSawn(GameTestHelper h) {
        coalSpares(h, 10, 1, 0, 0, 0, new ItemStack(Items.OAK_LOG, 11), new ItemStack(Items.BIRCH_PLANKS, 2), new ItemStack(Items.DARK_OAK_PLANKS, 2), new ItemStack(Items.COAL_BLOCK));
    }

    /** A coal and a charcoal last for ten one after the other: no log is sawn and no stick burnt. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void coalAndCharcoalTogetherSpareTheSaw(GameTestHelper h) {
        coalSpares(h, 10, 1, 0, 30, 0, new ItemStack(Items.OAK_LOG, 11), new ItemStack(Items.COAL), new ItemStack(Items.CHARCOAL), new ItemStack(Items.STICK, 30));
    }

    private static void coalSpares(GameTestHelper h, int order, int logs, int planks, int sticks, int blocks, ItemStack... things) {
        List<ItemStack> bag = new ArrayList<>(List.of(things));
        bag.add(new ItemStack(Items.FURNACE));
        Rig r = rig(h, true, bag.toArray(ItemStack[]::new));
        h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", "charcoal", order).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!r.c().hasActiveWorkOrder() && count(r.c(), Items.CHARCOAL) == order, "Not all back: " + report(h, r));
            h.assertTrue(count(r.c(), Items.OAK_LOG) == logs && count(r.c(), Items.OAK_PLANKS) == planks && count(r.c(), Items.STICK) == sticks
                    && count(r.c(), Items.COAL_BLOCK) == blocks, "Wrong fuel left: " + report(h, r));
        });
    }

    private static void variantSawn(GameTestHelper h, int order, int sticks, int sticksLeft, ItemStack... wood) {
        List<ItemStack> bag = new ArrayList<>(List.of(wood));
        bag.add(new ItemStack(Items.STICK, sticks));
        Rig r = rig(h, true, bag.toArray(ItemStack[]::new));
        h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", "charcoal", order).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!r.c().hasActiveWorkOrder() && count(r.c(), Items.CHARCOAL) == order, "Not all back: " + report(h, r));
            h.assertTrue(count(r.c(), Items.STICK) == sticksLeft && count(r.c(), Items.OAK_PLANKS) == 0, "Wrong wood left: " + report(h, r));
        });
    }

    private static void woodKept(GameTestHelper h, int logs, int planks, int sticks, int order, int logsLeft, int planksLeft, int sticksLeft) {
        List<ItemStack> bag = new ArrayList<>(List.of(new ItemStack(Items.OAK_LOG, logs), new ItemStack(Items.STICK, sticks), new ItemStack(Items.FURNACE, order > 8 ? 2 : 1)));
        if (planks > 0) bag.add(new ItemStack(Items.OAK_PLANKS, planks));
        Rig r = rig(h, true, bag.toArray(ItemStack[]::new));
        h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", "charcoal", order).success(), "Smelt order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!r.c().hasActiveWorkOrder() && count(r.c(), Items.CHARCOAL) == order, "Not all back: " + report(h, r));
            h.assertTrue(count(r.c(), Items.STICK) == sticksLeft && count(r.c(), Items.OAK_LOG) == logsLeft && count(r.c(), Items.OAK_PLANKS) == planksLeft,
                    "Wrong wood left: " + report(h, r));
        });
    }

    /** The goal's own batch left with too little fuel and no tree about, as in seed 7: the goal comes for it and brings seven back, nothing left in the furnace. The pickaxes are made already: they come before the charcoal. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal", timeoutTicks = 6000)
    public static void theGoalFinishesItsParkedBatchWithNoWoodLeft(GameTestHelper h) {
        Rig r = rig(h, true, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 8), new ItemStack(Items.OAK_LOG, 9),
                new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.FURNACE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE));
        start(h, r, 1);
        boolean[] parked = {false}, back = {false};
        h.onEachTick(() -> {
            parked[0] |= !r.c().batches().cookingOutputs(h.getLevel()).isEmpty();
            back[0] |= parked[0] && count(r.c(), Items.CHARCOAL) == 7 && r.c().batches().summaries().isEmpty();
        });
        h.succeedWhen(() -> h.assertTrue(back[0], "The goal's batch did not come back, parked " + parked[0] + ": " + report(h, r)));
    }

    /** At night the least of the kit is enough, as before: he does not stand on the surface among the monsters for the sake of more torches. */
    @GameTest(template = "marathon_cave", batch = "goal_charcoal_night", timeoutTicks = 6000)
    public static void atNightHeGoesDownWithoutWaitingForTheCharcoal(GameTestHelper h) {
        Rig r = rig(h, true, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.STONE_SWORD), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, 12),
                new ItemStack(Items.OAK_LOG, 8), new ItemStack(Items.COAL), new ItemStack(Items.STICK, 16), new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.FURNACE),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_PICKAXE));
        CompanionEntity c = r.c();
        h.assertTrue(CompanionEvents.executeAction(r.p(), "smelt_items", "charcoal", 8).success(), "Smelt order not accepted");
        c.markDeedParkable(c.activeWorkId());
        boolean[] started = {false}, down = {false};
        h.onEachTick(() -> {
            down[0] |= started[0] && DUSK.equals(c.autonomyLine()) && !c.batches().cookingOutputs(h.getLevel()).isEmpty();
            if (started[0] || c.batches().cookingOutputs(h.getLevel()).isEmpty()) return;
            started[0] = true;
            start(h, r, 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(started[0], "The charcoal did not cook as a batch of his own | " + report(h, r));
            h.assertTrue(down[0], "He did not set off while the charcoal cooks | " + report(h, r));
        });
    }
}
