package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionIronDoorTests.*;

/** Ticket 35, in the arena of CompanionIronDoorTests: which openers count for a door (those wired to it), and one set while he breaks it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionIronDoorWiringTests {
    /** A lever near a cell's door that is not wired to it (the entry button of a hall lies so): not touched, the door broken straight away. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aLeverNotWiredToACellDoorIsLeftAlone(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos stray = lever(h, false, DOOR_Z - 2);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> h.assertFalse(h.getBlockState(stray).getValue(LeverBlock.POWERED), "He pulled a lever that does not open the door"));
        h.succeedWhen(() -> h.assertTrue(!doorStands(h) && across(h, c), "Not across: at " + c.blockPosition().toShortString() + ", the door stands " + doorStands(h)));
    }

    /** A cell door with redstone run by it may be opened by a machine of someone's: not broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aCellDoorWithRedstoneByItIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        h.setBlock(new BlockPos(WALL - 1, 6, DOOR_Z + 1), Blocks.REDSTONE_WIRE);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> {
            h.assertTrue(doorStands(h), "The wired door was broken");
            h.assertTrue(along(h, c) < -.4, "He went through the wired door: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /** A button set by the door as he takes the pickaxe to it: he presses it instead. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aButtonSetAsHeBeginsToBreakTheDoorIsPressed(GameTestHelper h) { buttonSetWhileBreaking(h, 0); }

    /** The same between the swings. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aButtonSetBetweenTheSwingsIsPressed(GameTestHelper h) { buttonSetWhileBreaking(h, 12); }

    /** The same as the last swings land. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aButtonSetBeforeTheLastSwingIsPressed(GameTestHelper h) { buttonSetWhileBreaking(h, 23); }

    private static void buttonSetWhileBreaking(GameTestHelper h, int after) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        long[] began = {-1};
        boolean[] set = {false};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (began[0] < 0 && c.getMainHandItem().is(Items.IRON_PICKAXE)) began[0] = now;
            if (!set[0] && began[0] >= 0 && now - began[0] >= after) { button(h, false); set[0] = true; }
            h.assertTrue(doorStands(h), "The door was broken with a button on his side, set " + after + " ticks into the swings");
        });
        h.succeedWhen(() -> {
            h.assertTrue(set[0] && across(h, c), "Not across by the button: set " + set[0] + ", at " + c.blockPosition().toShortString());
            h.assertFalse(c.getMainHandItem().is(Items.IRON_PICKAXE), "The pickaxe is still in his hand");
        });
    }

    /** A lever inside that is not wired to the door is no way back: he does not go in by the button outside, and touches neither. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aLeverNotWiredToTheDoorIsNoWayBack(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos outside = button(h, false), inside = lever(h, true, DOOR_Z - 2);
        door(h);
        shutOut(h, c, outside, inside);
    }

    /** A button on a block beside the door that conducts no power (glass) does not open it, however close: no way back either. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aButtonOnGlassBesideTheDoorIsNoWayBack(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos outside = button(h, false);
        h.setBlock(new BlockPos(WALL, 6, DOOR_Z - 1), Blocks.GLASS);
        BlockPos inside = button(h, true);
        door(h);
        shutOut(h, c, outside, inside);
    }

    private static void shutOut(GameTestHelper h, CompanionEntity c, BlockPos outside, BlockPos inside) {
        h.onEachTick(() -> {
            h.assertFalse(powered(h, outside) || powered(h, inside), "He touched an opener of a door with no way back");
            h.assertTrue(along(h, c) < -.4, "He went through a door with no way back: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(300, h::succeed);
    }
}
