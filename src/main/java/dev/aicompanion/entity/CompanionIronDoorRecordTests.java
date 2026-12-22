package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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
}
