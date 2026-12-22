package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** The iron doors players set down, as the world's save keeps them (CompanionPlayerBuilds): such a door is never broken (CompanionIronDoors). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionIronDoorRecordTests {
    /** A door set down by any player is known by its lower cell after the world is loaded again; a wooden one is not recorded, a save without doors loads. */
    @GameTest(template = "empty")
    public static void anIronDoorSetDownIsKnownAfterTheWorldIsLoaded(GameTestHelper h) {
        var level = h.getLevel();
        var builds = new CompanionPlayerBuilds();
        BlockPos iron = h.absolutePos(new BlockPos(0, 1, 0)), wooden = iron.above(8);
        builds.record(UUID.randomUUID(), level, iron.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        builds.record(UUID.randomUUID(), level, wooden, Blocks.OAK_DOOR.defaultBlockState());
        CompoundTag saved = builds.save(new CompoundTag(), level.registryAccess());
        var loaded = CompanionPlayerBuilds.load(saved, level.registryAccess());
        h.assertTrue(loaded.placedDoor(iron), "The iron door is forgotten after the load");
        h.assertTrue(!loaded.placedDoor(iron.above()) && !loaded.placedDoor(wooden), "Recorded by the upper cell, or a wooden door recorded");
        saved.remove("Doors");
        h.assertTrue(!CompanionPlayerBuilds.load(saved, level.registryAccess()).placedDoor(iron), "A save of before the doors has one");
        h.succeed();
    }

    /** The doors the game itself makes in a prison hall, turned each way, are the ones taken for the world's, and no other iron door of it. */
    @GameTest(template = "tall_tree")
    public static void theDoorsOfARealPrisonHallAreKnown(GameTestHelper h) {
        var level = h.getLevel();
        long seed = 0;
        while (RandomSource.create(seed).nextInt(5) != 4) seed++; // its entry an iron door with buttons
        for (Direction turned : Direction.Plane.HORIZONTAL) {
            BlockPos corner = h.absolutePos(new BlockPos(8, 2, 8));
            var box = BoundingBox.orientBox(corner.getX(), corner.getY(), corner.getZ(), 0, 0, 0, 9, 5, 11, turned);
            BlockPos.betweenClosedStream(box).forEach(cell -> level.setBlock(cell, Blocks.STONE.defaultBlockState(), 2));
            var hall = new StrongholdPieces.PrisonHall(0, RandomSource.create(seed), box, turned);
            hall.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(1), box, new ChunkPos(corner), corner);
            int[] doors = {0, 0};
            BlockPos.betweenClosedStream(box).forEach(cell -> {
                var made = CompanionIronDoors.madeDoor(hall, cell);
                var state = level.getBlockState(cell);
                boolean lower = state.is(Blocks.IRON_DOOR) && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
                if (lower) doors[0]++;
                if (made.isAir()) return;
                doors[1]++;
                h.assertTrue(lower && state.getValue(DoorBlock.FACING) == made.getValue(DoorBlock.FACING) && state.getValue(DoorBlock.HINGE) == made.getValue(DoorBlock.HINGE),
                        "Turned " + turned + ": " + state + " made at " + cell.toShortString() + ", expected " + made);
            });
            h.assertTrue(doors[0] == 3 && doors[1] == 2, "Turned " + turned + ": " + doors[0] + " iron doors made, " + doors[1] + " known as the cells'");
        }
        h.succeed();
    }
}
