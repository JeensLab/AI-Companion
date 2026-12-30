package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.dream.DreamProject;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamSuppliesTests {
    private static CompanionEntity carpenter(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(4, 3, 5, 26, 10, 20))
            h.setBlock(p, p.getY() == 3 ? Blocks.DIRT : Blocks.AIR);
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), 10, 4, 12);
        oleg.clearContent();
        return oleg;
    }

    private static void needWood(GameTestHelper h, CompanionDreamSupplies.Order order, int logs) {
        h.assertTrue(order != null && order.action().equals("gather_wood") && order.count() == logs,
                "Expected " + logs + " more logs, got " + order);
    }

    @GameTest(template = "tall_tree")
    public static void readingRoomUsesRealWorkbenchAndBatchesOfSixShelves(GameTestHelper h) {
        var oleg = carpenter(h);
        var base = h.absolutePos(new BlockPos(16, 4, 12));
        var room = DreamProject.LIBRARY;
        var level = h.getLevel();
        needWood(h, CompanionDreamSupplies.prepare(oleg, level, room, base, false), 16);
        // 45 boards, 12 shelves (72 boards and 36 slabs), one spare board and one spare log.
        oleg.setItem(0, new ItemStack(Items.OAK_LOG, 35));
        needWood(h, CompanionDreamSupplies.prepare(oleg, level, room, base, false), 1);
        var far = h.absolutePos(new BlockPos(21, 4, 12));
        level.setBlockAndUpdate(far, Blocks.CRAFTING_TABLE.defaultBlockState());
        oleg.rememberPlaced(far);
        oleg.setItem(0, new ItemStack(Items.OAK_LOG, 36));
        var waiting = CompanionDreamSupplies.prepare(oleg, level, room, base, false);
        h.assertTrue(waiting != null && waiting.action().equals("wait") && waiting.note().contains("Верстак")
                && oleg.countItem(Items.OAK_LOG) == 36 && oleg.countItem(Items.CHISELED_BOOKSHELF) == 0,
                "Crafted out of reach or lost the ingredients: " + waiting);
        h.setBlock(11, 4, 12, Blocks.CRAFTING_TABLE);
        oleg.setItem(0, new ItemStack(Items.OAK_LOG, 35));
        var made = CompanionDreamSupplies.prepare(oleg, level, room, base, false);
        h.assertTrue(made != null && made.action().equals("craft") && oleg.countItem(Items.CHISELED_BOOKSHELF) == 6
                && oleg.countItem(Items.OAK_LOG) < 35, "Expected a paid batch of six shelves: " + made);
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void plankBatchReservesTheGiftAndUsesTheAvailableLogSpecies(GameTestHelper h) {
        var oleg = carpenter(h);
        var base = h.absolutePos(new BlockPos(16, 4, 12));
        var room = DreamProject.LIBRARY;
        var level = h.getLevel();
        oleg.setItem(0, new ItemStack(Items.STRIPPED_SPRUCE_LOG, 13));
        oleg.setItem(1, new ItemStack(Items.CHISELED_BOOKSHELF, 12));
        var made = CompanionDreamSupplies.prepare(oleg, level, room, base, false);
        h.assertTrue(made != null && made.action().equals("craft") && oleg.countItem(Items.SPRUCE_PLANKS) == 32
                && oleg.countItem(Items.STRIPPED_SPRUCE_LOG) == 5, "Expected eight logs to become 32 spruce boards: " + made);
        oleg.clearContent();
        oleg.setItem(0, new ItemStack(Items.SPRUCE_LOG));
        needWood(h, CompanionDreamSupplies.prepare(oleg, level, room, base, true), 1);
        oleg.setItem(1, new ItemStack(Items.BIRCH_PLANKS));
        h.assertTrue(CompanionDreamSupplies.prepare(oleg, level, room, base, true) == null
                && oleg.countItem(Items.SPRUCE_LOG) == 1 && oleg.countItem(Items.BIRCH_PLANKS) == 1,
                "The completed room should need only one log and one board");
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void fenceRecipesRoundUpAndReuseSticksAndMatchingWood(GameTestHelper h) {
        var oleg = carpenter(h);
        h.setBlock(11, 4, 12, Blocks.CRAFTING_TABLE);
        var pieces = Map.of(Items.OAK_FENCE, 4, Items.OAK_FENCE_GATE, 1);
        // Two batches of fence and one gate need ten boards and eight sticks.
        needWood(h, CompanionDreamSupplies.prepareTimber(oleg, 1, pieces), 5);
        oleg.setItem(0, new ItemStack(Items.STICK, 8));
        needWood(h, CompanionDreamSupplies.prepareTimber(oleg, 1, pieces), 4);
        oleg.setItem(1, new ItemStack(Items.SPRUCE_FENCE));
        needWood(h, CompanionDreamSupplies.prepareTimber(oleg, 1, pieces), 3);
        oleg.setItem(2, new ItemStack(Items.OAK_LOG));
        oleg.setItem(3, new ItemStack(Items.BIRCH_PLANKS, 7));
        oleg.setItem(4, new ItemStack(Items.SPRUCE_FENCE_GATE));
        var made = CompanionDreamSupplies.prepareTimber(oleg, 1, pieces);
        h.assertTrue(made != null && made.action().equals("craft") && oleg.countItem(Items.BIRCH_FENCE) == 3
                && oleg.countItem(Items.STICK) == 6 && oleg.countItem(Items.BIRCH_PLANKS) == 3,
                "Did not use the largest single-species stock: " + made);
        h.assertTrue(CompanionDreamSupplies.prepareTimber(oleg, 1, pieces) == null, "Crafted surplus fences");
        h.succeed();
    }
}
