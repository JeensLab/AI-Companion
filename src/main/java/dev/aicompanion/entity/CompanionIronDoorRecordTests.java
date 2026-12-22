package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/**
 * The iron doors players set down, as the world's save keeps them (CompanionPlayerBuilds): such a door is never broken (CompanionIronDoors).
 * And what of the walk a test can reach only from inside: a lever to put back whose chunk is gone.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionIronDoorRecordTests {
    /** A lever he pulled lies in a chunk that is not loaded when the wait to put it back ends: left as it is, counted and said, not dropped silently. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aLeverLeftInAnUnloadedChunkIsCountedAndSaid(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 1, 2, 1);
        BlockPos far = h.absolutePos(new BlockPos(1, 1, 1)).east(100_000);
        h.assertFalse(level.isLoaded(far), "The far chunk is loaded");
        c.gateGoal.iron.restores.add(new CompanionIronDoors.Restore(far, false, far, level.getGameTime() - 1));
        h.succeedWhen(() -> {
            h.assertTrue(CompanionIronDoors.leversLeft(c) == 1, "Levers noted as left: " + CompanionIronDoors.leversLeft(c));
            h.assertTrue(c.autonomyLine().startsWith("Рычаг у двери не вернул"), "He said nothing of it: «" + c.autonomyLine() + "»");
        });
    }

    /** A door set down by any player is known by its lower cell after the world is loaded again; a wooden one is not recorded, a save without doors loads. */
    @GameTest(template = "empty")
    public static void anIronDoorSetDownIsKnownAfterTheWorldIsLoaded(GameTestHelper h) {
        var level = h.getLevel();
        var builds = new CompanionPlayerBuilds();
        BlockPos iron = h.absolutePos(new BlockPos(0, 1, 0)), wooden = iron.above(8);
        inPrisonHall(level, iron, () -> builds.record(UUID.randomUUID(), level, iron.above(),
                Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)));
        builds.record(UUID.randomUUID(), level, wooden, Blocks.OAK_DOOR.defaultBlockState());
        CompoundTag saved = builds.save(new CompoundTag(), level.registryAccess());
        var loaded = CompanionPlayerBuilds.load(saved, level.registryAccess());
        h.assertTrue(loaded.placedDoor(iron), "The iron door is forgotten after the load");
        h.assertTrue(!loaded.placedDoor(iron.above()) && !loaded.placedDoor(wooden), "Recorded by the upper cell, or a wooden door recorded");
        saved.remove("Doors");
        h.assertTrue(!CompanionPlayerBuilds.load(saved, level.registryAccess()).placedDoor(iron), "A save of before the doors has one");
        h.succeed();
    }

    /**
     * A door the player set down in place of a prison cell's stays his however many iron doors he sets down elsewhere, also after the world is
     * loaded again; the hall's other cell, with no door of his, stays the world's. Review of a2294031: the 256th other door made him forget it.
     */
    @GameTest(template = "empty")
    public static void aPrisonCellsDoorStaysThePlayersHoweverManyHeSetsElsewhere(GameTestHelper h) {
        var level = h.getLevel();
        var builds = new CompanionPlayerBuilds();
        UUID player = UUID.randomUUID();
        BlockPos cell = h.absolutePos(new BlockPos(0, 1, 0)), otherCell = cell.north(6);
        inPrisonHall(level, cell, () -> builds.record(player, level, cell, Blocks.IRON_DOOR.defaultBlockState()));
        for (int i = 0; i < 256; i++) {
            builds.record(player, level, h.absolutePos(new BlockPos(i % 16, 8, i / 16)), Blocks.IRON_DOOR.defaultBlockState());
            if (i >= 254) h.assertTrue(builds.placedDoor(cell), "His door in the cell is forgotten after " + (i + 1) + " other doors");
        }
        var loaded = CompanionPlayerBuilds.load(builds.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        h.assertTrue(loaded.placedDoor(cell), "His door in the cell is forgotten after the load");
        h.assertTrue(!builds.placedDoor(otherCell) && !loaded.placedDoor(otherCell), "The hall's other door is taken for his");
        h.succeed();
    }

    /** 255 and 256 doors in prison cells are remembered one by one; the one past the record's size makes every door refused, also after a load. */
    @GameTest(template = "empty")
    public static void aFullRecordOfDoorsRefusesEveryDoorInsteadOfForgetting(GameTestHelper h) {
        var level = h.getLevel();
        var builds = new CompanionPlayerBuilds();
        BlockPos first = h.absolutePos(new BlockPos(0, 1, 0)), unknown = first.below();
        for (int i = 0; i < 256; i++) {
            builds.rememberDoor(first.above(i));
            if (i >= 254) h.assertTrue(builds.placedDoor(first) && !builds.placedDoor(unknown), (i + 1) + " doors: the record is not exact");
        }
        builds.rememberDoor(first); // set down again where it is known: no room needed
        h.assertTrue(!builds.placedDoor(unknown), "A door set down again overflowed the record");
        var full = CompanionPlayerBuilds.load(builds.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        h.assertTrue(full.placedDoor(first.above(255)) && !full.placedDoor(unknown), "A full record is not exact after the load");
        builds.rememberDoor(first.above(256));
        var loaded = CompanionPlayerBuilds.load(builds.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        for (var record : List.of(builds, loaded))
            h.assertTrue(record.placedDoor(first) && record.placedDoor(first.above(256)) && record.placedDoor(unknown), "An overflowed record lets a door be broken");
        h.succeed();
    }

    /** Runs {@code then} while {@code cell} is the cell of a door of a stronghold's prison hall turned north; the chunk's structures are as before after. */
    private static void inPrisonHall(ServerLevel level, BlockPos cell, Runnable then) {
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.STRONGHOLD);
        var chunk = level.getChunkAt(cell);
        var starts = new HashMap<>(chunk.getAllStarts());
        var references = new HashMap<Structure, LongSet>();
        chunk.getAllReferences().forEach((key, value) -> references.put(key, new LongOpenHashSet(value)));
        var box = new BoundingBox(cell.getX() - 4, cell.getY() - 1, cell.getZ() - 8, cell.getX() + 4, cell.getY() + 3, cell.getZ() + 2);
        var hall = new StrongholdPieces.PrisonHall(0, RandomSource.create(1), box, Direction.NORTH);
        chunk.addReferenceForStructure(structure, chunk.getPos().toLong());
        chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(List.of(hall))));
        try {
            then.run();
        } finally {
            chunk.setAllStarts(starts);
            chunk.setAllReferences(references);
        }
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
