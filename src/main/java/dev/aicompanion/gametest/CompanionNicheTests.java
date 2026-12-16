package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.SIZE;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;

/**
 * Ticket 170 (series seed 314159, mobs): on the one-wide stairs of the mine there was no free cell for a bench or a furnace, and the iron
 * pickaxe stopped the goal at «Не нашёл безопасное место для Furnace». Now he cuts a niche in the side wall with a pickaxe, as a player
 * does, and sets the block in it; where the wall may not be cut (water behind it) or he has no pickaxe for stone, the refusal stays.
 * Arena as in the other mine tests; stand k of the stairs is (24, 22-k, 24-k).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNicheTests {
    private static final int STAIRS = 8;

    private CompanionNicheTests() { }

    /** Stone, planks for a bench, raw iron and coal in the bag, a pickaxe in hand: the furnace is made at a bench set in one niche and set down in another. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void aBenchAndAFurnaceGoIntoNichesCutInTheWallsOfAOneWideStair(GameTestHelper h) {
        List<BlockPos> stairs = stairs(h);
        CompanionEntity c = rig(h, stairs, true);
        BlockPos at = stairs.get(STAIRS);
        long stone = loose(h, c, Items.COBBLESTONE) + count(c, Items.COBBLESTONE);
        h.assertTrue(c.startWork("smelt_items", "minecraft:raw_iron", 1).success(), "Smelting not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        String[] ended = {null};
        h.onEachTick(() -> { if (ended[0] == null && c.activeWorkId() != id) ended[0] = c.getLastTaskResult(); });
        h.succeedWhen(() -> {
            h.assertTrue(blocks(h, Blocks.CRAFTING_TABLE) == 1 && blocks(h, Blocks.FURNACE) == 1, "Bench " + blocks(h, Blocks.CRAFTING_TABLE) + ", furnace " + blocks(h, Blocks.FURNACE) + ", the order ended with: " + ended[0] + " | " + report(c));
            for (BlockPos stand : stairs.subList(1, stairs.size())) h.assertTrue(CompanionShaftPlan.columnOpen(h.getLevel(), stand), "A step is shut at " + rel(h, stand).toShortString() + " | " + report(c));
            // The rock cut for the niches (two blocks each) is in the bag or lies on the ground, the furnace took eight of the stone.
            h.assertTrue(count(c, Items.COBBLESTONE) + loose(h, c, Items.COBBLESTONE) >= stone - 8 + 4, "Stone lost: " + count(c, Items.COBBLESTONE) + " in the bag | " + report(c));
            h.assertTrue(c.blockPosition().distManhattan(at) <= 3, "He left the stairs: " + c.blockPosition().toShortString());
        });
    }

    /** Water behind both walls: nothing is cut, the bench is refused as before, and the planks are kept. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void noNicheIsCutWhereWaterLiesBehindTheWall(GameTestHelper h) {
        refused(h, true, true);
    }

    /** No pickaxe: rock is not taken by hand, so the walls stay and the refusal stays. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void noNicheIsCutInStoneWithBareHands(GameTestHelper h) {
        refused(h, false, false);
    }

    private static void refused(GameTestHelper h, boolean pickaxe, boolean water) {
        List<BlockPos> stairs = stairs(h);
        BlockPos at = stairs.get(STAIRS);
        if (water) for (Direction side : new Direction[]{Direction.EAST, Direction.WEST}) for (int up = 0; up <= 1; up++)
            h.getLevel().setBlock(at.relative(side, 2).above(up), Blocks.WATER.defaultBlockState(), 2 | 16);
        CompanionEntity c = rig(h, stairs, pickaxe);
        List<BlockPos> walls = List.of(at.east(), at.east().above(), at.west(), at.west().above());
        h.assertTrue(c.startWork("smelt_items", "minecraft:raw_iron", 1).success(), "Smelting not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.onEachTick(() -> {
            for (BlockPos wall : walls) h.assertTrue(!h.getLevel().getBlockState(wall).isAir(), "The wall was cut at " + rel(h, wall).toShortString() + " | " + report(c));
            h.assertTrue(blocks(h, Blocks.CRAFTING_TABLE) == 0 && blocks(h, Blocks.FURNACE) == 0, "A block was set down | " + report(c));
            // The tick the order ends: its own word, before the autonomy of the rig takes up the leftover planks.
            if (c.activeWorkId() == id) return;
            h.assertTrue(!c.didLastTaskSucceed() && c.getLastTaskResult().contains("место"), "The refusal is not the honest one: " + report(c));
            h.assertTrue(count(c, Items.OAK_PLANKS) == 4 && count(c, Items.RAW_IRON) == 1, "Materials lost | " + report(c));
            h.succeed();
        });
    }

    /** The stairs dug and recorded as in the other mine tests, empty of stones; the rock around them is not touched. */
    private static List<BlockPos> stairs(GameTestHelper h) {
        mountain(h);
        BlockPos entrance = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        List<BlockPos> stairs = CompanionShaftPlan.stands(entrance, Direction.NORTH, STAIRS);
        for (BlockPos stand : stairs) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        return stairs;
    }

    /** At the foot of the stairs, a bag of nothing but what the furnace needs: sixteen stone, four planks, one raw iron, a coal; a stone pickaxe in hand and in the bag, or none. */
    private static CompanionEntity rig(GameTestHelper h, List<BlockPos> stairs, boolean pickaxe) {
        CompanionEntity c = CompanionMineArena.rig(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        if (!pickaxe) c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack[] bag = {pickaxe ? new ItemStack(Items.STONE_PICKAXE) : ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.OAK_PLANKS, 4), new ItemStack(Items.RAW_IRON), new ItemStack(Items.COAL)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        c.mineSite().start(stairs.get(0), Direction.NORTH);
        for (BlockPos stand : stairs.subList(1, stairs.size())) c.mineSite().reached(stand);
        // The own mine of the goal: the autonomy remembers the surface as its workplace and keeps the way back, so no step of the stairs takes a block.
        c.autonomy().setEnabled(true);
        BlockPos at = stairs.get(STAIRS);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        return c;
    }

    private static int blocks(GameTestHelper h, Block block) {
        int found = 0;
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) for (int y = 1; y <= GROUND + 1; y++) if (h.getBlockState(new BlockPos(x, y, z)).is(block)) found++;
        return found;
    }

    /** Items of the kind lying in the world, not yet picked up. */
    private static int loose(GameTestHelper h, CompanionEntity c, net.minecraft.world.item.Item item) {
        int found = 0;
        for (ItemEntity entity : h.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(8))) if (entity.getItem().is(item)) found += entity.getItem().getCount();
        return found;
    }
}
