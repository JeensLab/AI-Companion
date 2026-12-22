package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.minecraft.world.level.levelgen.structure.structures.IglooPieces;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * A building he first sees: one ready word for its kind, only for blocks of it that he sees. The scenes are real structure starts put
 * into the chunks of the test, one piece to a cell, inside a stone yard so the copies of a test beside it are not in sight.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildingSightTests {
    private CompanionBuildingSightTests() { }

    private record Rig(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "tall_tree", batch = "building_once", timeoutTicks = 200)
    public static void aVillageHeSeesGetsOneWordAndNeverASecond(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, c);
        h.runAfterDelay(5, () -> {
            String said = c.socialObservation();
            h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isLine(said) && !CompanionConversation.isUrgent(said)
                    && said.contains("деревн"), "No ready word for the village he sees: " + said);
            heard(c);
            // Saved, loaded and looked again, with another village of the game beside the first: nothing more about villages.
            var other = build(h, BuiltinStructures.VILLAGE_DESERT, Blocks.OAK_PLANKS, wall(8));
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 1, "A second word on a village: " + c.socialObservation());
                // He still looks: another kind gets its own word.
                var mine = build(h, BuiltinStructures.MINESHAFT, Blocks.OAK_FENCE, column(22));
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 2 && c.socialObservation().contains("шахт"), "No word for the mineshaft: " + c.socialObservation());
                    finish(h, village, other, mine);
                });
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "building_wall", timeoutTicks = 200)
    public static void noWordForAHouseBehindAWall(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        for (int x = 4; x < 29; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 21), Blocks.STONE);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "A word for a village behind a wall: " + c.socialObservation());
            // A drift of powder snow has no shape for a ray, and hides what is behind it all the same.
            for (int x = 4; x < 29; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 21), Blocks.POWDER_SNOW);
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 0, "A word for a village behind powder snow: " + c.socialObservation());
                for (int x = 4; x < 29; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 21), Blocks.AIR);
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The wall gone, no word: " + c.socialObservation());
                    finish(h, village);
                });
            });
        });
    }

    /** Grass, earth, stone, a tree, sandstone and a village road inside the box of a piece are the ground, not the building. */
    @GameTest(template = "tall_tree", batch = "building_ground", timeoutTicks = 200)
    public static void noWordForTheGroundInsideTheBoxOfABuilding(GameTestHelper h) {
        var c = rig(h).companion();
        var ground = new Block[]{Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.OAK_LOG, Blocks.SANDSTONE, Blocks.SNOW_BLOCK, Blocks.OAK_LEAVES};
        var cells = wall(24);
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.STONE, cells);
        for (int i = 0; i < cells.size(); i++) h.setBlock(cells.get(i), ground[i % ground.length]);
        // The road on top: under a block it turns to earth by itself.
        for (var cell : cells) if (cell.getY() == 3) h.setBlock(cell, Blocks.DIRT_PATH);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(h.getBlockState(cells.get(2)).is(Blocks.DIRT_PATH), "No road in the scene");
            h.assertTrue(c.socialSequence() == 0, "A word for the ground alone: " + c.socialObservation());
            for (var cell : cells) h.setBlock(cell, Blocks.CUT_SANDSTONE);
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "No word for the village: " + c.socialObservation());
                finish(h, village);
            });
        });
    }

    /**
     * A real igloo with a cellar, set down as the generator does, then saved and loaded: the game puts its pieces back at height 90,
     * wherever it stands. No barrier over the test: the ground there is found from the sky.
     */
    @GameTest(template = "tall_tree", batch = "building_igloo", skyAccess = true, timeoutTicks = 100)
    public static void anIglooLoadedFromASaveIsSeen(GameTestHelper h) {
        var c = rig(h).companion();
        var level = h.getLevel();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.IGLOO);
        BlockPos origin = h.absolutePos(new BlockPos(13, 1, 19));
        ChunkPos chunk = new ChunkPos(origin);
        PiecesContainer pieces = null;
        for (long seed = 0; pieces == null || pieces.pieces().size() < 2; seed++) {
            var builder = new StructurePiecesBuilder();
            IglooPieces.addPieces(level.getStructureManager(), origin.atY(IglooPieces.GENERATION_HEIGHT), Rotation.NONE, builder, RandomSource.create(seed));
            pieces = builder.build();
        }
        var top = (IglooPieces.IglooPiece) pieces.pieces().getLast();
        BoundingBox columns = top.getBoundingBox();
        for (int x = columns.minX() >> 4; x <= columns.maxX() >> 4; x++)
            for (int z = columns.minZ() >> 4; z <= columns.maxZ() >> 4; z++)
                Heightmap.primeHeightmaps(level.getChunk(x, z), EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG));
        top.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(1),
                new BoundingBox(columns.minX(), level.getMinBuildHeight(), columns.minZ(), columns.maxX(), level.getMaxBuildHeight() - 1, columns.maxZ()), chunk, origin);
        h.assertTrue(h.getBlockState(new BlockPos(15, 1, 19)).is(Blocks.SNOW_BLOCK), "No igloo was set down on the floor of the test");
        var context = StructurePieceSerializationContext.fromLevel(level);
        var saved = new StructureStart(structure, chunk, 0, pieces).createTag(context, chunk);
        var loaded = StructureStart.loadStaticStart(context, saved, level.getSeed());
        int height = loaded.getPieces().getLast().getBoundingBox().minY();
        h.assertTrue(height == IglooPieces.GENERATION_HEIGHT, "The game keeps the height of a loaded igloo after all: " + height);
        var corners = new ArrayList<BlockPos>();
        for (int x : new int[]{columns.minX(), columns.maxX()}) for (int z : new int[]{columns.minZ(), columns.maxZ()}) corners.add(new BlockPos(x, origin.getY(), z));
        for (var at : corners) level.getChunkAt(at).addReferenceForStructure(structure, chunk.toLong());
        level.getChunk(chunk.x, chunk.z).setStartForStructure(structure, loaded);
        var igloo = new Built(structure, chunk, corners);
        lookUntilSaid(h, c, 8, () -> {
            h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("иглу"), "No word for the igloo: " + c.socialObservation());
            finish(h, igloo);
        });
    }

    /** The chunk says a structure starts far away, in a chunk not loaded: it is left as it is, and the village in sight is still named. */
    @GameTest(template = "tall_tree", batch = "building_unloaded", timeoutTicks = 100)
    public static void aStartInAChunkNotLoadedIsNotAskedFor(GameTestHelper h) {
        var c = rig(h).companion();
        var level = h.getLevel();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        var mineshaft = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT);
        ChunkPos here = c.chunkPosition(), far = new ChunkPos(here.x + 300, here.z + 300);
        level.getChunk(here.x, here.z).addReferenceForStructure(mineshaft, far.toLong());
        h.assertTrue(level.getChunkSource().getChunkNow(far.x, far.z) == null, "The far chunk is loaded before the look");
        // A chunk asked for is dropped again two ticks later: the load itself is what is watched.
        var loads = new AtomicInteger();
        Consumer<ChunkEvent.Load> watch = event -> {
            if (event.getLevel() == level && event.getChunk().getPos().equals(far)) loads.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(watch);
        look(h, c);
        h.runAfterDelay(5, () -> {
            NeoForge.EVENT_BUS.unregister(watch);
            h.assertTrue(loads.get() == 0, "The look loaded the chunk of a far start");
            h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The look did not happen: " + c.socialObservation());
            level.getChunk(here.x, here.z).getReferencesForStructure(mineshaft).remove(far.toLong());
            finish(h, village);
        });
    }

    /** Talking on his own off, and the owner out of earshot: the kind is not spent, he says it later. */
    @GameTest(template = "tall_tree", batch = "building_quiet", timeoutTicks = 200)
    public static void aBuildingSeenWhileHeMayNotSpeakIsNotSpent(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        c.setLifestyle(false, false);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "A word with talking off: " + c.socialObservation());
            c.setLifestyle(false, true);
            p.teleportTo(c.getX() + 150, c.getY(), c.getZ());
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 0, "A word with nobody to hear: " + c.socialObservation());
                p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The village was spent unsaid: " + c.socialObservation());
                    finish(h, village);
                });
            });
        });
    }

    /** Seen while the pause after another remark still runs: named when it is over, though a wall hides it by then. In play one look in four finds a village. */
    @GameTest(template = "tall_tree", batch = "building_pause", timeoutTicks = 200)
    public static void whatHeSawInThePauseIsNamedAfterIt(GameTestHelper h) { seenInThePause(h, 60, false); }

    /** Gone from it before the pause was over, with another village by him that he does not see: no word on that one in its place. */
    @GameTest(template = "tall_tree", batch = "building_pause_gone", timeoutTicks = 200)
    public static void whatHeSawAndLeftIsNotNamed(GameTestHelper h) { seenInThePause(h, 60, true); }

    /** Out of his sight for longer than half a minute: no news any more, though he is still near it. */
    @GameTest(template = "tall_tree", batch = "building_pause_old", timeoutTicks = 900)
    public static void whatHeSawLongAgoIsNotNamed(GameTestHelper h) { seenInThePause(h, 660, false); }

    private static void seenInThePause(GameTestHelper h, int pause, boolean gone) {
        boolean named = pause < 600 && !gone;
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, c, pause);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "A word in the pause: " + c.socialObservation());
            for (int x = 4; x < 29; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 21), Blocks.STONE);
            if (gone) remove(h, village);
            var other = gone ? build(h, BuiltinStructures.VILLAGE_DESERT, Blocks.OAK_PLANKS, wall(26)) : village;
            h.runAfterDelay(pause + 35, () -> {
                if (!named) h.assertTrue(c.socialSequence() == 0, "A word on a village left behind: " + c.socialObservation());
                else h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The village seen in the pause is not named: " + c.socialObservation());
                finish(h, other);
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "building_fight", timeoutTicks = 200)
    public static void inAFightTheWordWaits(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        CompanionInstantLines.setFoeCalls(c, false, 60);
        var zombie = h.spawn(EntityType.ZOMBIE, 16, 1, 16);
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.moveTo(c.getX() + 5, c.getY(), c.getZ());
        h.runAfterDelay(25, () -> {
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(!c.socialObservation().contains("деревн"), "A word on the village with a monster at hand: " + c.socialObservation());
                zombie.discard();
                h.runAfterDelay(25, () -> {
                    look(h, c);
                    h.runAfterDelay(5, () -> {
                        h.assertTrue(c.socialObservation().contains("деревн"), "No word after the fight: " + c.socialObservation());
                        finish(h, village);
                    });
                });
            });
        });
    }

    /** With the pause over and company talk due as well, the building in sight is what he speaks of. */
    @GameTest(template = "tall_tree", batch = "building_first", timeoutTicks = 100)
    public static void aBuildingInSightGoesAheadOfIdleTalk(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, c);
        c.tickCount = 1438;
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "Not the village first: " + c.socialObservation());
            finish(h, village);
        });
    }

    @GameTest(template = "tall_tree", batch = "building_death", timeoutTicks = 200)
    public static void whatHeHasSeenGoesThroughADeath(GameTestHelper h) {
        var rig = rig(h); var dead = rig.companion(); var p = rig.player();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, dead);
        h.runAfterDelay(5, () -> {
            h.assertTrue(dead.socialSequence() == 1, "No word before the death: " + dead.socialSequence());
            heard(dead);
            dead.die(h.getLevel().damageSources().generic());
            CompoundTag memory = CompanionMemorial.get(h.getLevel().getServer()).returned(p.getUUID());
            dead.discard();
            var back = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
            back.setOwnerId(p.getUUID());
            back.inheritMemory(memory);
            back.setFollowing(false); back.setLifestyle(false, true);
            look(h, back);
            h.runAfterDelay(5, () -> {
                h.assertTrue(back.socialSequence() == 0, "The new body names the village again: " + back.socialObservation());
                var mine = build(h, BuiltinStructures.MINESHAFT, Blocks.OAK_FENCE, column(22));
                look(h, back);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(back.socialSequence() == 1 && back.socialObservation().contains("шахт"), "The new body does not look: " + back.socialObservation());
                    finish(h, village, mine);
                });
            });
        });
    }

    /** The server's word is not yet the player's: the kind is spent only when the client says it took the line. */
    @GameTest(template = "tall_tree", batch = "building_heard", timeoutTicks = 200)
    public static void aLineTheClientDropsDoesNotSpendTheKind(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 1, "No word: " + c.socialSequence());
            // The player is talking: the client consumes the remark and never says it.
            h.assertTrue(!new CompanionConversation().takeObservation(c.socialSequence(), 0, 0, true, true, 0), "A busy client took the line");
            h.assertTrue(!spent(c, "VILLAGE"), "Spent before it was said");
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 2 && c.socialObservation().contains("деревн"), "Not said again: " + c.socialObservation());
                CompanionBuildingSight.heard(c, 1);
                h.assertTrue(!spent(c, "VILLAGE"), "The word of another line spent the kind");
                heard(c);
                h.assertTrue(spent(c, "VILLAGE"), "Said and not spent");
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 2, "Said a second time: " + c.socialObservation());
                    finish(h, village);
                });
            });
        });
    }

    /** A closed yard with no light: the player sees black, so does he. A torch by the wall, and the village is there; not to the blind. */
    @GameTest(template = "tall_tree", batch = "building_dark", timeoutTicks = 200)
    public static void noWordForAHouseInTheDark(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) h.setBlock(new BlockPos(x, 13, z), Blocks.STONE);
        h.runAfterDelay(20, () -> {
            int light = h.getLevel().getMaxLocalRawBrightness(h.absolutePos(new BlockPos(16, 2, 23)));
            h.assertTrue(light < 4, "The yard is not dark: " + light);
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 0, "A word for a village in the dark: " + c.socialObservation());
                for (int x = 13; x <= 19; x += 3) h.setBlock(new BlockPos(x, 1, 23), Blocks.TORCH);
                c.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 200));
                h.runAfterDelay(20, () -> {
                    look(h, c);
                    h.runAfterDelay(5, () -> {
                        h.assertTrue(c.socialSequence() == 0, "A blind man's word: " + c.socialObservation());
                        c.removeAllEffects();
                        look(h, c);
                        h.runAfterDelay(5, () -> {
                            h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "By torchlight, no word: " + c.socialObservation());
                            finish(h, village);
                        });
                    });
                });
            });
        });
    }

    /** Twenty blocks of water between him and the house, lit well enough: too much to see through. */
    @GameTest(template = "tall_tree", batch = "building_water", timeoutTicks = 200)
    public static void noWordThroughMuchWater(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(28));
        BlockPos stand = h.absolutePos(new BlockPos(16, 1, 5));
        c.moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        rig.player().teleportTo(c.getX() - 3, c.getY(), c.getZ());
        for (int x = 4; x <= 28; x++) for (int z = 7; z <= 27; z++) for (int y = 1; y <= 6; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "A word through twenty blocks of water: " + c.socialObservation());
            for (int x = 4; x <= 28; x++) for (int z = 4; z <= 27; z++) for (int y = 1; y <= 6; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            h.runAfterDelay(20, () -> {
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "The water gone, no word: " + c.socialObservation());
                    finish(h, village);
                });
            });
        });
    }

    /** The guard of the rays: a cell far off, and a ray over a chunk not loaded between two loaded ones; asking loads nothing. */
    @GameTest(template = "tall_tree", batch = "building_loaded", timeoutTicks = 100)
    public static void aRayLeavesNoChunkToBeLoaded(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos from = h.absolutePos(new BlockPos(16, 1, 16));
        ChunkPos home = new ChunkPos(from), far = new ChunkPos(home.x, home.z - 200);
        BlockPos there = far.getMiddleBlockPosition(from.getY());
        h.assertTrue(CompanionBuildingSight.loaded(level, from, from.offset(8, 0, 8)), "The ground of the test does not count as loaded");
        h.assertTrue(!CompanionBuildingSight.loaded(level, from, there), "A cell far off counts as loaded");
        level.setChunkForced(far.x, far.z, true);
        try {
            var chunks = level.getChunkSource();
            h.assertTrue(chunks.getChunkNow(far.x, far.z) != null && chunks.getChunkNow(home.x, home.z - 100) == null, "No gap between the two ends");
            int count = chunks.getLoadedChunksCount();
            h.assertTrue(!CompanionBuildingSight.loaded(level, from, there), "A ray over a gap counts as loaded");
            h.assertTrue(chunks.getLoadedChunksCount() == count && chunks.getChunkNow(home.x, home.z - 100) == null, "Asking loaded chunks");
        } finally {
            level.setChunkForced(far.x, far.z, false);
        }
        h.succeed();
    }

    /** A village or a ruined portal named from the boat is named: no first sight of it after that. Any other portal is not one. */
    @GameTest(template = "tall_tree", batch = "building_boat", timeoutTicks = 100)
    public static void whatTheBoatTripNamedIsNotNamedAgain(GameTestHelper h) {
        var c = rig(h).companion();
        var level = h.getLevel();
        var boat = EntityType.BOAT.create(level);
        boat.moveTo(c.getX(), c.getY(), c.getZ(), 0, 0);
        for (var cell : wall(24)) h.setBlock(cell, Blocks.END_PORTAL_FRAME);
        new CompanionRiverVoyage(null).observe(c, level, boat, true);
        h.assertTrue(c.autonomyLine().contains("портал"), "The boat saw no portal frame");
        h.assertTrue(!spent(c, "RUINED_PORTAL"), "A portal that is no ruin spent the ruined one");
        var portal = build(h, BuiltinStructures.RUINED_PORTAL_STANDARD, Blocks.OBSIDIAN, wall(24));
        new CompanionRiverVoyage(null).observe(c, level, boat, true);
        h.assertTrue(spent(c, "RUINED_PORTAL"), "The ruined portal named from the boat is not spent");
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        new CompanionRiverVoyage(null).observe(c, level, boat, true);
        h.assertTrue(c.autonomyLine().contains("деревню"), "The boat saw no village");
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "Named again after the boat: " + c.socialObservation());
            finish(h, portal, village);
        });
    }

    /**
     * The player's switch, with talking on his own left on. Off, he does not look at all: nothing found meanwhile is waiting when the
     * switch is on again, and the village is still ahead of him. The save and load of each look keeps the switch.
     */
    @GameTest(template = "tall_tree", batch = "building_switch", timeoutTicks = 200)
    public static void withTheSwitchOffHeLooksForNoBuildingAndSpendsNone(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        CompanionBuildingSight.configure(c, false);
        look(h, c);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.talksOnOwn() && c.socialSequence() == 0, "A word with the switch off: " + c.socialObservation());
            h.assertTrue(!spent(c, "VILLAGE"), "Spent with the switch off");
            CompanionBuildingSight.configure(c, true);
            look(h, c);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 1 && c.socialObservation().contains("деревн"), "Switched on, no word: " + c.socialObservation());
                heard(c);
                h.assertTrue(spent(c, "VILLAGE"), "Said and not spent");
                CompanionBuildingSight.configure(c, false);
                CompanionBuildingSight.configure(c, true);
                look(h, c);
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 1, "A known village named again: " + c.socialObservation());
                    finish(h, village);
                });
            });
        });
    }

    /** What he saw before the switch went off, or would have seen while it was off, is not named later from behind a wall. */
    @GameTest(template = "tall_tree", batch = "building_switch_pause", timeoutTicks = 300)
    public static void nothingSeenBeforeOrWhileTheSwitchIsOffWaits(GameTestHelper h) {
        var c = rig(h).companion();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        // Found in the pause and held for after it.
        look(h, c, 60);
        h.runAfterDelay(5, () -> {
            CompanionBuildingSight.configure(c, false);
            h.runAfterDelay(110, () -> {
                h.assertTrue(c.socialSequence() == 0, "A word with the switch off: " + c.socialObservation());
                for (int x = 4; x < 29; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 21), Blocks.STONE);
                CompanionBuildingSight.configure(c, true);
                c.tickCount = 438;
                h.runAfterDelay(5, () -> {
                    h.assertTrue(c.socialSequence() == 0, "A village from before the switch went off: " + c.socialObservation());
                    finish(h, village);
                });
            });
        });
    }

    /** The switch goes through a death; a save without it reads as on. */
    @GameTest(template = "tall_tree", batch = "building_switch_death", timeoutTicks = 200)
    public static void theBuildingSwitchGoesThroughADeathAndAnOldSaveHasItOn(GameTestHelper h) {
        var rig = rig(h); var dead = rig.companion(); var p = rig.player();
        var village = build(h, BuiltinStructures.VILLAGE_PLAINS, Blocks.OAK_PLANKS, wall(24));
        CompanionBuildingSight.configure(dead, false);
        dead.die(h.getLevel().damageSources().generic());
        CompoundTag memory = CompanionMemorial.get(h.getLevel().getServer()).returned(p.getUUID());
        dead.discard();
        var back = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        back.setOwnerId(p.getUUID());
        back.inheritMemory(memory);
        back.setFollowing(false); back.setLifestyle(false, true);
        look(h, back);
        h.runAfterDelay(5, () -> {
            h.assertTrue(back.socialSequence() == 0, "The new body lost the switch: " + back.socialObservation());
            var old = new CompoundTag();
            back.addAdditionalSaveData(old);
            old.remove(CompanionBuildingSight.SETTING);
            back.readAdditionalSaveData(old);
            look(h, back);
            h.runAfterDelay(5, () -> {
                h.assertTrue(back.socialSequence() == 1 && back.socialObservation().contains("деревн"), "A save without the switch is not on: " + back.socialObservation());
                finish(h, village);
            });
        });
    }

    /** The limit of the rays of a look is strict: a block with several faces turned to the eye casts no ray past it. */
    @GameTest(template = "tall_tree", batch = "building_rays", timeoutTicks = 100)
    public static void aLookCastsNoRayPastItsLimit(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos block = new BlockPos(16, 2, 20);
        h.setBlock(block, Blocks.OAK_PLANKS);
        for (int x = 8; x <= 24; x++) for (int y = 1; y <= 10; y++) h.setBlock(new BlockPos(x, y, 16), Blocks.STONE);
        // Up and aside of the block and behind a wall: three faces turned to the eye, every ray stopped.
        var eye = h.absolutePos(new BlockPos(12, 6, 12)).getCenter();
        int[] rays = new int[1];
        h.assertTrue(!CompanionOre.visible(level, eye, h.absolutePos(block), 48, 16, open -> true, rays, 64) && rays[0] > 1,
                "The scene casts no second ray: " + rays[0]);
        rays[0] = 0;
        CompanionOre.visible(level, eye, h.absolutePos(block), 48, 16, open -> true, rays, 1);
        h.assertTrue(rays[0] == 1, "Rays past the limit: " + rays[0]);
        h.succeed();
    }

    /** Every structure of the game is either one kind with its word or left unnamed; villages and the like by their tags. */
    @GameTest(template = "empty")
    public static void theKindOfEachStructureOfTheGame(GameTestHelper h) {
        Map<String, String> expected = new HashMap<>();
        for (var name : List.of("village_plains", "village_desert", "village_savanna", "village_snowy", "village_taiga")) expected.put(name, "VILLAGE");
        for (var name : List.of("ruined_portal", "ruined_portal_desert", "ruined_portal_jungle", "ruined_portal_swamp", "ruined_portal_mountain",
                "ruined_portal_ocean", "ruined_portal_nether")) expected.put(name, "RUINED_PORTAL");
        for (var name : List.of("shipwreck", "shipwreck_beached")) expected.put(name, "SHIPWRECK");
        for (var name : List.of("mineshaft", "mineshaft_mesa")) expected.put(name, "MINESHAFT");
        expected.put("pillager_outpost", "OUTPOST");
        expected.put("desert_pyramid", "DESERT_PYRAMID");
        expected.put("jungle_pyramid", "JUNGLE_PYRAMID");
        expected.put("swamp_hut", "SWAMP_HUT");
        expected.put("igloo", "IGLOO");
        expected.put("monument", "MONUMENT");
        expected.put("mansion", "MANSION");
        expected.put("ancient_city", "ANCIENT_CITY");
        expected.put("trial_chambers", "TRIAL_CHAMBERS");
        expected.put("stronghold", "STRONGHOLD");
        expected.put("fortress", "FORTRESS");
        expected.put("bastion_remnant", "BASTION");
        expected.put("end_city", "END_CITY");
        var registry = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        Map<String, String> actual = new HashMap<>();
        for (var entry : registry.entrySet()) {
            if (!entry.getKey().location().getNamespace().equals("minecraft")) continue;
            var kind = CompanionBuildingSight.kindOf(registry.wrapAsHolder(entry.getValue()));
            if (kind != null) actual.put(entry.getKey().location().getPath(), kind.name());
        }
        h.assertTrue(actual.equals(expected), "Kinds of structures: " + actual);
        h.succeed();
    }

    /** Seven blocks wide and three high across the yard, at the given z. */
    private static List<BlockPos> wall(int z) {
        var cells = new ArrayList<BlockPos>();
        for (int x = 13; x <= 19; x++) for (int y = 1; y <= 3; y++) cells.add(new BlockPos(x, y, z));
        return cells;
    }

    private static List<BlockPos> column(int x) {
        return List.of(new BlockPos(x, 1, 16), new BlockPos(x, 2, 16), new BlockPos(x, 3, 16));
    }

    private record Built(Structure structure, ChunkPos start, List<BlockPos> cells) { }

    /** A real start of the structure in the chunks of the test, a piece and the block to each cell (the cells are of the test). */
    private static Built build(GameTestHelper h, ResourceKey<Structure> key, Block block, List<BlockPos> cells) {
        var level = h.getLevel();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(key);
        var pieces = new ArrayList<StructurePiece>();
        var start = level.getChunkAt(h.absolutePos(cells.getFirst()));
        var placed = new ArrayList<BlockPos>();
        for (var cell : cells) {
            h.setBlock(cell, block);
            BlockPos at = h.absolutePos(cell);
            placed.add(at);
            pieces.add(new BuriedTreasurePieces.BuriedTreasurePiece(at));
            level.getChunkAt(at).addReferenceForStructure(structure, start.getPos().toLong());
        }
        start.setStartForStructure(structure, new StructureStart(structure, start.getPos(), 0, new PiecesContainer(pieces)));
        return new Built(structure, start.getPos(), placed);
    }

    /** The client says it has said the last line. */
    private static void heard(CompanionEntity c) { CompanionBuildingSight.heard(c, c.socialSequence()); }

    /** The kind stands among the seen ones in the save. */
    private static boolean spent(CompanionEntity c, String kind) {
        var saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        return saved.getList(CompanionBuildingSight.KEY, Tag.TAG_STRING).stream().anyMatch(entry -> entry.getAsString().equals(kind));
    }

    /** The structures are taken out of the chunks again: the world of the tests goes on to other tests. */
    private static void finish(GameTestHelper h, Built... built) {
        remove(h, built);
        h.succeed();
    }
    private static void remove(GameTestHelper h, Built... built) {
        var level = h.getLevel();
        for (var one : built) {
            for (var at : one.cells()) level.getChunkAt(at).getReferencesForStructure(one.structure()).remove(one.start().toLong());
            var chunk = level.getChunk(one.start().x, one.start().z);
            var starts = new HashMap<>(chunk.getAllStarts());
            starts.remove(one.structure());
            chunk.setAllStarts(starts);
        }
    }

    /**
     * One look casts a dozen rays at one start, and much of a round building is hidden behind its own near side: now and then a look misses
     * it, and in play the next one is five seconds later.
     */
    private static void lookUntilSaid(GameTestHelper h, CompanionEntity c, int looks, Runnable then) {
        look(h, c);
        h.runAfterDelay(5, () -> {
            if (c.socialSequence() == 0 && looks > 1) lookUntilSaid(h, c, looks - 1, then);
            else then.run();
        });
    }

    /** The pause between remarks is over (as after a load of a save with it run out), and the next social tick is a few ticks off. */
    private static void look(GameTestHelper h, CompanionEntity c) { look(h, c, 0); }
    private static void look(GameTestHelper h, CompanionEntity c, int pause) {
        var saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        var cadence = new CompoundTag();
        cadence.putLong("Next", h.getLevel().getGameTime() + pause);
        saved.put("SocialCadence", cadence);
        c.readAdditionalSaveData(saved);
        c.tickCount = 438;
    }

    /** Oleg in the middle of a stone yard, talking on his own, the player three blocks off within earshot. */
    private static Rig rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int i = 3; i <= 29; i++) for (int y = 1; y <= 12; y++) {
            h.setBlock(new BlockPos(i, y, 3), Blocks.STONE);
            h.setBlock(new BlockPos(i, y, 29), Blocks.STONE);
            h.setBlock(new BlockPos(3, y, i), Blocks.STONE);
            h.setBlock(new BlockPos(29, y, i), Blocks.STONE);
        }
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        return new Rig(c, p);
    }
}
