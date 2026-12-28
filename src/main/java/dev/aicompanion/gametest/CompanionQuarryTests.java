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
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Stone like a player: stairs instead of a shaft, mining on the own level, back up the stairs before crafting. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionQuarryTests {
    private static final int SURFACE = 6; // feet level above the top layer

    /**
     * Game log 22.10: one bare stone in the ground next to Oleg, more stone under the grass. He mined that floor
     * block, then the one under it, and so on: a 13-deep shaft he kept falling into. Stone is reached by stairs.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void bareStoneInTheGroundIsReachedByStairsNotAShaft(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK
                    : y == SURFACE - 1 ? Blocks.GRASS_BLOCK : Blocks.STONE);
        h.setBlock(new BlockPos(17, SURFACE - 1, 16), Blocks.STONE); // the bare patch beside his feet
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.startWork("gather_stone", "", 8);
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.COBBLESTONE) >= 8, companion.getLastTaskResult());
            int deepestColumn = 0, mined = 0;
            for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) {
                int column = 0;
                for (int y = 1; y < SURFACE; y++) if (h.getBlockState(new BlockPos(x, y, z)).isAir()) column++;
                deepestColumn = Math.max(deepestColumn, column); mined += column;
            }
            h.assertTrue(mined >= 8 && deepestColumn <= 3, "Dug a shaft instead of stairs: deepest column " + deepestColumn + ", mined " + mined);
            h.assertTrue(companion.getY() >= h.absolutePos(new BlockPos(0, SURFACE, 0)).getY() - .01, "Did not climb back out: " + companion.position());
        });
    }

    /** Game log 22.10: crafting right after mining happened at the bottom of the pit, with a new bench there. */
    @GameTest(template = "tall_tree", timeoutTicks = 2600)
    public static void climbsOutAndCraftsAtTheSurfaceBench(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK
                    : y <= 2 ? Blocks.STONE : y == SURFACE - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT);
        BlockPos bench = new BlockPos(12, SURFACE, 16); h.setBlock(bench, Blocks.CRAFTING_TABLE);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 4));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        double surface = h.absolutePos(new BlockPos(0, SURFACE, 0)).getY();
        double[] craftedAtY = {Double.NaN};
        h.onEachTick(() -> { if (Double.isNaN(craftedAtY[0]) && count(companion, Items.STONE_PICKAXE) > 0) craftedAtY[0] = companion.getY(); });
        h.assertTrue(CompanionEvents.executeAction(owner, "craft_item", "minecraft:stone_pickaxe", 1).success(), "Craft order not accepted");
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.STONE_PICKAXE) == 1, companion.getLastTaskResult());
            int benches = 0;
            for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(30, SURFACE + 2, 30))) if (h.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) benches++;
            h.assertTrue(benches == 1 && h.getBlockState(bench).is(Blocks.CRAFTING_TABLE), "Placed another bench instead of using the surface one: " + benches);
            h.assertTrue(craftedAtY[0] >= surface - .01, "Crafted at the bottom of the stairs, y=" + (craftedAtY[0] - surface + SURFACE));
        });
    }

    /** «Добудь камня» on the stone floor the player laid: neither its blocks nor stairs down through it, the stairs go down beside it. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void theStoneFloorThePlayerLaidStaysWhole(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++)
            h.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || x == 31 || z == 0 || z == 31 ? Blocks.BEDROCK
                    : y == SURFACE - 1 ? Blocks.GRASS_BLOCK : y == SURFACE - 2 ? Blocks.DIRT : Blocks.STONE);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int x = 13; x <= 19; x++) for (int z = 13; z <= 19; z++) CompanionBuildingsTests.laid(h, companion, new BlockPos(x, SURFACE - 1, z), Blocks.STONE);
        h.assertTrue(companion.startWork("gather_stone", "", 4).success(), "Order not accepted: " + companion.getLastTaskResult());
        h.succeedWhen(() -> {
            int floor = 0;
            for (int x = 13; x <= 19; x++) for (int z = 13; z <= 19; z++) if (h.getBlockState(new BlockPos(x, SURFACE - 1, z)).is(Blocks.STONE)) floor++;
            h.assertTrue(floor == 49, "The player's floor was mined: " + floor + " of 49 blocks left");
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.COBBLESTONE) >= 4, companion.getLastTaskResult());
        });
    }

    /** The player puts stone down and asks for stone: with no other about, the order takes what he laid. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void stoneThePlayerLaidIsMinedWhenThereIsNoOther(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        CompanionEntity companion = spawn(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int z = 14; z <= 17; z++) CompanionBuildingsTests.laid(h, companion, new BlockPos(19, SURFACE, z), Blocks.STONE);
        h.assertTrue(companion.startWork("gather_stone", "", 4).success(), "Order not accepted: " + companion.getLastTaskResult());
        h.succeedWhen(() -> {
            done(h, companion);
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.COBBLESTONE) == 4, companion.getLastTaskResult());
        });
    }

    /**
     * Issue 266, the two-hour forest scene: of his own, down in his old quarry, the stairs planned to stone went through the
     * floor of his way up. The swing was refused, the order ended, and nothing kept the refusal: five minutes later the same
     * stairs again, to the end of the session. The refusal leaves that face out and other stairs are dug at once.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void stairsThatWouldCutHisWayBackGiveWayToAnotherFace(GameTestHelper h) { stairsThroughHisWayUp(h, false); }

    /** The only other stairs begin on the floor the stairs given up started from: that floor is no longer theirs to keep. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void stairsMayGoThroughTheFloorOfTheStairsGivenUp(GameTestHelper h) { stairsThroughHisWayUp(h, true); }

    /** Two orders in the same pit: the second does not begin the refused stairs at all. */
    private static void stairsThroughHisWayUp(GameTestHelper h, boolean north) {
        CompanionEntity companion = spawn(h);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.OAK_LOG, 64));
        companion.setItem(1, new ItemStack(Items.OAK_LOG, 64));
        companion.setItem(2, new ItemStack(Items.STONE_SHOVEL)); // no bench set up in the pit for one
        BlockPos step = new BlockPos(18, SURFACE - 2, 16), eastFloor = new BlockPos(17, SURFACE - 3, 16);
        intoThePit(h, companion, owner, north);
        boolean[] second = {false}, dugAgain = {false};
        h.onEachTick(() -> { if (second[0] && h.getBlockState(eastFloor).isAir()) dugAgain[0] = true; });
        h.succeedWhen(() -> {
            h.assertTrue(count(companion, Items.COBBLESTONE) >= 1, "No stone: " + companion.getLastTaskResult());
            h.assertTrue(h.getBlockState(step).is(Blocks.DIRT), "The step of his way up was dug");
            if (!second[0]) {
                h.assertTrue(h.getBlockState(eastFloor).isAir(), "The stairs east were never begun: the scene shows nothing");
                companion.autonomy().setEnabled(false);
                for (int slot = 0; slot < companion.getContainerSize(); slot++)
                    if (companion.getItem(slot).is(Items.COBBLESTONE)) companion.setItem(slot, ItemStack.EMPTY);
                intoThePit(h, companion, owner, north);
                second[0] = true;
                h.fail("The second order has not mined yet");
            }
            h.assertTrue(!dugAgain[0], "The refused stairs were begun again by the next order");
            companion.autonomy().setEnabled(false);
        });
    }

    /** A pit two deep with him in it, of his own. Stone: by stairs east through his way up, or by others west or north. */
    private static void intoThePit(GameTestHelper h, CompanionEntity companion, net.minecraft.server.level.ServerPlayer owner, boolean north) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y < SURFACE; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        BlockPos top = h.absolutePos(new BlockPos(16, SURFACE, 16));
        companion.moveTo(top.getX() + .5, top.getY(), top.getZ() + .5);
        companion.autonomy().setEnabled(true); // on the surface: that is where he goes back to
        // The one way up is the dirt step: from it onto the surface.
        for (int[] cell : new int[][]{{16, 16}, {17, 16}, {16, 17}, {17, 17}, {18, 17}})
            for (int y = SURFACE - 2; y < SURFACE; y++) h.setBlock(new BlockPos(cell[0], y, cell[1]), Blocks.AIR);
        BlockPos step = new BlockPos(18, SURFACE - 2, 16);
        h.setBlock(step.above(), Blocks.AIR);
        h.setBlock(step, Blocks.DIRT);
        // Stairs east, tried first: a dirt floor, then the step itself, stone under it.
        h.setBlock(new BlockPos(16, SURFACE - 3, 16), Blocks.DIRT);
        h.setBlock(new BlockPos(17, SURFACE - 3, 16), Blocks.DIRT);
        h.setBlock(step.below(), Blocks.DIRT);
        h.setBlock(step.below(2), Blocks.STONE);
        if (north) { // from the cell south, through the floor the stairs east began on: nothing of his way up in them
            for (int y = SURFACE - 3; y < SURFACE; y++) h.setBlock(new BlockPos(16, y, 15), Blocks.DIRT);
            h.setBlock(new BlockPos(16, SURFACE - 4, 15), Blocks.STONE);
            h.setBlock(new BlockPos(16, SURFACE - 3, 17), Blocks.DIRT); // a floor the stairs may begin on
        } else { // the same stone west, nothing of his way up in them
            h.setBlock(new BlockPos(15, SURFACE - 1, 16), Blocks.DIRT);
            h.setBlock(new BlockPos(15, SURFACE - 2, 16), Blocks.DIRT);
            h.setBlock(new BlockPos(15, SURFACE - 3, 16), Blocks.STONE);
        }
        BlockPos pit = h.absolutePos(new BlockPos(17, SURFACE - 2, 17));
        companion.moveTo(pit.getX() + .5, pit.getY(), pit.getZ() + .5);
        owner.teleportTo(pit.getX() + 3.5, pit.getY() + 2, pit.getZ() + .5);
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, SURFACE, 16);
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(companion.getX() - 5, companion.getY(), companion.getZ() - 5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }
    private static void done(GameTestHelper h, CompanionEntity companion) {
        h.assertTrue(!companion.isGatheringTask() && !companion.isWorking(), "Work still active: " + companion.getLastTaskResult());
    }
    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
