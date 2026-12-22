package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionIronDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;

/**
 * Ticket 35 (iron doors): a wall of stone bricks across a 32 by 32 arena at x 15 (y 6..9, z 0..31: no tunnel round its ends) with a shut iron door in it at z 10,
 * Oleg west of it at x 8 following the player who stands east at x 24. A button, lever or pressure plate within two blocks of the door
 * on each side opens it (the lever is put back after he passes, the door shuts after him, there and back); with one on one side only the
 * passage is one-way and he does not take it; a lever four blocks off is never touched; with the switch off the door is a wall. With
 * nothing to open it a door in a prison hall of a stronghold is broken by his pickaxe in real time, or walked round when that is not much
 * longer; any other door, and a prison hall's within a building of the player's, is never broken.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionIronDoorTests {
    static final int WALL = 15, DOOR_Z = 10, OWNER_X = 24, OLEG_X = 8;
    static final BlockPos DOOR = new BlockPos(WALL, 6, DOOR_Z);

    /** The wall's arena: stone under it, edges, the wall with a gap at {@code gapZ} (none: 0) and the shut iron door; the openers are the caller's. */
    static CompanionEntity arena(GameTestHelper h, int gapZ) {
        clearStructures(h);
        box(h, 0, 0, 0, 31, 14, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 1, 31, Blocks.BEDROCK);
        box(h, 0, 2, 0, 31, 5, 31, Blocks.STONE);
        box(h, 0, 6, 0, 31, 9, 0, Blocks.STONE);
        box(h, 0, 6, 31, 31, 9, 31, Blocks.STONE);
        box(h, WALL, 6, 0, WALL, 9, 31, Blocks.STONE_BRICKS);
        if (gapZ > 0) box(h, WALL, 6, gapZ, WALL, 9, gapZ, Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), OLEG_X, 6, DOOR_Z);
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        placeOwner(h, owner, OWNER_X);
        c.setFollowing(true);
        return c;
    }

    static void placeOwner(GameTestHelper h, ServerPlayer owner, int x) {
        BlockPos stand = h.absolutePos(new BlockPos(x, 6, DOOR_Z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(true);
    }

    static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    /** The shut iron door, both halves, facing east: the leaf lies across the way along the arena's x. Placed after the openers. */
    static void door(GameTestHelper h) { door(h, DoorHingeSide.LEFT); }

    /** The hinge decides which side of the doorway the open leaf covers: a frame lever behind the open leaf is not in sight from the doorway. */
    private static void door(GameTestHelper h, DoorHingeSide hinge) {
        var leaf = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HINGE, hinge);
        h.setBlock(DOOR, leaf.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(DOOR.above(), leaf.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** A button on the door frame's face on the west side ({@code east}: false) or the east one, at the frame block z 9. */
    static BlockPos button(GameTestHelper h, boolean east) {
        BlockPos at = new BlockPos(east ? WALL + 1 : WALL - 1, 6, DOOR_Z - 1);
        h.setBlock(at, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, east ? Direction.EAST : Direction.WEST));
        return at;
    }

    /**
     * A lever in a notch of the wall's own plane, on the south side of the block over the door: it powers that block and with it the door, it
     * counts for both sides of the door, and is seen from both sides (the frame's levers are hidden by the wall from the far side).
     */
    private static BlockPos planeLever(GameTestHelper h) {
        BlockPos at = new BlockPos(WALL, 8, DOOR_Z + 1);
        h.setBlock(at, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, Direction.SOUTH));
        return at;
    }

    /** A lever on the frame of the door's west side, one above its bottom, at {@code z}: the wall face beside the door, left or right of it. */
    static BlockPos frameLever(GameTestHelper h, int z) {
        BlockPos at = new BlockPos(WALL - 1, 7, z);
        h.setBlock(at, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, Direction.WEST));
        return at;
    }

    static BlockPos lever(GameTestHelper h, boolean east, int z) {
        BlockPos at = new BlockPos(east ? WALL + 1 : WALL - 1, 6, z);
        h.setBlock(at, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, east ? Direction.EAST : Direction.WEST));
        return at;
    }

    /** A pressure plate on the floor in front of the door, on its west side or its east one: it powers the door it touches. */
    private static BlockPos plate(GameTestHelper h, boolean east) {
        BlockPos at = new BlockPos(east ? WALL + 1 : WALL - 1, 6, DOOR_Z);
        h.setBlock(at, Blocks.STONE_PRESSURE_PLATE);
        return at;
    }

    /** How far along the arena's x he is from the door's centre (positive: the player's side), whichever way the test is turned in the world. */
    static double along(GameTestHelper h, CompanionEntity c) {
        BlockPos wall = h.absolutePos(DOOR), next = h.absolutePos(DOOR.east());
        return (c.getX() - wall.getX() - .5) * (next.getX() - wall.getX()) + (c.getZ() - wall.getZ() - .5) * (next.getZ() - wall.getZ());
    }

    static boolean across(GameTestHelper h, CompanionEntity c) { return along(h, c) > 1.0 && c.distanceToSqr(owner(h, c)) <= 64; }

    private static boolean back(GameTestHelper h, CompanionEntity c) { return along(h, c) < -1.5 && c.distanceToSqr(owner(h, c)) <= 64; }

    private static boolean isOpen(GameTestHelper h) { return h.getBlockState(DOOR).getValue(DoorBlock.OPEN); }

    static boolean powered(GameTestHelper h, BlockPos opener) {
        BlockState state = h.getBlockState(opener);
        return state.hasProperty(ButtonBlock.POWERED) && state.getValue(ButtonBlock.POWERED);
    }

    static boolean doorStands(GameTestHelper h) {
        return h.getBlockState(DOOR).is(Blocks.IRON_DOOR) && h.getBlockState(DOOR.above()).is(Blocks.IRON_DOOR);
    }

    /**
     * He crosses to the player's side and back when the player comes back: {@code passed} gets the checks of the walk there and back
     * and its last one at the end; a button, lever or plate on each side.
     */
    private static void thereAndBack(GameTestHelper h, CompanionEntity c, Runnable atTheEnd) {
        boolean[] opened = {false};
        int[] phase = {0};
        h.onEachTick(() -> opened[0] |= isOpen(h));
        h.succeedWhen(() -> {
            if (phase[0] == 0) {
                h.assertTrue(across(h, c), "Not across: at " + c.blockPosition().toShortString() + ", the door open " + isOpen(h) + "; «" + c.getLastTaskResult() + "»");
                phase[0] = 1;
                placeOwner(h, owner(h, c), OLEG_X - 2);
            }
            h.assertTrue(back(h, c), "Not back: at " + c.blockPosition().toShortString() + ", the door open " + isOpen(h));
            h.assertTrue(opened[0], "The door was never open");
            h.assertTrue(doorStands(h), "The door is gone");
            h.assertFalse(isOpen(h), "The door was left open");
            atTheEnd.run();
        });
    }

    /** A button on each side of the door: he presses it, walks through while it holds, and does the same coming back; the door is shut after. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aButtonOnEachSideOpensTheDoorThereAndBack(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos west = button(h, false), east = button(h, true);
        door(h);
        boolean[] pressed = {false, false};
        h.onEachTick(() -> { pressed[0] |= powered(h, west); pressed[1] |= powered(h, east); });
        thereAndBack(h, c, () -> {
            h.assertTrue(pressed[0], "The west button was never pressed");
            h.assertTrue(pressed[1], "The east button was never pressed");
        });
    }

    /**
     * The common build: a lever on the frame beside the door, on the side he comes from (the door's leaf lies on that side when shut, so it
     * shuts behind him). Pulled, he is through, and he puts it back from the doorway, where the frame's lever is still in his sight: the
     * wall hides it from anywhere further on.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aLeverOnTheFrameIsPutBackAsItWas(GameTestHelper h) { frameLeverTest(h, DOOR_Z - 1); }

    /** The same with the lever on the other side of the door's frame. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aLeverOnTheOtherSideOfTheFrameIsPutBackAsItWas(GameTestHelper h) { frameLeverTest(h, DOOR_Z + 1); }

    private static void frameLeverTest(GameTestHelper h, int z) {
        CompanionEntity c = arena(h, 0);
        BlockPos lever = frameLever(h, z);
        button(h, true);
        // The open leaf lies on the side of the doorway away from the lever.
        door(h, z < DOOR_Z ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT);
        boolean[] pulled = {false}, opened = {false};
        h.onEachTick(() -> { pulled[0] |= h.getBlockState(lever).getValue(LeverBlock.POWERED); opened[0] |= isOpen(h); });
        h.succeedWhen(() -> {
            h.assertTrue(across(h, c), "Not across: at " + c.blockPosition().toShortString() + "; «" + c.getLastTaskResult() + "»");
            h.assertTrue(pulled[0] && opened[0], "The lever was never pulled, the door never open");
            h.assertFalse(h.getBlockState(lever).getValue(LeverBlock.POWERED), "The lever was left pulled");
            h.assertFalse(isOpen(h), "The door was left open");
            h.assertTrue(doorStands(h), "The door is gone");
        });
    }

    /** A lever in the wall's plane (it serves both sides): pulled to pass and put back as it was once he is through, there and back, the door shut after. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aLeverInTheWallPlaneIsPutBackThereAndBack(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos lever = planeLever(h);
        door(h);
        int[] pulls = {0};
        boolean[] was = {false};
        h.onEachTick(() -> {
            boolean on = h.getBlockState(lever).getValue(LeverBlock.POWERED);
            if (on && !was[0]) pulls[0]++;
            was[0] = on;
        });
        thereAndBack(h, c, () -> {
            h.assertTrue(pulls[0] >= 2, "The lever was pulled " + pulls[0] + " times, there and back wants two");
            h.assertFalse(h.getBlockState(lever).getValue(LeverBlock.POWERED), "The lever was left pulled");
        });
    }

    /**
     * The plane lever's notch closed from inside: it powers the door but is in sight from the west only, so for him there is no way back and no
     * way in. Review of 4ee574c3: it counted for both sides, he went in and was shut in.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aPlaneLeverSeenFromOneSideOnlyIsNoWayIn(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        button(h, false);
        BlockPos lever = planeLever(h);
        h.setBlock(lever.east(), Blocks.STONE_BRICKS);
        door(h);
        h.onEachTick(() -> h.assertFalse(isOpen(h), "He opened a door he cannot open again from inside: at " + c.blockPosition().toShortString()));
        h.runAfterDelay(400, h::succeed);
    }

    /** The same with the notch open: the lever is in sight from the east too, and he is through and back. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aPlaneLeverSeenFromBothSidesIsAWayThereAndBack(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        button(h, false);
        planeLever(h);
        door(h);
        thereAndBack(h, c, () -> {});
    }

    /**
     * The way turns right after the door (a second wall at x 17 leaves a corridor along z): he is through the door at a block and not
     * further along its axis, and the lever he pulled is put back all the same, the door shut (it stood open and the lever on for ever).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aLeverIsPutBackWhenThePathTurnsRightAfterTheDoor(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        box(h, WALL + 2, 6, 0, WALL + 2, 9, 14, Blocks.STONE_BRICKS);
        BlockPos lever = planeLever(h);
        door(h);
        boolean[] pulled = {false}, opened = {false};
        h.onEachTick(() -> { pulled[0] |= h.getBlockState(lever).getValue(LeverBlock.POWERED); opened[0] |= isOpen(h); });
        h.succeedWhen(() -> {
            h.assertTrue(along(h, c) > 3, "Not through and round the corner: at " + c.blockPosition().toShortString());
            h.assertTrue(pulled[0] && opened[0], "The lever was never pulled, the door never open");
            h.assertFalse(h.getBlockState(lever).getValue(LeverBlock.POWERED), "The lever was left pulled");
            h.assertFalse(isOpen(h), "The door was left open");
        });
    }

    /** A pressure plate in front of the door on each side: stepped on, and he is through and back. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aPressurePlateIsSteppedOnToPass(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos west = plate(h, false), east = plate(h, true);
        door(h);
        boolean[] stepped = {false, false};
        h.onEachTick(() -> {
            stepped[0] |= h.getBlockState(west).getValue(net.minecraft.world.level.block.PressurePlateBlock.POWERED);
            stepped[1] |= h.getBlockState(east).getValue(net.minecraft.world.level.block.PressurePlateBlock.POWERED);
        });
        thereAndBack(h, c, () -> h.assertTrue(stepped[0] && stepped[1], "A plate was never stepped on: west " + stepped[0] + ", east " + stepped[1]));
    }

    /**
     * A button outside only: inside there is nothing to open the door by, so the passage is a one-way one and he does not take it: he
     * does not press the button, does not go in, and is not in the doorway or inside at any time.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aButtonOnTheOutsideOnlyIsNoWayIn(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos west = button(h, false);
        door(h);
        h.onEachTick(() -> {
            h.assertFalse(powered(h, west), "He pressed the button for a door he cannot open again from the other side");
            h.assertTrue(along(h, c) < -.4, "He went into the doorway or through it: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(300, h::succeed);
    }

    /** A lever four blocks from the door (it drives a piston, say) is never touched, and without another opener the door is a wall. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aLeverFourBlocksAwayIsNeverTouched(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos far = lever(h, false, DOOR_Z - 4);
        BlockPos farEast = lever(h, true, DOOR_Z - 4);
        door(h);
        h.onEachTick(() -> {
            h.assertFalse(h.getBlockState(far).getValue(LeverBlock.POWERED) || h.getBlockState(farEast).getValue(LeverBlock.POWERED), "A lever four blocks from the door was pulled");
            h.assertFalse(isOpen(h), "The door was opened");
            h.assertTrue(along(h, c) < -.4, "He went through a door nothing opens: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(300, h::succeed);
    }

    /** The switch off: the same door with a button on each side is a wall to him, as it was. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void withTheSwitchOffAnIronDoorIsAWall(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos west = button(h, false);
        button(h, true);
        door(h);
        CompanionIronDoors.setOn(c, false);
        h.onEachTick(() -> {
            h.assertFalse(powered(h, west) || isOpen(h), "He used the door with the switch off");
            h.assertTrue(along(h, c) < -.4, "He went through with the switch off: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(300, h::succeed);
    }

    /**
     * A door of a generated structure (a stronghold's) with nothing to open it and no way round: broken by his pickaxe in real time, the
     * door in his bag, the pickaxe back in it, and he is across.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aStructureDoorWithNothingToOpenItIsBrokenByThePickaxe(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        long[] near = {-1, -1};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (near[0] < 0 && doorStands(h) && c.distanceToSqr(h.absolutePos(DOOR).getX() + .5, c.getY(), h.absolutePos(DOOR).getZ() + .5) < 4) near[0] = now;
            if (near[1] < 0 && !doorStands(h)) near[1] = now;
        });
        h.succeedWhen(() -> {
            h.assertTrue(across(h, c), "Not across: at " + c.blockPosition().toShortString() + ", the door stands " + doorStands(h) + "; «" + c.getLastTaskResult() + "»");
            h.assertTrue(h.getBlockState(DOOR).isAir() && h.getBlockState(DOOR.above()).isAir(), "The door is not broken");
            h.assertTrue(count(c, Items.IRON_DOOR) >= 1, "The door is not in his bag");
            h.assertTrue(near[0] >= 0 && near[1] - near[0] >= 15, "The door came down at once, not by real swings: " + (near[1] - near[0]) + " ticks");
            h.assertTrue(!c.getMainHandItem().is(Items.IRON_PICKAXE), "The pickaxe is still in his hand");
        });
    }

    /** The same door with a way round that is hardly longer (a gap two blocks off): walked round, the door left standing. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aStructureDoorWithAShortWayRoundIsWalkedAround(GameTestHelper h) {
        CompanionEntity c = arena(h, DOOR_Z + 2);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> h.assertTrue(doorStands(h), "The door was broken though the way round is short"));
        h.succeedWhen(() -> h.assertTrue(across(h, c), "Not across: at " + c.blockPosition().toShortString() + "; «" + c.getLastTaskResult() + "»"));
    }

    /** The order is called off in the middle of the swings: no swing after it, the door stands, the pickaxe is back where it was. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aCallOffStopsTheBreakingAtOnce(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        long[] stopped = {-1};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (stopped[0] < 0) {
                if (c.getMainHandItem().is(Items.IRON_PICKAXE)) { stopped[0] = now; c.setFollowing(false); c.getNavigation().stop(); }
                return;
            }
            h.assertTrue(doorStands(h), "The door was broken after the call-off");
            if (now - stopped[0] > 5) h.assertFalse(c.getMainHandItem().is(Items.IRON_PICKAXE), "The pickaxe is still in his hand after the call-off");
        });
        h.succeedWhen(() -> h.assertTrue(stopped[0] >= 0 && h.getLevel().getGameTime() - stopped[0] > 80, "Not yet"));
    }

    /** Someone opens the door while he swings at it: he does not finish it, he walks through the open door. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aDoorOpenedMeanwhileIsNotBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        boolean[] opened = {false};
        h.onEachTick(() -> {
            if (!opened[0] && c.getMainHandItem().is(Items.IRON_PICKAXE)) {
                opened[0] = true;
                leaf(h, true);
            }
            if (opened[0]) h.assertTrue(doorStands(h), "The door opened by someone else was broken");
        });
        h.succeedWhen(() -> h.assertTrue(opened[0] && across(h, c), "Not across: at " + c.blockPosition().toShortString() + "; «" + c.getLastTaskResult() + "»"));
    }

    /**
     * A stronghold's door he is breaking is opened from the far side, and shuts again before he is within a step of it: he must not fall over
     * (the walk had no opener to use, and used it) and gets through, by the swings again.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aDoorOpenedAndShutAgainWhileHeBreaksItDoesNotCrashHim(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        long[] opened = {-1};
        boolean[] shutAgain = {false};
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (opened[0] < 0 && c.getMainHandItem().is(Items.IRON_PICKAXE)) {
                opened[0] = now;
                leaf(h, true);
            }
            if (opened[0] >= 0 && !shutAgain[0] && now - opened[0] >= 2) { shutAgain[0] = true; leaf(h, false); }
        });
        h.succeedWhen(() -> h.assertTrue(shutAgain[0] && across(h, c), "Not across: at " + c.blockPosition().toShortString() + "; «" + c.getLastTaskResult() + "»"));
    }

    /**
     * Coming from the east, the leaf of the shut door lies on the far side of the cell (x 0..3/16). The button is let go and the door shuts
     * while he is between the cell's middle and the leaf: he stands against the leaf past the middle, and must press again and go through.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aDoorThatShutsAgainInFrontOfItsFarLeafIsPressedAgain(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        button(h, false);
        BlockPos east = button(h, true);
        door(h);
        BlockPos from = h.absolutePos(new BlockPos(WALL + 3, 6, DOOR_Z));
        c.teleportTo(from.getX() + .5, from.getY(), from.getZ() + .5);
        placeOwner(h, owner(h, c), OLEG_X - 2);
        boolean[] shut = {false};
        h.onEachTick(() -> {
            if (shut[0] || !isOpen(h) || along(h, c) > .35 || along(h, c) < 0) return;
            shut[0] = true;
            h.setBlock(east, h.getBlockState(east).setValue(ButtonBlock.POWERED, false));
            door(h);
        });
        h.succeedWhen(() -> {
            h.assertTrue(shut[0], "The door was never shut on him: at " + c.blockPosition().toShortString());
            h.assertTrue(back(h, c), "Not through: at " + c.blockPosition().toShortString() + ", along " + along(h, c) + ", the door open " + isOpen(h) + "; «" + c.getLastTaskResult() + "»");
            h.assertTrue(doorStands(h), "The door is gone");
        });
    }

    /** Seven round trips through one button door: no refusal for the tries piling up (twelve approaches were the limit). */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void sevenRoundTripsThroughOneDoorAreNotRefused(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        button(h, false);
        button(h, true);
        door(h);
        int[] passes = {0};
        h.onEachTick(() -> {
            h.assertFalse(CompanionIronDoors.isRefused(c, h.absolutePos(DOOR)), "He gave the door up after " + passes[0] + " passes");
            boolean out = passes[0] % 2 == 0;
            // Well clear of the doorway before the player calls him back: a turn in the doorway under a closing door is another case.
            if (!(out ? along(h, c) > 2.5 && across(h, c) : along(h, c) < -3.5 && back(h, c))) return;
            if (++passes[0] == 14) { h.succeed(); return; }
            placeOwner(h, owner(h, c), passes[0] % 2 == 0 ? OWNER_X : OLEG_X - 2);
        });
    }

    /**
     * A lever on the frame on each side of the door, there and back: the door is passed both ways. Each lever is put back as it was or, when
     * he could not reach it from the doorway, left on and noted (he says so); a lever left on keeps the door open, so nothing else is asked.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2800)
    public static void aLeverOnEachSideOfTheFrameIsPutBackOrNotedThereAndBack(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos west = lever(h, false, DOOR_Z - 1), east = lever(h, true, DOOR_Z - 1);
        door(h);
        boolean[] pulled = {false};
        int[] phase = {0};
        h.onEachTick(() -> pulled[0] |= h.getBlockState(west).getValue(LeverBlock.POWERED));
        h.succeedWhen(() -> {
            if (phase[0] == 0) {
                h.assertTrue(across(h, c), "Not across: at " + c.blockPosition().toShortString() + ", the door open " + isOpen(h) + "; «" + c.getLastTaskResult() + "»");
                phase[0] = 1;
                placeOwner(h, owner(h, c), OLEG_X - 2);
            }
            h.assertTrue(back(h, c), "Not back: at " + c.blockPosition().toShortString() + ", the door open " + isOpen(h));
            h.assertTrue(pulled[0], "The west lever was never pulled");
            boolean westOn = h.getBlockState(west).getValue(LeverBlock.POWERED), eastOn = h.getBlockState(east).getValue(LeverBlock.POWERED);
            h.assertTrue((westOn ? 0 : 1) + (eastOn ? 0 : 1) + CompanionIronDoors.leversLeft(c) >= 2,
                    "A lever is neither back nor noted: west on " + westOn + ", east on " + eastOn + ", noted " + CompanionIronDoors.leversLeft(c));
            if (!westOn && !eastOn) h.assertFalse(isOpen(h), "The door was left open with both levers back");
            h.assertTrue(doorStands(h), "The door is gone");
        });
    }

    /** A cell door with a button on his side only is someone's and no way back: not pressed, not broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aCellDoorWithAButtonOnHisSideOnlyIsNeitherPressedNorBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos west = button(h, false);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> {
            h.assertFalse(powered(h, west), "He pressed a button with no way back");
            h.assertTrue(doorStands(h), "The door with a button was broken");
            h.assertTrue(along(h, c) < -.4, "He went through the door: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /** A stronghold's door within a building of the player's is his: not broken, a wall. A chest of his by it is enough, under rock too, as in any stronghold. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aStrongholdDoorInAPlayersBuildingIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        box(h, 12, 7, 14, 12, 9, 14, Blocks.STONE);
        setDown(h, c, new BlockPos(12, 6, 14), Blocks.CHEST);
        h.onEachTick(() -> {
            h.assertTrue(doorStands(h), "The door in the player's building was broken");
            h.assertTrue(along(h, c) < -.4, "He went through the player's door: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /** A few cobblestones he set down near it, with no chest, are no building: the cell door is broken all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aStrongholdDoorByAFewCobblestonesOfThePlayersIsBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        for (int x = 4; x < 12; x++) setDown(h, c, new BlockPos(x, 6, 16), Blocks.COBBLESTONE);
        h.succeedWhen(() -> h.assertTrue(!doorStands(h) && across(h, c), "Not across: at " + c.blockPosition().toShortString() + ", the door stands " + doorStands(h)));
    }

    /**
     * A lone iron door the player sets down himself in a stronghold (the real placing from his hand, no chest or bed by it: a door alone
     * does not make a building) is his: not broken, a wall. Review of 6dea7cb5: it was broken on the 49th tick.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anIronDoorThePlayerSetDownInAStrongholdIsNeverBroken(GameTestHelper h) {
        theDoorSetDownByThePlayerStands(h, () -> inStructure(h, BuiltinStructures.STRONGHOLD));
    }

    /** The same in a prison hall, in place of the door the world made there. Review of 6c12025c: it was broken on the 49th tick. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anIronDoorThePlayerSetDownInPlaceOfAPrisonCellsIsNeverBroken(GameTestHelper h) {
        theDoorSetDownByThePlayerStands(h, () -> inPrisonHall(h));
    }

    /** The same after he set down 256 other iron doors far from the cell. Review of a2294031: the oldest record gave way and the door was broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anIronDoorOfThePlayersStaysHisAfterManyOtherDoors(GameTestHelper h) {
        theDoorSetDownByThePlayerStands(h, () -> inPrisonHall(h), owner -> {
            var level = h.getLevel();
            for (int i = 0; i < 256; i++) {
                BlockPos at = h.absolutePos(new BlockPos(i % 16, 30, i / 16)); // high above: not a building round the cell
                level.setBlock(at, Blocks.IRON_DOOR.defaultBlockState(), 2 | 16);
                CompanionEvents.onBlockPlaced(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, at), level.getBlockState(at.below()), owner));
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        });
    }

    /** A door in a prison hall, but not where the world makes one, is a player's whoever set it down and whenever: nothing recorded, not broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anIronDoorElsewhereInAPrisonHallIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inPrisonHall(h, 1);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> h.assertTrue(doorStands(h), "The door was broken though the world makes none in that cell"));
        h.runAfterDelay(400, h::succeed);
    }

    /** A door in the very cell of the world's but turned the other way (a save of before the doors were recorded) is a player's: not broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anIronDoorTurnedOtherwiseInAPrisonCellIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        inPrisonHall(h);
        door(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> h.assertTrue(doorStands(h), "The door was broken though the world makes it turned the other way"));
        h.runAfterDelay(400, h::succeed);
    }

    /** The owner sets {@code block} down at {@code at}, as the game tells of it. */
    private static void setDown(GameTestHelper h, CompanionEntity c, BlockPos at, Block block) {
        h.setBlock(at, block);
        CompanionEvents.onBlockPlaced(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(at)),
                Blocks.STONE.defaultBlockState(), owner(h, c)));
    }

    private static void theDoorSetDownByThePlayerStands(GameTestHelper h, Runnable structure) { theDoorSetDownByThePlayerStands(h, structure, owner -> {}); }

    private static void theDoorSetDownByThePlayerStands(GameTestHelper h, Runnable structure, java.util.function.Consumer<ServerPlayer> then) {
        CompanionEntity c = arena(h, 0);
        h.setBlock(DOOR, Blocks.AIR);
        h.setBlock(DOOR.above(), Blocks.AIR);
        structure.run();
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        ServerPlayer owner = owner(h, c);
        placeOwner(h, owner, WALL + 2);
        owner.setYRot(90);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_DOOR));
        BlockPos floor = h.absolutePos(DOOR.below());
        var result = owner.gameMode.useItemOn(owner, h.getLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, .5, 0), Direction.UP, floor, false));
        h.assertTrue(result.consumesAction() && h.getBlockState(DOOR).getBlock() instanceof DoorBlock, "The door was not set down: " + result);
        h.assertTrue(turnedAsTheWorlds(h.getBlockState(DOOR)), "The door is not turned as the world's, the record is not needed: " + h.getBlockState(DOOR));
        then.accept(owner);
        placeOwner(h, owner, OWNER_X);
        h.onEachTick(() -> {
            h.assertTrue(doorStands(h), "The door the player set down was broken");
            h.assertTrue(along(h, c) < -.4, "He went through the player's door: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /**
     * A lever wired to the door that does not open it (the door already counts itself powered): pulled once, put back, and not pulled again after the
     * door's wait is over (there was a second pull every twenty seconds).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aLeverThatDidNotOpenTheDoorIsNotPulledAgain(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        BlockPos stray = frameLever(h, DOOR_Z - 1);
        button(h, true);
        door(h);
        for (BlockPos half : new BlockPos[]{DOOR, DOOR.above()})
            h.getLevel().setBlock(h.absolutePos(half), h.getBlockState(half).setValue(DoorBlock.POWERED, true), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        int[] pulls = {0};
        boolean[] was = {false};
        h.onEachTick(() -> {
            boolean on = h.getBlockState(stray).getValue(LeverBlock.POWERED);
            if (on && !was[0]) pulls[0]++;
            was[0] = on;
            h.assertTrue(along(h, c) < -.4, "He went through a door nothing opened: " + c.blockPosition().toShortString());
        });
        // The player calls him again after the door's wait is over (the first refusal lasts 400 ticks).
        h.runAfterDelay(500, () -> { c.getNavigation().stop(); c.setFollowing(false); c.setFollowing(true); });
        h.runAfterDelay(700, () -> {
            h.assertTrue(pulls[0] == 1, "The lever was pulled " + pulls[0] + " times");
            h.succeed();
        });
    }

    /** A door outside every structure is the player's: with a pickaxe in the bag and no way round, it is not broken and he stays out. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aPlayersIronDoorIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> {
            h.assertTrue(doorStands(h), "The player's door was broken");
            h.assertTrue(along(h, c) < -.4, "He went through the player's door: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /**
     * A stronghold's iron door outside the prison halls, with nothing to open it (a small door of a stronghold gets a button on each side, so
     * this one is not the world's: a player's, set by /setblock, a friend on the LAN, a machine, or an old save): not broken, a wall.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anIronDoorOfAStrongholdOutsideThePrisonHallsIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inStructure(h, BuiltinStructures.STRONGHOLD);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> {
            h.assertTrue(doorStands(h), "The door outside the prison halls was broken");
            h.assertTrue(along(h, c) < -.4, "He went through the door outside the prison halls: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /** A village is where players live: a door of a village is theirs too, however much the structure it is in. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void anIronDoorInAVillageIsNeverBroken(GameTestHelper h) {
        CompanionEntity c = arena(h, 0);
        door(h);
        inStructure(h, BuiltinStructures.VILLAGE_PLAINS);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.onEachTick(() -> {
            h.assertTrue(doorStands(h), "The village door was broken");
            h.assertTrue(along(h, c) < -.4, "He went through the village door: " + c.blockPosition().toShortString());
        });
        h.runAfterDelay(400, h::succeed);
    }

    /**
     * The door stands where a prison hall of a stronghold has one of its two doors, the only iron doors of a stronghold made with no button; the
     * door already standing there is turned as the world's.
     */
    static void inPrisonHall(GameTestHelper h) { inPrisonHall(h, 0); }

    /** The same hall moved by {@code shift} blocks along the wall: the door stands in it, not in the cell of one of its doors. */
    private static void inPrisonHall(GameTestHelper h, int shift) {
        // Turned north: its length runs along z as the arena's wall does, its doors are at (4, 1, 2) and (4, 1, 8) of it, facing west.
        BlockPos at = h.absolutePos(DOOR).south(shift);
        inStructure(h, BuiltinStructures.STRONGHOLD, new BoundingBox(at.getX() - 4, at.getY() - 1, at.getZ() - 8, at.getX() + 4, at.getY() + 3, at.getZ() + 2));
        for (BlockPos half : new BlockPos[]{DOOR, DOOR.above()})
            if (h.getBlockState(half).is(Blocks.IRON_DOOR)) h.setBlock(half, h.getBlockState(half).setValue(DoorBlock.FACING, Direction.WEST));
    }

    private static boolean turnedAsTheWorlds(net.minecraft.world.level.block.state.BlockState door) {
        return door.is(Blocks.IRON_DOOR) && door.getValue(DoorBlock.FACING) == Direction.WEST && door.getValue(DoorBlock.HINGE) == DoorHingeSide.LEFT;
    }

    /** Someone opens or shuts the standing door. */
    private static void leaf(GameTestHelper h, boolean open) {
        for (BlockPos half : new BlockPos[]{DOOR, DOOR.above()}) h.setBlock(half, h.getBlockState(half).setValue(DoorBlock.OPEN, open));
    }

    private static void inStructure(GameTestHelper h, ResourceKey<Structure> key) { inStructure(h, key, null); }

    /** The door's two cells are pieces of a structure of the world (one block each, as the world's generation would have them): {@code hall}, the box of a prison hall, instead. */
    private static void inStructure(GameTestHelper h, ResourceKey<Structure> key, BoundingBox hall) {
        var level = h.getLevel();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(key);
        var pieces = new java.util.ArrayList<net.minecraft.world.level.levelgen.structure.StructurePiece>();
        BlockPos at = h.absolutePos(DOOR);
        var chunk = level.getChunkAt(at);
        for (BlockPos cell : new BlockPos[]{at, at.above()}) {
            pieces.add(hall != null ? new StrongholdPieces.PrisonHall(0, RandomSource.create(1), hall, Direction.NORTH) : new BuriedTreasurePieces.BuriedTreasurePiece(cell));
            level.getChunkAt(cell).addReferenceForStructure(structure, chunk.getPos().toLong());
        }
        chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(pieces)));
    }

    /** Structures a test before left in the chunks of the arena would make its door a structure's: none stands when it begins. */
    private static void clearStructures(GameTestHelper h) {
        var level = h.getLevel();
        for (int x : new int[]{0, 16, 31}) for (int z : new int[]{0, 16, 31}) {
            var chunk = level.getChunkAt(h.absolutePos(new BlockPos(x, 6, z)));
            chunk.setAllStarts(new HashMap<>());
            chunk.setAllReferences(new HashMap<>());
        }
    }

    private static int count(CompanionEntity c, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) n += c.getItem(slot).getCount();
        return n;
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
