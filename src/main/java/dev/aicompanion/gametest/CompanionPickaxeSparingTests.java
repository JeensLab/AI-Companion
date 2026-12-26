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

/** A diamond pickaxe is not worn on rock a stone one takes (ticket 273): in the mine, and in a stone order with both. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPickaxeSparingTests {
    private static final int GROUND = 21, DEPTH = 6, TIMEOUT = 9000;

    /** The stone pickaxes are gone, stone, sticks and a bench are in the bag: a new stone one is made where he stands. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void mineMakesAStonePickaxeBeforeTheDiamondOneDigsRock(GameTestHelper h) {
        CompanionEntity c = CompanionDiamondGoalTests.rig(h, true, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COBBLESTONE, 16),
                new ItemStack(Items.STICK, 8), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.TORCH, 16), new ItemStack(Items.BREAD, 8)).c();
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
        h.onEachTick(() -> h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) <= 0, "The diamond pickaxe dug rock: " + wear(c, Items.DIAMOND_PICKAXE)));
        h.succeedWhen(() -> {
            h.assertTrue(h.relativePos(c.blockPosition()).getY() <= GROUND - DEPTH, "Not deep enough yet: " + c.getLastTaskResult());
            h.assertTrue(wear(c, Items.STONE_PICKAXE) > 0, "No stone pickaxe made: " + c.getStoredItemsSummary());
        });
    }

    /** «Добудь камень» with all three pickaxes: the stone one does it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void stoneOrderDigsWithTheStonePickaxe(GameTestHelper h) {
        CompanionEntity c = wall(h, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.IRON_PICKAXE));
        h.succeedWhen(() -> {
            mined(h, c);
            h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) == 0 && wear(c, Items.IRON_PICKAXE) == 0 && wear(c, Items.STONE_PICKAXE) > 0,
                    "Wear: diamond " + wear(c, Items.DIAMOND_PICKAXE) + ", iron " + wear(c, Items.IRON_PICKAXE) + ", stone " + wear(c, Items.STONE_PICKAXE));
        });
    }

    /** Deep in his stairs, one block wide: the stone pickaxes are gone, stone, sticks and a bench are with him: a new one is made down there. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void mineMakesAStonePickaxeDeepInHisStairs(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        var stairs = CompanionMineArena.carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        deepBag(c);
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(wear(c, Items.STONE_PICKAXE) > 0, "No stone pickaxe made: " + c.getStoredItemsSummary() + " | " + c.getLastTaskResult());
            h.assertTrue(CompanionMineArena.rel(h, c.blockPosition()).getY() < GROUND - DEPTH, "Made after a climb, at " + CompanionMineArena.rel(h, c.blockPosition()).toShortString());
        });
    }

    /** The way up his whole stairs is walked: no stop for a pickaxe there, though there is the stuff for one. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void climbUpWholeStairsMakesNoPickaxe(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        var stairs = CompanionMineArena.carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        deepBag(c);
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        h.assertTrue(c.startWork("dig_for_diamonds", "surface", 1).success(), "Climb not accepted: " + c.getLastTaskResult());
        h.onEachTick(() -> h.assertTrue(wear(c, Items.STONE_PICKAXE) < 0, "A pickaxe made on whole stairs: " + c.getStoredItemsSummary()));
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still climbing: " + c.getLastTaskResult());
            h.assertTrue(CompanionMineArena.rel(h, c.blockPosition()).getY() >= GROUND, "Not up: " + CompanionMineArena.rel(h, c.blockPosition()).toShortString());
        });
    }

    private static void deepBag(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack[] bag = {new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.STICK, 8),
                new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.TORCH, 16), new ItemStack(Items.BREAD, 8)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
    }

    private static CompanionEntity wall(GameTestHelper h, ItemStack... bag) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 20; x <= 22; x++) for (int z = 14; z <= 18; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false);
        c.setLifestyle(false, true);
        c.setSearchRadius(16);
        h.setBlock(new BlockPos(14, 1, 16), Blocks.CRAFTING_TABLE);
        c.rememberPlaced(h.absolutePos(new BlockPos(14, 1, 16)));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        h.assertTrue(c.startWork("gather_stone", "", 4).success(), "Stone order refused: " + c.getLastTaskResult());
        return c;
    }

    private static void mined(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(!c.isWorking() && !c.isGatheringTask() && c.didLastTaskSucceed(), "Still working: " + c.getLastTaskResult());
    }

    /** Damage of the pickaxe in hand or bag; -1: he has none. */
    private static int wear(CompanionEntity c, Item item) {
        if (c.getMainHandItem().is(item)) return c.getMainHandItem().getDamageValue();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) return c.getItem(slot).getDamageValue();
        return -1;
    }
}
