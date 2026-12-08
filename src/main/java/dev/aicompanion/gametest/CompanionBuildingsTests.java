package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Review 22.10, К2: «наруби дерева» took any logs, a log cabin too; «добудь камня» took any cobblestone, a wall too. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildingsTests {
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void logCabinNextToATreeStaysStanding(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        cabin(h);
        int cabin = count(h, Blocks.OAK_LOG);
        // A real tree with its crown farther away.
        for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(26, y, 26), Blocks.BIRCH_LOG);
        for (int x = 24; x <= 28; x++) for (int z = 24; z <= 28; z++) for (int y = 4; y <= 6; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).isAir()) h.setBlock(new BlockPos(x, y, z), Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        CompanionEntity companion = spawn(h);
        companion.startGatheringLogs(3);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask(), "Still gathering: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.OAK_LOG) == cabin, "The log cabin was chopped: " + (cabin - count(h, Blocks.OAK_LOG)) + " logs gone");
            // Some of the tree may go into a shovel for climbing soil: what counts is that the tree was chopped, not the cabin.
            h.assertTrue(count(h, Blocks.BIRCH_LOG) <= 2, "Did not get the tree: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void cobblestoneWallIsNotQuarried(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        for (int x = 10; x <= 15; x++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, 20), Blocks.COBBLESTONE);
        int wall = count(h, Blocks.COBBLESTONE);
        for (int x = 24; x <= 27; x++) for (int z = 24; z <= 27; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.startWork("gather_stone", "", 3);
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Still working: " + companion.getLastTaskResult());
            h.assertTrue(count(h, Blocks.COBBLESTONE) == wall, "The cobblestone wall was taken apart");
            h.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
        });
    }

    private static void cabin(GameTestHelper h) {
        for (int x = 8; x <= 12; x++) for (int z = 8; z <= 12; z++) {
            boolean wall = x == 8 || x == 12 || z == 8 || z == 12;
            for (int y = 1; y <= 3; y++) if (wall && !(x == 10 && z == 12 && y <= 2)) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
            h.setBlock(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
        }
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void leavesTouchingTheWallDoNotMakeItFirewood(GameTestHelper h) {
        CompanionEntity c = village(h);
        int logs = count(h, Blocks.OAK_LOG);
        c.startGatheringLogs(3);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask(), "Still looking for wood");
            h.assertTrue(!c.didLastTaskSucceed() && count(h, Blocks.OAK_LOG) == logs && carried(c, Items.OAK_LOG) == 0, c.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600)
    public static void aPlayerBuiltPostIsNotATree(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        var c = spawn(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var pos = h.absolutePos(new BlockPos(18, 1, 16));
        var snapshot = net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), pos);
        h.getLevel().setBlock(pos, Blocks.OAK_LOG.defaultBlockState(), 3);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                snapshot, Blocks.AIR.defaultBlockState(), player));
        c.startGatheringLogs(1);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask(), "Still gathering");
            h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.OAK_LOG) && carried(c, Items.OAK_LOG) == 0, "Player's post taken");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void toolsUseOnlyMissingSticksFromThePlayersChest(GameTestHelper h) { craft(h, true); }

    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void noSticksOrTreesLeavesTheVillageAlone(GameTestHelper h) { craft(h, false); }

    private static CompanionEntity village(GameTestHelper h) {
        floor(h, Blocks.GRASS_BLOCK);
        cabin(h);
        h.setBlock(new BlockPos(13, 3, 12), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        return spawn(h);
    }

    private static void craft(GameTestHelper h, boolean supplied) {
        var c = village(h);
        var pos = new BlockPos(17, 1, 16);
        h.setBlock(pos, Blocks.CHEST);
        var chest = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(pos));
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        if (supplied) chest.setItem(1, new ItemStack(Items.STICK, 8));
        var stranger = new BlockPos(15, 1, 16);
        h.setBlock(stranger, Blocks.CHEST);
        var loot = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(stranger));
        loot.setItem(0, new ItemStack(Items.STICK, 12));
        c.setItem(0, new ItemStack(Items.STICK));
        h.setBlock(new BlockPos(16, 1, 17), Blocks.CRAFTING_TABLE);
        int logs = count(h, Blocks.OAK_LOG);
        var plan = java.util.List.of(new dev.aicompanion.client.PlannedAction("take_items", 0, 3, "minecraft:diamond"),
                new dev.aicompanion.client.PlannedAction("craft_item", 0, 1, "minecraft:diamond_pickaxe"));
        var result = dev.aicompanion.client.CompanionPlanRunner.run(plan, new dev.aicompanion.client.CompanionServerPlanPort(
                h.getLevel().getServer(), c.getOwnerId(), "village-craft", () -> false));
        h.onEachTick(() -> {
            if (!result.isDone()) return;
            String report = result.join().report();
            h.assertTrue(count(h, Blocks.OAK_LOG) == logs && count(h, Blocks.OAK_PLANKS) == 25, "Cabin damaged: " + report);
            h.assertTrue(loot.countItem(Items.STICK) == 12, "Used an unrelated chest");
            h.assertTrue(carried(c, Items.DIAMOND_PICKAXE) == (supplied ? 1 : 0) && chest.countItem(Items.STICK) == (supplied ? 7 : 0), report);
            h.assertTrue(carried(c, Items.DIAMOND) == (supplied ? 0 : 3) && carried(c, Items.STICK) == (supplied ? 0 : 1), report);
            h.succeed();
        });
    }

    private static void floor(GameTestHelper h, Block top) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), x == 0 || z == 0 || x == 31 || z == 31 ? Blocks.BEDROCK : top);
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ() - 2);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }

    private static int count(GameTestHelper h, Block block) {
        int count = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(30, 8, 30))) if (h.getBlockState(pos).is(block)) count++;
        return count;
    }

    private static int carried(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
