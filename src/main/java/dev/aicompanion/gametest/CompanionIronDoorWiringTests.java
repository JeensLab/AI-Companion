package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionIronDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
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
        // And a button two blocks along the wall, as a hall's entry has: not wired either.
        h.setBlock(new BlockPos(WALL - 1, 6, DOOR_Z + 2), Blocks.STONE_BUTTON.defaultBlockState()
                .setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.WEST));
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

    /** Buttons set on both sides as he takes the pickaxe to the door: he presses his instead. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aButtonSetAsHeBeginsToBreakTheDoorIsPressed(GameTestHelper h) { buttonsSetWhileBreaking(h, 1); }

    /** The same between the swings. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aButtonSetBetweenTheSwingsIsPressed(GameTestHelper h) { buttonsSetWhileBreaking(h, 13); }

    /** The same with one swing left of the iron pickaxe's 25: after the last look every fourth swing takes. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aButtonSetBeforeTheLastSwingIsPressed(GameTestHelper h) { buttonsSetWhileBreaking(h, 24); }

    private static void buttonsSetWhileBreaking(GameTestHelper h, int after) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        boolean[] set = {false};
        h.onEachTick(() -> {
            if (!set[0] && CompanionIronDoors.swings(c) >= after) { button(h, false); button(h, true); set[0] = true; }
            h.assertTrue(doorStands(h), "The door was broken with buttons by it, set after " + after + " swings");
        });
        h.succeedWhen(() -> {
            h.assertTrue(set[0] && across(h, c), "Not across by the button: set " + set[0] + ", at " + c.blockPosition().toShortString());
            h.assertFalse(c.getMainHandItem().is(Items.IRON_PICKAXE), "The pickaxe is still in his hand");
        });
    }

    /** A button set on his side only while he swings: he stops, with no way back he does not press it either. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aButtonSetOnHisSideOnlyStopsTheBreaking(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        BlockPos[] set = {null};
        h.onEachTick(() -> {
            if (set[0] == null && CompanionIronDoors.swings(c) >= 13) set[0] = button(h, false);
            h.assertTrue(doorStands(h), "The door was broken with a button by it");
            h.assertTrue(set[0] == null || !powered(h, set[0]), "He pressed a button with no way back");
        });
        h.runAfterDelay(400, () -> {
            h.assertTrue(set[0] != null, "He never swung at the door");
            h.assertFalse(c.getMainHandItem().is(Items.IRON_PICKAXE), "The pickaxe is still in his hand");
            h.succeed();
        });
    }

    /** A button beyond the door powers it: the door is someone's, not broken from the side with nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aCellDoorWithAButtonBeyondItIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        button(h, true);
        cellDoorStands(h, c);
    }

    /** Redstone under the floor beside the door may power the block under it: not broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aCellDoorWithRedstoneUnderTheFloorIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        h.setBlock(new BlockPos(WALL, 5, DOOR_Z - 1), Blocks.REDSTONE_WIRE);
        cellDoorStands(h, c);
    }

    private static void cellDoorStands(GameTestHelper h, CompanionEntity c) {
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> {
            h.assertTrue(doorStands(h), "The powered cell door was broken");
            h.assertTrue(along(h, c) < -.4, "He went through it: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /**
     * A lever wired to the door that did not open it (the door already counted itself powered) is left alone for five minutes, but it still
     * powers the door: not broken when he is called again.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aCellDoorIsNotBrokenAfterItsLeverFailed(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos west = frameLever(h, DOOR_Z - 1);
        button(h, true);
        door(h);
        inPrisonHall(h);
        for (BlockPos half : new BlockPos[]{DOOR, DOOR.above()})
            h.getLevel().setBlock(h.absolutePos(half), h.getBlockState(half).setValue(DoorBlock.POWERED, true), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        boolean[] pulled = {false};
        h.onEachTick(() -> {
            pulled[0] |= h.getBlockState(west).getValue(LeverBlock.POWERED);
            h.assertTrue(doorStands(h), "The door was broken after its lever failed");
        });
        // The player steps back to him and away again after the door's wait is over: the search looks at the door anew.
        h.runAfterDelay(600, () -> placeOwner(h, owner(h, c), OLEG_X - 2));
        h.runAfterDelay(700, () -> placeOwner(h, owner(h, c), OWNER_X));
        h.runAfterDelay(1000, () -> {
            h.assertTrue(pulled[0] && !CompanionIronDoors.isRefused(c, h.absolutePos(DOOR)), "The lever was never tried, or the door is still left alone");
            h.succeed();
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
